package dev.betterlitematica.fabric;
import dev.betterlitematica.core.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import java.util.*;
import java.util.function.Consumer;

final class VerificationList extends ButtonWidget {
    record Row(VerificationReport.Key key,long count,boolean ignored){}
    private static final int ROW=44;private List<Row> rows=List.of();private double scroll;private boolean dragging;private String emptyMessage="尚未校验";
    private final Consumer<VerificationReport.Key> ignore;
    private Consumer<VerificationReport.Key> locate=key->{};
    void onLocate(Consumer<VerificationReport.Key> action){locate=action;}
    private long hoverSince;private int hoverRow=-1;
    private final Map<String,String> names=new HashMap<>();
    private final Map<String,net.minecraft.item.ItemStack> icons=new LinkedHashMap<>();
    private static net.minecraft.block.Block block(String state){int start=state.indexOf('{'),end=state.indexOf('}');String id=start>=0&&end>start?state.substring(start+1,end):state.split("\\[",2)[0];var key=net.minecraft.util.Identifier.tryParse(id);return key!=null&&net.minecraft.registry.Registries.BLOCK.containsId(key)?net.minecraft.registry.Registries.BLOCK.get(key):null;}
    static net.minecraft.item.ItemStack icon(String state){var block=block(state);if(block==null)return net.minecraft.item.ItemStack.EMPTY;if(block==net.minecraft.block.Blocks.WATER)return new net.minecraft.item.ItemStack(net.minecraft.item.Items.WATER_BUCKET);if(block==net.minecraft.block.Blocks.LAVA)return new net.minecraft.item.ItemStack(net.minecraft.item.Items.LAVA_BUCKET);return new net.minecraft.item.ItemStack(block.asItem());}
    private void drawIcon(IndependentUi ui,String state,double x,double y){
        var stack=icons.get(state);if(stack==null){if(icons.size()>=256)icons.clear();stack=icon(state);icons.put(state,stack);}
        if(!stack.isEmpty())ui.item(stack,x,y,26);
        else{var block=block(state);ui.roundFrame(x+3,y+3,x+23,y+23,5,UiTheme.BORDER);ui.centered(block!=null&&block.getDefaultState().isAir()?"—":"?",x,y,26,26,UiTheme.SECONDARY);}
    }
    VerificationList(int x,int width,int height,Consumer<VerificationReport.Key> ignore){super(x,0,width,height,net.minecraft.text.Text.literal("校验结果"),b->{},DEFAULT_NARRATION_SUPPLIER);this.ignore=ignore;}
    void rows(List<Row> value,boolean reset){rows=List.copyOf(value);if(reset)scroll=0;clamp();}
    void emptyMessage(String value){emptyMessage=value;}
    private static int tone(Comparison type){return switch(type){case MISSING,UNKNOWN->UiTheme.WARNING;case EXTRA,WRONG_BLOCK->UiTheme.ERROR;case WRONG_STATE->UiTheme.WARNING;case MATCH->UiTheme.SUCCESS;};}
    static String type(Comparison type){return switch(type){case MATCH->"一致";case MISSING->"缺失";case EXTRA->"多余";case WRONG_BLOCK->"方块错误";case WRONG_STATE->"状态错误";case UNKNOWN->"未知";};}
    private String name(String state){return names.computeIfAbsent(state,s->{int start=s.indexOf('{'),end=s.indexOf('}');String id=start>=0&&end>start?s.substring(start+1,end):s.split("\\[",2)[0];var key=net.minecraft.util.Identifier.tryParse(id);return key!=null&&net.minecraft.registry.Registries.BLOCK.containsId(key)?net.minecraft.registry.Registries.BLOCK.get(key).getName().getString():s.isEmpty()?"未知":s;});}
    static String describe(VerificationReport.Key key) {
        String name=AnalysisScreen.localizedStateName(key.type()==Comparison.EXTRA?key.actual():key.expected());
        if(key.type()==Comparison.WRONG_BLOCK)return name+" → "+AnalysisScreen.localizedStateName(key.actual());
        if(key.type()!=Comparison.WRONG_STATE)return name;
        var state=properties(key.expected());var actual=properties(key.actual());
        var differences=new StringJoiner("  ·  ");
        for(var prop:state.entrySet()){
            String other=actual.get(prop.getKey());
            if(Objects.equals(prop.getValue(),other)||other==null)continue;
            String label=switch(prop.getKey()){
                case "facing"->"朝向";case "axis"->"轴向";case "half"->"半部";case "type"->"类型";
                case "waterlogged"->"含水";case "powered"->"充能";case "open"->"开启";case "lit"->"点亮";
                case "age"->"生长阶段";case "level"->"等级";case "layers"->"层数";case "rotation"->"角度";
                case "delay"->"延迟";case "mode"->"模式";case "shape"->"形状";case "part"->"部位";
                case "hinge"->"门轴";case "note"->"音调";case "power"->"能量";case "face"->"附着面";
                case "extended"->"伸出";case "hanging"->"悬挂";case "persistent"->"常驻";
                case "north","south","east","west","up","down"->translate(prop.getKey())+"侧";
                default->"属性";
            };
            differences.add(label+" "+translate(prop.getValue())+" → "+translate(other));
        }
        return differences.length()==0?name:name+"  ·  "+differences;
    }
    private static Map<String,String> properties(String state){
        var props=new LinkedHashMap<String,String>();int start=state.indexOf('['),end=state.lastIndexOf(']');
        if(start>=0&&end>start)for(String part:state.substring(start+1,end).split(",")){
            int i=part.indexOf('=');if(i>0)props.put(part.substring(0,i).trim(),part.substring(i+1).trim());
        }
        return props;
    }
    private static String translate(String raw){
        return switch(raw){
            case "north"->"北";case "south"->"南";case "east"->"东";case "west"->"西";
            case "up","top","upper"->"上";case "down","bottom","lower"->"下";case "left"->"左";case "right"->"右";
            case "head"->"头";case "foot"->"尾";case "true"->"是";case "false"->"否";case "double"->"双层";
            case "compare"->"比较";case "subtract"->"减法";case "wall"->"墙面";case "floor"->"地面";case "ceiling"->"天花板";
            case "straight"->"直";case "outer_left"->"左外角";case "outer_right"->"右外角";case "inner_left"->"左内角";
            case "inner_right"->"右内角";case "none"->"无";case "side"->"侧";case "low"->"低";case "tall"->"高";
            case "x","y","z"->raw.toUpperCase(Locale.ROOT);
            default->raw;
        };
    }
    private int max(){return Math.max(0,rows.size()*ROW-height);}private void clamp(){scroll=Math.max(0,Math.min(max(),scroll));}
    private int hit(double x,double y){if(!isMouseOver(x,y)||x>=getX()+width-8)return -1;int i=(int)((y-getY()+scroll)/ROW);return i>=0&&i<rows.size()?i:-1;}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double amount){if(!isMouseOver(x,y))return false;scroll-=amount*ROW;clamp();return true;}
    @Override public boolean mouseClicked(net.minecraft.client.gui.Click click,boolean doubled){double x=click.x(),y=click.y();int button=click.button();if(!active||button!=0||!isMouseOver(x,y))return false;setFocused(true);if(x>=getX()+width-8&&max()>0){dragging=true;drag(y);return true;}int i=hit(x,y);if(i>=0){double relative=y-(getY()+i*ROW-scroll);if(relative>=ROW-4)return true;
        var row=rows.get(i);
        if(x>=getX()+width-67){
            if(relative>=9 && relative<31 && x>=getX()+width-62&&x<getX()+width-14){motion(i*2+1).press();ignore.accept(row.key());}
        }else if(!row.ignored() && row.key().type()!=Comparison.UNKNOWN){motion(i*2).press();locate.accept(row.key());}}return true;}
    private void drag(double y){double thumb=Math.max(18,height*(double)height/Math.max(1,rows.size()*ROW));scroll=(y-getY()-thumb/2)/Math.max(1,height-thumb)*max();clamp();}
    @Override public boolean mouseDragged(net.minecraft.client.gui.Click click,double dx,double dy){double x=click.x(),y=click.y();int button=click.button();if(!dragging||button!=0)return false;drag(y);return true;}
    @Override public boolean mouseReleased(net.minecraft.client.gui.Click click){double x=click.x(),y=click.y();int button=click.button();boolean old=dragging;dragging=false;return old;}
    @Override public boolean keyPressed(net.minecraft.client.input.KeyInput keyInput){int key=keyInput.key(),scan=keyInput.scancode(),mods=keyInput.modifiers();switch(key){case 264->scroll+=ROW;case 265->scroll-=ROW;case 267->scroll+=height;case 266->scroll-=height;case 268->scroll=0;case 269->scroll=max();default->{return false;}}clamp();return true;}
    private final Map<Integer,UiMotion> motion=new LinkedHashMap<>();
    private UiMotion motion(int index){if(motion.size()>128)motion.clear();return motion.computeIfAbsent(index,key->new UiMotion());}
    @Override public void drawIcon(DrawContext ctx,int mx,int my,float delta){var ui=IndependentUi.INSTANCE;int hovered=hit(mx,my);ui.clip(getX(),getY(),getX()+width,getY()+height);try{
        if(rows.isEmpty())ui.text(emptyMessage,getX()+6,getY()+6,width-12,UiTheme.SECONDARY);
        int first=(int)(scroll/ROW),last=Math.min(rows.size(),(int)Math.ceil((scroll+height)/ROW));for(int i=first;i<last;i++){var row=rows.get(i);double y=getY()+i*ROW-scroll;double over=motion(i*2).hover(i==hovered),bottom=y+ROW-4;ui.roundRect(getX(),y,getX()+width-10,bottom,UiTheme.CARD_RADIUS,UiMotion.mix(UiTheme.SURFACE,UiTheme.HOVER,over));ui.roundFrame(getX(),y,getX()+width-10,bottom,UiTheme.CARD_RADIUS,UiMotion.mix(UiTheme.BORDER,UiTheme.BORDER_STRONG,over));ui.sheen(getX(),y+ui.pixel(),getX()+width-10,UiTheme.CARD_RADIUS);
            int tone=tone(row.key().type());if(row.ignored())tone=UiTheme.MUTED;ui.roundRect(getX()+4,y+10,getX()+6,bottom-10,1,tone);
            drawIcon(ui,row.key().expected(),getX()+8,y+7);ui.glyph(dev.betterlitematica.runtime.UiGlyphArt.Kind.NEXT,getX()+38,y+15,10,UiTheme.MUTED);drawIcon(ui,row.key().actual(),getX()+50,y+7);
            String head=type(row.key().type());ui.text(head,getX()+86,y+5,width-161,row.ignored()?UiTheme.MUTED:tone);ui.text("× "+row.count(),getX()+86+ui.measure(head)+8,y+5,60,UiTheme.MUTED);ui.text(row.key().type()==Comparison.WRONG_STATE?describe(row.key()):name(row.key().expected())+" → "+name(row.key().actual()),getX()+86,y+21,width-215,UiTheme.SECONDARY);
            if(!row.ignored() && row.key().type()!=Comparison.UNKNOWN)ui.centered("定位",getX()+width-118,y+9,47,20,UiTheme.ACCENT);
            var press=motion(i*2+1);double h=press.hover(i==hovered&&mx>=getX()+width-62&&mx<getX()+width-14&&my>=y+9&&my<y+31);MenuScreen.MenuButton.paint(ui,getX()+width-62,y+9,48,20,row.ignored()?MenuScreen.Look.PRIMARY:MenuScreen.Look.STANDARD,true,false,h,press.pressed());ui.centered(row.ignored()?"恢复":"忽略",getX()+width-62,y+9,48,20,row.ignored()?UiTheme.FOCUS:UiTheme.TEXT);
        }
    }finally{ui.unclip();}if(max()>0){double thumb=Math.max(18,height*(double)height/(rows.size()*ROW)),y=getY()+(height-thumb)*scroll/max();ui.roundRect(getX()+width-4,getY(),getX()+width-2,getY()+height,1,UiMotion.alpha(UiTheme.TRACK,.8));ui.roundRect(getX()+width-4,y,getX()+width-2,y+thumb,1,UiTheme.THUMB);}
        if(isFocused())ui.roundFrame(getX()-2,getY()-2,getX()+width-7,getY()+height+2,UiTheme.CARD_RADIUS,UiMotion.alpha(UiTheme.ACCENT,.5));
        if(hovered!=hoverRow || dragging){hoverRow=hovered;hoverSince=System.nanoTime();}
        if(!dragging && hovered>=0 && mx<getX()+width-68 && System.nanoTime()-hoverSince>=350_000_000L){
            var row=rows.get(hovered);if(row.ignored()||row.key().type()==Comparison.UNKNOWN)return;
            int y=Math.max(getY(),Math.min(getY()+height-26,my+14));
            MenuScreen.tooltip(ui,getX(),y,204,24);
            ui.text("点击定位最近一处同类错误",getX()+7,y+6,190,UiTheme.TEXT);
        }
    }
}
