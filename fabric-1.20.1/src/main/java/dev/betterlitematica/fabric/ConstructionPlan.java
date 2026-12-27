package dev.betterlitematica.fabric;

import dev.betterlitematica.construction.*;
import dev.betterlitematica.core.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** A session belongs to a particular renderer, geometry and world, never just to a file name. */
final class ConstructionPlan {
    private final CrewClient crew=new CrewClient(this);
    CrewClient crew(){return crew;}
    boolean allLayers(){return layer!=null && layer.mode()==LayerRange.Mode.ALL;}
    void toggleCrew(){
        scopeChanged();
        if(crew.joined())crew.leave();else crew.join();
    }
    private final MinecraftClient client;
    private final StandAdvisor advisor;
    private final NavigationDisplay navigation;
    StandAdvisor.Tip stand(){return advisor.tip();}
    NavigationDisplay navigation(){return navigation;}
    int markerTint(){
        if(locating())return UiTheme.NAV_ERROR;
        var target=survey==null?null:survey.target();
        if(target==null)return UiTheme.NAV_GOLD;
        return switch(target.issue()){
            case READY -> target.missing(controller.printer().stock())!=null
                    ?UiTheme.NAV_MISSING:UiTheme.NAV_READY;
            case UNKNOWN -> UiTheme.NAV_UNKNOWN;
            case LINKED,FILTERED -> UiTheme.NAV_GOLD;
            default -> UiTheme.NAV_ERROR;
        };
    }
    void render(net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext context){
        navigation.render(context,advisor.tip());
    }
    void hide(){navigation.reset();}
    private final ProjectionController controller;
    private Placement placement;
    private ProjectionRenderer1201 renderer;
    private BlueprintMetadata metadata;
    private SchematicEdits.Snapshot edits;
    private LayerRange layer;
    private PrinterSettings settings;
    private ConstructionSurvey survey;
    private boolean guiding;
    private String message="";
    private PlacementAnalysis verifier;
    private VerificationReport.Key group;
    private CompletableFuture<Optional<Vec3i>> locating;
    private Vec3i located;
    private final Set<Vec3i> excluded=new LinkedHashSet<>();
    private int retry, ticks;
    private String code;

    ConstructionPlan(MinecraftClient client,ProjectionController controller) {
        this.client=client;this.controller=controller;
        advisor=new StandAdvisor(client,controller);navigation=new NavigationDisplay(client,this);
    }
    ConstructionSurvey survey(){return survey;}
    boolean active(UUID id){return placement!=null && placement.id().equals(id);}
    UUID id(){return placement==null?null:placement.id();}
    boolean guiding(){return guiding;}
    boolean locating(){return verifier!=null;}
    boolean restricted(){return survey!=null && (crew.joined() || guiding || survey.zones().count()>1);}
    String message(){return message;}
    boolean permits(Vec3i pos){return !restricted() || survey.zones().zone(pos)==survey.zone();}
    boolean includes(UUID id){return !restricted() || active(id);}
    void validatePrinter(PrinterSettings s) {
        if(!restricted())return;
        if(crew.joined()&&!crew.granted())throw new IllegalStateException(crew.label());
        if(!valid())throw new IllegalStateException("施工计划已变化，请重新预检");
        if(s.fill || s.fluid || s.bedrock || s.printScope!=PrinterSettings.Scope.PROJECTION)
            throw new IllegalStateException("分区施工仅支持投影范围的打印与清理");
    }
    String scopeLabel(){
        if(!restricted())return "";
        if(crew.automatic())return crew.label();
        return "施工计划 · "+(survey.zone()+1)+" / "+survey.zones().count()+" 区";
    }
    private void scopeChanged(){
        controller.printer().planChanged();
    }
    void start(UUID id, WorkZones zones,int zone,boolean navigate) {
        if(client.player==null || client.world==null)throw new IllegalStateException("请先进入世界");
        var p=controller.placement(id);
        if(p==null || !p.enabled())throw new IllegalStateException("请先选中并启用投影");
        if(controller.editor().active() || controller.editor().busy())throw new IllegalStateException("请先退出投影编辑");
        var r=controller.editorRenderer(id);
        if(r.layout().enabledBounds()==null)throw new IllegalStateException("请先启用子区域");
        if(!r.layout().enabledBounds().equals(zones.bounds()) || zone<0 || zone>=zones.count())
            throw new IllegalStateException("投影范围已变化，请重新打开施工计划");
        boolean keepCrew=crew.joined() && active(id);
        boolean rejoin=keepCrew && (!survey.zones().equals(zones) || zone!=survey.zone());
        if(rejoin&&!crew.available())throw new IllegalStateException("连接中断，请先退出合作");
        boolean changed=restricted() || navigate || zones.count()>1;
        if(changed)scopeChanged();
        if(!keepCrew||rejoin)crew.leave();
        stopLocating();
        placement=p;renderer=r;metadata=r.metadata();edits=r.printerEdits();guiding=navigate;
        code=null;message="";
        refresh(zones,zone);
        if(rejoin)crew.join();
    }
    private void refresh(WorkZones zones,int zone) {
        layer=controller.layerRange();
        settings=controller.options().printer;
        survey=new ConstructionSurvey(renderer,client.world,zones,zone,layer,settings,controller.printer().stock());
    }
    private boolean valid(){
        var p=controller.placement(id());
        return p!=null && p.sameGeometry(placement) && controller.planRenderer(id())==renderer
            && renderer.metadata()==metadata && renderer.printerEdits()==edits && !controller.editor().active() && !controller.editor().busy();
    }
    void guide(boolean value,SurveyTotals.Issue issue) {
        if(survey==null)throw new IllegalStateException("请先预检");
        boolean was=restricted();
        guiding=value;advisor.reset();navigation.reset();
        if(value)stopLocating();
        survey.focus(issue);
        if(restricted()!=was)scopeChanged();
    }
    void skip() {
        if(locating()){
            if(located!=null)exclude(located);
            located=null;retry=0;
        } else if(survey!=null)survey.skip();
    }
    void end() {
        if(restricted())scopeChanged();
        clear();
    }
    void clear(){
        crew.leave();
        advisor.reset();navigation.reset();stopLocating();
        guiding=false;survey=null;placement=null;renderer=null;metadata=null;edits=null;code=null;message="";
    }
    String fingerprint(UUID id){
        if(active(id) && code!=null && valid())return code;
        var p=controller.placement(id);
        if(p==null || client.world==null)throw new IllegalStateException("请先选中投影");
        var snapshot=controller.editorRenderer(id).printerEdits();
        if(snapshot!=null && !snapshot.sections().isEmpty())throw new IllegalStateException("请先将编辑后的投影另存，确保队友使用相同文件");
        String value=WorkZones.fingerprint(p,controller.editorRenderer(id).metadata(),client.world.getRegistryKey().getValue().toString());
        if(active(id))code=value;
        return value;
    }
    void changed(BlockPos p){if(survey!=null)survey.changed(p);}
    void chunkChanged(int x,int z){if(survey!=null)survey.chunkChanged(x,z);}
    private Vec3i eye() {
        var p=BlockPos.ofFloored(client.player.getEyePos());
        return new Vec3i(p.getX(),p.getY(),p.getZ());
    }
    void tick(){
        ticks++;
        if(client.player==null || client.world==null)return;
        if(survey!=null){
            if(!valid()){
                end();message="投影已变化，请重新预检";
                controller.report(message);return;
            }
            if(!layer.equals(controller.layerRange()) || settings!=controller.options().printer)
                refresh(survey.zones(),survey.zone());
            renderer.drain();
            survey.tick(eye());
            if(guiding)survey.finishIfReady();
            crew.tick();
            if(crew.joined() && !crew.granted() && controller.printer().running())scopeChanged();
        }
        if(verifier!=null)tickLocation();
        advisor.update(this);
    }

    void locate(PlacementAnalysis analysis,VerificationReport.Key key){
        if(analysis==null || analysis.cancelled())throw new IllegalStateException("请先开始校验");
        if(analysis.report().ignored(key))throw new IllegalStateException("请先恢复此项");
        if(key.type()==Comparison.UNKNOWN)throw new IllegalStateException("请先加载区块或检查方块兼容性");
        stopLocating();
        advisor.reset();navigation.reset();
        verifier=analysis;group=key;retry=0;
        tickLocation();
    }
    void stopLocating(){
        if(locating!=null)locating.cancel(false);
        locating=null;located=null;group=null;verifier=null;excluded.clear();
    }
    private void exclude(Vec3i p){
        if(excluded.size()>=64)excluded.remove(excluded.iterator().next());
        excluded.add(p);
    }
    private void tickLocation(){
        if(verifier.failed()){stopLocating();controller.report("校验已中断，无法继续定位");return;}
        if(controller.analysis()!=verifier || !verifier.world(client.world) || verifier.report().ignored(group)){
            stopLocating();return;
        }
        if(locating!=null && locating.isDone()){
            try {
                located=locating.join().orElse(null);
                if(located==null){
                    excluded.clear();
                    if(verifier.report().groups().getOrDefault(group,0L)==0){
                        stopLocating();controller.report("这组错误已修复");return;
                    }
                }
            } catch(RuntimeException busy){retry=ticks+20;}
            locating=null;
        }
        if(located!=null && ticks%3==0 && !verifier.stillWrong(located,group)){
            exclude(located);located=null;retry=0;
        }
        if(located==null && locating==null && ticks>=retry){
            locating=verifier.nearest(group,eye(),excluded);retry=ticks+10;
        }
    }
    Vec3i marker(){
        if(locating())return located;
        if(!guiding || survey==null || !survey.error().isEmpty())return null;
        var t=survey.target();return t==null?null:t.pos();
    }
    String status(){
        if(survey==null)return message;
        if(!survey.error().isEmpty())return survey.error();
        var t=survey.totals(survey.zone());
        String prefix=survey.finishing()?(survey.current()?"已复查可见范围":"收尾复查中"):survey.current()?"预检完成":survey.initialComplete()?"更新中":"预检中";
        return prefix+" · "+survey.tiles()+" 段 · "+(crew.automatic()?"整图":(survey.zone()+1)+" 区")+"已建 "+t.matched+" / "+t.total
            +" · 待加载 "+t.count(SurveyTotals.Issue.UNKNOWN);
    }
    String targetLabel(){
        if(locating())return located==null?"正在定位错误":VerificationList.type(group.type())+" · "+VerificationList.describe(group);
        if(survey==null)return "";
        if(crew.joined()&&!crew.granted())return crew.label();
        if(!survey.error().isEmpty())return survey.error();
        var t=survey.target();
        if(t==null){
            if(!survey.current())return survey.finishing()?"收尾复查中":"正在查找目标";
            if(survey.focus()!=null)return "本区暂无此类目标";
            var total=survey.totals(survey.zone());
            return total.total==0?"本区无目标":total.matched==total.total?(survey.finishing()?"本区已完成":"建造目标已完成"):"正在复查";
        }
        var need=t.missing(controller.printer().stock());
        if(need!=null)return "缺少 "+need.getName().getString();
        return (t.issue()==SurveyTotals.Issue.READY?(survey.zone()+1)+" 区":t.issue().label)+" · "+t.wanted().getBlock().getName().getString();
    }
    static String coordinates(Vec3i p){return p.x()+"  "+p.y()+"  "+p.z();}
    String bearing(){
        var p=marker();if(p==null)return "";
        var eye=client.player.getEyePos();
        double x=p.x()+.5-eye.x,y=p.y()+.5-eye.y,z=p.z()+.5-eye.z;
        double angle=Math.atan2(-x,z)-Math.toRadians(client.player.getYaw());
        int slot=Math.floorMod((int)Math.round(angle*4/Math.PI),8);
        String dir=x*x+z*z<1?"":DIRECTIONS[slot];
        String vertical=y>1?"上方":y< -1?"下方":"";
        if(!dir.isEmpty()&&!vertical.isEmpty())dir+=" · ";
        return dir+vertical+" "+Math.round(Math.sqrt(x*x+y*y+z*z))+" 格  ·  "+coordinates(p);
    }
    private static final String[] DIRECTIONS={"前","右前","右","右后","后","左后","左","左前"};

    void draw(IndependentUi ui,HudLayout layout,StatusHud badges){
        if(!guiding && !locating())return;
        details(ui,layout,badges);
        navigation.hud(ui,layout);
    }
    private void details(IndependentUi ui,HudLayout layout,StatusHud badges){
        boolean details=controller.options().display.navigationDetails;
        boolean missing=markerTint()==UiTheme.NAV_MISSING;
        boolean conflict=crew.joined()&&!crew.granted();
        if(!details && marker()!=null && !missing && !conflict)return;
        if(!details && missing && controller.printer().missingMaterials().stream().anyMatch(m->m.item()==survey.target().missing(controller.printer().stock())))return;
        String label=targetLabel(),detail=details?bearing():"";
        if(details && stand()!=null)detail+="  ·  覆盖 "+stand().blocks()+" 格";
        double w=Math.min(320,Math.ceil(Math.max(ui.measure(label),ui.measure(detail)))+30);
        double x=(layout.left()+layout.right()-w)/2,y=layout.top(),line=ui.lineHeight()+2;
        double h=detail.isEmpty()?line+8:line*2+8;
        y=badges.clearBadges(x,y,w,h);
        layout.panel(ui,x,y,w,h);
        ui.centered(label,x+5,y+4,w-10,line,UiTheme.TEXT);
        if(!detail.isEmpty())ui.centered(detail,x+5,y+4+line,w-10,line,UiTheme.SECONDARY);
    }
}
