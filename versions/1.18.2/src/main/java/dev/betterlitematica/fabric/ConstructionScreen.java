package dev.betterlitematica.fabric;

import dev.betterlitematica.construction.WorkZones;
import dev.betterlitematica.construction.SupplyList;
import net.minecraft.util.registry.Registry;
import dev.betterlitematica.core.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.Item;
import net.minecraft.text.Text;
import java.util.*;
import static dev.betterlitematica.fabric.SurveyTotals.Issue;

final class ConstructionScreen extends MenuScreen {
    private static final String[] TABS={"施工预检","分区备料","多人分工"};
    private final ConstructionPlan plan;
    private final UUID id;
    private WorkZones zones, saved;
    private int mine, savedZone, page, ticks;
    private boolean local=true, shortages;
    private long confirm, replaceUntil, noticeUntil;
    private String notice="";
    private MaterialGrid grid;
    private OverlayLabel summary, target;
    private final Map<Issue,ButtonWidget> issues=new EnumMap<>(Issue.class);
    private final List<ButtonWidget> regions=new ArrayList<>();
    private ButtonWidget skip, end, claim;
    private OverlayLabel online, roster;
    private boolean manual;
    private ConstructionSurvey displayed;

    ConstructionScreen(Screen parent,ProjectionController controller){
        super("施工计划","",parent,controller,true);
        plan=controller.plan();
        id=controller.selectedId()!=null?controller.selectedId():plan.id();
        prepare();
    }
    private void prepare(){
        var r=controller.planRenderer(id);
        if(r==null || r.layout().enabledBounds()==null)return;
        var b=r.layout().enabledBounds();
        var survey=survey();
        saved=zones=survey==null?new WorkZones(b,WorkZones.longest(b),1):survey.zones();
        mine=savedZone=survey==null?0:survey.zone();
    }
    private ConstructionSurvey survey(){return plan.active(id)?plan.survey():null;}
    @Override protected boolean draftDirty(){return !Objects.equals(zones,saved) || mine!=savedZone;}
    @Override protected String statusLine(){
        if(System.nanoTime()<noticeUntil)return notice;
        if(survey()!=null)return plan.status();
        if(plan.restricted())return "另一投影正在分区施工";
        return plan.message();
    }
    private void notice(String value){notice=value;noticeUntil=System.nanoTime()+3_000_000_000L;}
    private void changePage(int i){page=i;confirm=0;refresh();}
    @Override protected void buildMenu(){
        displayed=survey();
        issues.clear();regions.clear();skip=end=claim=null;target=online=roster=null;summary=null;
        var p=controller.placement(id);
        if(zones==null || p==null || !p.enabled()){
            caption(id==null?"请先在主菜单选中投影":p==null?"投影已移除":!p.enabled()?"请先启用投影":"请等待投影加载或启用子区域",left,4,innerWidth);
            if(plan.survey()!=null)finishButton();
            return;
        }
        for(int i=0;i<TABS.length;i++){
            int tab=i;
            tabAt(TABS[i],cellX(i,3),0,cellWidth(3),()->changePage(tab),i==page);
        }
        var layer=controller.layerRange();
        String range=layer.mode()==LayerRange.Mode.ALL?"全部层":layer.axis()+" "+Math.max(-30000000,layer.min())+" ～ "+Math.min(30000000,layer.max());
        addBody(new OverlayLabel(left,innerWidth-225,p.name()+"  ·  "+range),31);
        var check=buttonAt("投影校验",left+innerWidth-214,31,102,()->client.setScreen(new AnalysisScreen(this,controller,false)),Objects.equals(id,controller.selectedId()),false);
        hint(check,"检查缺失、多余、方块错误和状态错误，点击结果逐处定位");
        var printer=buttonAt("打印机",left+innerWidth-104,31,104,()->client.setScreen(new PrinterScreen(this,controller)),!draftDirty(),false);
        hint(printer,"配置施工顺序、过滤条件和打印模式");
        if(page==0)overview();else if(page==1)materials();else team();
        boolean active=survey()!=null;
        if(plan.survey()!=null)finishButton();
        if(active && !draftDirty()){
            skip=fixed("下一段",98,76,()->{plan.skip();refresh();});
            hint(skip,"暂时跳过当前段，查找另一段待建区域");
            if(plan.guiding())fixed("停止导航",182,86,()->{plan.guide(false,null);refresh();});
            else fixed("开始导航",182,86,()->{plan.guide(true,null);client.setScreen(null);});
        }
        String label=draftDirty()?"应用并预检":active?"重新预检":"开始预检";
        var start=fixedAction(label,innerWidth-194,110,this::apply);
        hint(start,"按当前分层扫描已启用的子区域。多人分工会暂停打印机并限定施工区域。");
        updateData();
    }
    private void finishButton(){
        end=fixed(confirm>System.nanoTime()?"确认结束":"结束计划",0,90,()->{
            if(System.nanoTime()>=confirm){confirm=System.nanoTime()+3_000_000_000L;refresh();return;}
            plan.end();confirm=0;prepare();refresh();
        });
        hint(end,"结束导航和分工，释放预检数据");
    }
    private void apply(){
        if(plan.restricted() && !plan.active(id) && replaceUntil<=System.nanoTime()){
            notice("再次点击将替换原施工计划");replaceUntil=System.nanoTime()+3_000_000_000L;return;
        }
        plan.start(id,zones,mine,plan.active(id)&&plan.guiding());
        saved=zones;savedZone=mine;confirm=replaceUntil=noticeUntil=0;
        grid=null;refresh();
    }
    private void overview(){
        if(survey()==null) {
            caption("预检当前分层的建造高度、支撑、方块和材料。",left,82,innerWidth);
            caption("开始导航后，打印机只处理本投影。",left,109,innerWidth);
            return;
        }
        addBody(new Progress(left,innerWidth,plan),61);
        int i=0;
        for(var issue:Issue.values()){
            int x=cellX(i%3,3),y=112+(i/3)*26;
            var button=buttonAt(issue.label,x,y,cellWidth(3),()->{plan.guide(true,issue);client.setScreen(null);},true,false);
            hint(button,switch(issue){
                case EXTRA -> "导航完成后定位已加载范围内多余的方块";
                case CROSS -> "定位跨区的床或双格方块，可改用其他分区轴";
                case UNKNOWN -> "定位尚未加载的区域，靠近后重新检查";
                default -> "定位本区的「"+issue.label+"」方块";
            });
            issues.put(issue,button);i++;
        }
        target=new OverlayLabel(left,innerWidth-112,"");
        addBody(target,219);
        var copy=buttonAt("复制坐标",left+innerWidth-106,219,106,()->{
            var t=survey().target();
            if(t!=null){client.keyboard.setClipboard(ConstructionPlan.coordinates(t.pos()));notice("已复制目标坐标");}
        },true,false);
        hint(copy,"复制当前目标的世界坐标");
        var display=controller.options().display;
        var ring=buttonAt("推荐站位："+(display.recommendStand?"开":"关"),cellX(0,2),248,cellWidth(2),()->{
            display.recommendStand=!display.recommendStand;controller.saveOptions();refresh();
        },true,display.recommendStand);
        hint(ring,SettingHelp.text(SettingId.DISPLAY_RECOMMEND_STAND));
        var text=buttonAt("导航详情："+(display.navigationDetails?"开":"关"),cellX(1,2),248,cellWidth(2),()->{
            display.navigationDetails=!display.navigationDetails;controller.saveOptions();refresh();
        },true,display.navigationDetails);
        hint(text,SettingHelp.text(SettingId.DISPLAY_NAVIGATION_DETAILS));
    }
    private void materials(){
        if(survey()==null){caption("完成预检后查看每段所需材料。",left,84,innerWidth);return;}
        var area=buttonAt(local?"范围：下一段":"范围：本区",cellX(0,3),61,cellWidth(3),()->{local=!local;grid=null;refresh();},true,false);
        hint(area,"切换下一段和整个分区。每段最多 16 × 16 × 16 格。");
        buttonAt("仅缺料："+(shortages?"开":"关"),cellX(1,3),61,cellWidth(3),()->{shortages=!shortages;grid=null;refresh();},true,false);
        buttonAt("复制缺料清单",cellX(2,3),61,cellWidth(3),this::copyList,true,false);
        summary=new OverlayLabel(left,innerWidth,"");addBody(summary,89);
        if(grid==null)grid=new MaterialGrid(left,innerWidth,Math.max(66,bodyBottom-bodyTop-116));
        addBody(grid,116);
    }
    private List<SupplyList.Row<Item>> rows(boolean missing){
        var survey=survey();
        SurveyTotals totals=local?survey.nearest():survey.totals(survey.zone());
        if(totals==null)return List.of();
        var stock=controller.printer().stock();
        var rows=totals.supplies.rows(stock::available,Item::getMaxCount,missing);
        rows.sort(Comparator.comparing(row->net.minecraft.util.registry.Registry.ITEM.getId(row.item())));
        return rows;
    }
    private void copyList(){
        var list=rows(true);
        if(list.isEmpty()){notice("当前范围暂无缺料");return;}
        var text=new StringBuilder((survey().zone()+1)+" 区 · "+(local?"下一段":"本区")+" · 已加载部分\n");
        for(var row:list)text.append(row.item().getName().getString()).append(" × ").append(row.missing()).append('\n');
        client.keyboard.setClipboard(text.toString());notice("已复制 "+list.size()+" 种缺料");
    }
    private void setZones(LayerRange.Axis a,int n){
        int max=(int)Math.min(WorkZones.MAX,WorkZones.span(zones.bounds(),a));
        zones=new WorkZones(zones.bounds(),a,Math.max(1,Math.min(max,n)));mine=Math.min(mine,zones.count()-1);
        confirm=0;refresh();
    }
    private void team(){
        int w=cellWidth(4);
        if(zones.count()==1&&!manual){
            online=new OverlayLabel(left,innerWidth-270,"");addBody(online,61);
            var toggle=buttonAt("手动分区",left+innerWidth-258,61,126,()->{manual=true;refresh();},true,false);
            hint(toggle,"展开分区轴、区数和分工码");
            claim=buttonAt(plan.active(id)&&plan.crew().joined()?"退出合作":"合作打印",left+innerWidth-126,61,126,()->{
                if(survey()==null){apply();if(survey()==null)return;}
                plan.toggleCrew();refresh();
            },true,false);
            hint(claim,plan.active(id)&&plan.crew().joined()?"退出合作打印并保留本地计划":"自动错开队友正在打印的方块。向服务器发送投影校验码、进度和待建坐标");
            roster=new OverlayLabel(left,innerWidth,"");addBody(roster,91);
            return;
        }
        buttonAt("分区轴："+zones.axis(),cellX(0,4),61,w,()->setZones(LayerRange.Axis.values()[(zones.axis().ordinal()+1)%3],zones.count()),true,false);
        int x=cellX(1,4);
        buttonAt("−",x,61,32,()->setZones(zones.axis(),zones.count()-1),zones.count()>1,false);
        caption(zones.count()+" 个区",x+48,65,w-80);
        buttonAt("＋",x+w-32,61,32,()->setZones(zones.axis(),zones.count()+1),zones.count()<Math.min(WorkZones.MAX,WorkZones.span(zones.bounds(),zones.axis())),false);
        var copy=buttonAt("复制分工码",cellX(2,4),61,w,()->{
            client.keyboard.setClipboard(zones.code(plan.fingerprint(id)));notice("已复制分工码，队友导入后各自选区");
        },true,false);
        hint(copy,"分享投影校验码、摆放、分区轴和区数，不包含服务器地址或存档路径");
        var read=buttonAt("导入分工码",cellX(3,4),61,w,()->{
            zones=WorkZones.parse(client.keyboard.getClipboard(),plan.fingerprint(id),zones.bounds());
            mine=0;refresh();notice("已读取分区，请选择自己负责的区域");
        },true,false);
        hint(read,"匹配投影文件、维度和摆放，应用前可调整自己的分区");
        online=new OverlayLabel(left,innerWidth-132,"");addBody(online,91);
        if(zones.count()==1){
            buttonAt("整图合作",left+innerWidth-126,91,126,()->{manual=false;refresh();},true,false);
            online.setMessage(new net.minecraft.text.LiteralText("手动分区"));online=null;
            return;
        }
        claim=buttonAt(plan.crew().joined()?"退出合作":(zones.count()==1?"合作打印":"分区协作"),left+innerWidth-126,91,126,()->{
            plan.toggleCrew();refresh();
        },true,false);
        hint(claim,plan.crew().joined()?"退出合作打印并保留本地计划":(zones.count()==1?"与队友同时打印整图，自动错开相同方块。向服务器发送投影校验码、进度和待建坐标":"按已选区域协作。向服务器发送投影校验码、分区和进度"));
        for(int i=0;i<zones.count();i++){
            int index=i;
            var row=buttonAt("",cellX(i%2,2),119+(i/2)*27,cellWidth(2),()->{mine=index;refresh();},true,i==mine);
            hint(row,"将本区设为负责区域，应用后限制打印机与导航");
            regions.add(row);
        }
    }
    @Override protected void updateMenu(){
        if(zones==null && controller.planRenderer(id)!=null){prepare();if(zones!=null)refresh();return;}
        if(displayed!=survey()){refresh();return;}
        if(confirm!=0 && System.nanoTime()>=confirm){confirm=0;refresh();return;}
        if(++ticks%5==0)updateData();
    }
    private void updateData(){
        var s=survey();
        if(skip!=null)skip.active=s!=null && s.target()!=null;
        if(online!=null){
            var crew=plan.crew();
            online.setMessage(new net.minecraft.text.LiteralText((zones.count()==1?"整图合作  ·  ":"选择负责区域  ·  ")+crew.label()));
            boolean joined=s!=null&&crew.joined();
            if(roster!=null){
                online.setMessage(new net.minecraft.text.LiteralText(joined?crew.label():crew.available()?"整图合作":"服务器未启用合作打印"));
                roster.setMessage(new net.minecraft.text.LiteralText(joined?crew.roster():""));
            }
            claim.active=!draftDirty() && (s!=null||roster!=null) && (crew.available()||joined);
        }
        for(int i=0;i<regions.size();i++){
            String value=zones.count()==1?"整图":(mine==i?"我  ·  ":"")+zones.label(i);
            if(s!=null&&zones.equals(s.zones())){
                var member=zones.count()==1?null:plan.crew().member(i);
                if(member!=null && (mine!=i || !plan.crew().granted())){
                    var other=member.progress();
                    value=zones.label(i)+"  ·  "+member.player()+"  "+other.matched()+" / "+other.total()+(other.scanned()?"":"  部分");
                    regions.get(i).setMessage(new net.minecraft.text.LiteralText(value));continue;
                }
                var t=s.totals(i);
                value+="    "+t.matched+" / "+t.total;
                if(t.count(Issue.UNKNOWN)>0)value+="  ·  待加载 "+t.count(Issue.UNKNOWN);
            }
            regions.get(i).setMessage(new net.minecraft.text.LiteralText(value));
        }
        if(s==null)return;
        for(var e:issues.entrySet()){
            long n=s.totals(s.zone()).count(e.getKey());
            e.getValue().active=n>0&&!draftDirty();
            e.getValue().setMessage(new net.minecraft.text.LiteralText(e.getKey().label+"    "+n));
        }
        if(page==0&&target!=null) {
            var t=s.target();target.setMessage(new net.minecraft.text.LiteralText(plan.targetLabel()+(t==null?"":"   ·   "+ConstructionPlan.coordinates(t.pos()))));
        }
        if(page==1&&grid!=null&&summary!=null){
            var rows=rows(shortages);
            grid.rows(rows.stream().map(r->new PlacementAnalysis.Material(r.item(),r.required(),r.missing(),0,
                r.available()==Long.MAX_VALUE?r.required():r.available())).toList(),false);
            var box=s.nearestBounds();
            String prefix=local?(box==null?"暂无目标":ConstructionPlan.coordinates(box.min())+"  ～  "+ConstructionPlan.coordinates(box.max())):s.zones().label(s.zone());
            long slots=0;
            for(var row:rows)slots+=row.slots();
            var section=local?s.nearest():s.totals(s.zone());
            String scope=section!=null && section.count(Issue.UNKNOWN)>0?"  ·  待加载 "+section.count(Issue.UNKNOWN):"";
            String need=section!=null && section.count(Issue.UNKNOWN)>0&&section.materials().isEmpty()?"靠近后更新":"缺料占 "+slots+" 格";
            summary.setMessage(new net.minecraft.text.LiteralText(prefix+"  ·  "+need+scope+(s.initialComplete()?"":"  ·  扫描中")));
        }
    }
    private static final class Progress extends ButtonWidget {
        private final ConstructionPlan plan;
        Progress(int x,int w,ConstructionPlan plan){
            super(x,0,w,44,new net.minecraft.text.LiteralText("分区进度"),b->{},EMPTY);
            this.plan=plan;active=false;
        }
        @Override public void renderButton(MatrixStack ctx,int mx,int my,float delta){
            var s=plan.survey();if(s==null)return;
            var ui=IndependentUi.INSTANCE;var t=s.totals(s.zone());
            double pct=t.total==0?0:(double)t.matched/t.total;
            int x=this.x,y=this.y;
            ui.roundRect(x,y,x+width,y+height,UiTheme.CARD_RADIUS,UiTheme.SURFACE);
            ui.text(s.zones().label(s.zone())+"   ·   已建 "+t.matched+" / "+t.total,x+10,y+7,width-90,UiTheme.TEXT);
            ui.text((int)(pct*100)+"%",x+width-51,y+7,46,UiTheme.ACCENT);
            ui.roundRect(x+10,y+29,x+width-10,y+33,2,UiTheme.TRACK);
            if(pct>0)ui.roundRect(x+10,y+29,x+10+(width-20)*pct,y+33,2,UiTheme.ACCENT);
        }
    }
}
