package dev.betterlitematica.fabric;
import dev.betterlitematica.runtime.SessionIo;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import java.util.*;
import java.util.function.Consumer;

final class BrowserGrid extends ButtonWidget {
    private static final int GAP=5;
    private int columns=1,rowHeight=30;
    private BrowserThumbnails thumbnails;
    void thumbnails(BrowserThumbnails next) {
        if(thumbnails==next)return;
        thumbnails=next;
        columns=next==null?1:2;rowHeight=next==null?30:102;
        scroll=0;dragging=false;hovered=-1;
        for(int i=0;i<entries.size();i++)if(entries.get(i).path().equals(selected)){scroll=(i/columns)*rowHeight;break;}
        clamp();
    }
    private final Consumer<SessionIo.FileEntry> choose,open;
    private List<SessionIo.FileEntry> entries=List.of();
    private String empty="",selected="";
    private double scroll;
    private boolean dragging;
    private int hovered=-1;
    private long hoverStart;
    BrowserGrid(int x,int width,int height,Consumer<SessionIo.FileEntry> open){this(x,width,height,open,open);}
    BrowserGrid(int x,int width,int height,Consumer<SessionIo.FileEntry> choose,Consumer<SessionIo.FileEntry> open){super(x,0,width,height,net.minecraft.text.Text.literal("投影文件"),b->{},DEFAULT_NARRATION_SUPPLIER);this.choose=choose;this.open=open;}
    void entries(List<SessionIo.FileEntry> next,String empty){boolean unchanged=entries.equals(next);entries=List.copyOf(next);this.empty=empty;if(!unchanged){scroll=0;hovered=-1;dragging=false;}}
    void selected(String path){selected=path==null?"":path;}
    String selectedPath(){return selected;}

    SessionIo.FileEntry previewHovered(){return visible&&active&&!dragging&&hovered>=0&&hovered<entries.size()&&System.nanoTime()-hoverStart>=350_000_000L&&!entries.get(hovered).directory()?entries.get(hovered):null;}
    double scrollOffset(){return scroll;}
    private int cardWidth(){return (width-10-(columns-1)*GAP)/columns;}
    private int content(){return ((entries.size()+columns-1)/columns)*rowHeight;}
    private int maxScroll(){return Math.max(0,content()-height);}
    private void clamp(){scroll=Math.max(0,Math.min(scroll,maxScroll()));hovered=-1;}
    private int hit(double x,double y){
        if(!visible||!active||!isMouseOver(x,y))return -1;
        double dx=x-getX(),dy=y-getY()+scroll;int w=cardWidth(),col=(int)(dx/(w+GAP)),row=(int)(dy/rowHeight);
        if(col>=columns||dx-col*(w+GAP)>=w||dy-row*rowHeight>=rowHeight-GAP)return -1;
        int index=row*columns+col;return index<entries.size()?index:-1;
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double amount){if(!visible||!active||!isMouseOver(x,y))return false;scroll-=amount*rowHeight;clamp();return true;}
    @Override public boolean mouseClicked(net.minecraft.client.gui.Click click,boolean doubled){double x=click.x(),y=click.y();int button=click.button();
        if(!visible||!active||button!=0||!isMouseOver(x,y))return false;setFocused(true);
        dragging=maxScroll()>0&&x>=getX()+width-8;
        if(dragging)dragTo(y);else{int index=hit(x,y);if(index>=0){var entry=entries.get(index);motion(index).press();selected=entry.path();if(entry.directory())open.accept(entry);else choose.accept(entry);}}return true;
    }
    private void dragTo(double y){double thumb=Math.max(18,height*(double)height/Math.max(1,content()));scroll=(y-getY()-thumb/2)/Math.max(1,height-thumb)*maxScroll();clamp();}
    @Override public boolean mouseDragged(net.minecraft.client.gui.Click click,double dx,double dy){double x=click.x(),y=click.y();int button=click.button();if(!active||!dragging||button!=0)return false;dragTo(y);return true;}
    @Override public boolean mouseReleased(net.minecraft.client.gui.Click click){double x=click.x(),y=click.y();int button=click.button();boolean was=dragging;dragging=false;return was;}
    @Override public boolean keyPressed(net.minecraft.client.input.KeyInput keyInput){int key=keyInput.key(),scan=keyInput.scancode(),modifiers=keyInput.modifiers();
        if(!visible||!active)return false;
        if(entries.isEmpty())return false;
        int current=-1;for(int i=0;i<entries.size();i++)if(entries.get(i).path().equals(selected)){current=i;break;}
        int next=current<0?Math.min(entries.size()-1,(int)(scroll/rowHeight)*columns):current;
        if(key==257||key==335){open.accept(entries.get(next));return true;}
        if(key==264){if(current>=0)next+=columns;}else if(key==265){if(current>=0)next-=columns;}
        else if(key==262&&columns>1)next++;else if(key==263&&columns>1)next--;
        else if(key==267)next+=columns*Math.max(1,height/rowHeight);else if(key==266)next-=columns*Math.max(1,height/rowHeight);
        else if(key==268)next=0;else if(key==269)next=entries.size()-1;else return false;
        next=Math.max(0,Math.min(entries.size()-1,next));int top=(next/columns)*rowHeight;
        if(top<scroll)scroll=top;else if(top+rowHeight>scroll+height)scroll=top+rowHeight-height;
        clamp();selected=entries.get(next).path();choose.accept(entries.get(next));return true;
    }

    static double marqueeOffset(double overflow,double seconds){
        if(overflow<=0)return 0;double travel=overflow/28.0,phase=Math.max(0,seconds)%(2*travel+1.6);
        if(phase<0.8)return 0;if(phase<0.8+travel)return (phase-0.8)*28;
        if(phase<1.6+travel)return overflow;return Math.max(0,overflow-(phase-1.6-travel)*28);
    }
    private final Map<Integer,UiMotion> motion=new LinkedHashMap<>();
    private UiMotion motion(int index){if(motion.size()>128)motion.clear();return motion.computeIfAbsent(index,key->new UiMotion());}
    void trackHover(double x,double y,long now){int next=hit(x,y);if(next!=hovered){hovered=next;hoverStart=now;}}
    @Override public void drawIcon(DrawContext ctx,int mouseX,int mouseY,float delta){
        var ui=IndependentUi.INSTANCE;int hover=hit(mouseX,mouseY),w=cardWidth();long now=System.nanoTime();
        trackHover(mouseX,mouseY,now);
        ui.clip(getX(),getY(),getX()+width,getY()+height);
        try{
            if(entries.isEmpty())ui.text(empty,getX()+4,getY()+6,width-8,UiTheme.SECONDARY);
            int first=(int)(scroll/rowHeight),last=Math.min((entries.size()+columns-1)/columns,(int)Math.ceil((scroll+height)/rowHeight));
            if(thumbnails!=null)thumbnails.visible(entries,first*columns,Math.min(entries.size(),last*columns));
            for(int row=first;row<last;row++)for(int col=0;col<columns;col++){
                int index=row*columns+col;if(index>=entries.size())break;var file=entries.get(index);
                int x=getX()+col*(w+GAP);double y=getY()+row*rowHeight-scroll;
                boolean chosen=file.path().equals(selected);double over=motion(index).hover(index==hover);
                int fill=chosen?UiMotion.mix(UiTheme.SELECTED,UiTheme.PRESSED,over*.6):UiMotion.alpha(UiTheme.HOVER,over);
                if((fill>>>24)!=0)ui.roundRect(x,y,x+w,y+rowHeight-GAP,UiTheme.BUTTON_RADIUS,fill);
                if(chosen)ui.roundRect(x+1,y+6,x+3,y+rowHeight-GAP-6,1,UiTheme.ACCENT);

                if(thumbnails!=null){
                    if(!chosen){
                        ui.roundRect(x,y,x+w,y+rowHeight-GAP,UiTheme.CARD_RADIUS,UiMotion.mix(UiTheme.SURFACE,UiTheme.HOVER,over));
                        ui.roundFrame(x,y,x+w,y+rowHeight-GAP,UiTheme.CARD_RADIUS,UiTheme.BORDER);
                    }
                    thumbnails.draw(file,x+(w-70)/2.0,y+3,70);
                }else ui.glyph(file.directory()?dev.betterlitematica.runtime.UiGlyphArt.Kind.FOLDER:dev.betterlitematica.runtime.UiGlyphArt.Kind.FILE,x+8,y+(rowHeight-GAP-13)/2.0,13,file.directory()||chosen?UiTheme.ACCENT:UiTheme.MUTED);
                double tx=x+(thumbnails==null?28:7),ty=y+(thumbnails==null?(rowHeight-GAP-ui.lineHeight())/2.0-.5:76),space=w-(thumbnails==null?34:14);
                if(index==hover&&ui.measure(file.name())>space){
                    ui.clip(tx,y+2,x+w-6,y+rowHeight-GAP-2);
                    try{ui.rawText(file.name(),tx-marqueeOffset(ui.measure(file.name())-space,(now-hoverStart)/1e9),ty,UiTheme.TEXT);}finally{ui.unclip();}
                }else ui.text(file.name(),tx,ty,space,chosen?UiTheme.TEXT:UiTheme.SECONDARY);
            }
        }finally{ui.unclip();}
        if(maxScroll()>0){double thumb=Math.max(18,height*(double)height/content()),y=getY()+(height-thumb)*scroll/maxScroll();ui.roundRect(getX()+width-4,getY(),getX()+width-2,getY()+height,1,UiMotion.alpha(UiTheme.TRACK,.8));ui.roundRect(getX()+width-4,y,getX()+width-2,y+thumb,1,UiTheme.THUMB);}
        if(isFocused())ui.roundFrame(getX()-2,getY()-2,getX()+width-7,getY()+height+2,UiTheme.CARD_RADIUS,UiMotion.alpha(UiTheme.ACCENT,.5));
    }
}
