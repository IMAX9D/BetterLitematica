package dev.betterlitematica.fabric;

import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;
import java.util.function.DoubleConsumer;

final class OverlayOpacitySlider extends SliderWidget {
    public int getX(){return x;} public int getY(){return y;} public void setX(int value){x=value;} public void setY(int value){y=value;}

    private final DoubleConsumer changed;
    private final String label;
    private final double minimum;
    private final boolean inline;
    private final UiMotion motion=new UiMotion();
    private Runnable commit;
    private boolean pendingCommit;
    void onCommit(Runnable commit){this.commit=commit;}
    void commitValue(){if(pendingCommit){pendingCommit=false;commit.run();}}
    @Override public void setFocused(boolean focused){super.setFocused(focused);if(!focused)commitValue();}
    @Override public boolean keyPressed(int key,int scan,int modifiers){boolean result=super.keyPressed(key,scan,modifiers);commitValue();return result;}
    private Runnable begin=()->{},end=()->{};
    void previewCallbacks(Runnable begin,Runnable end){this.begin=begin;this.end=end;}
    @Override public boolean mouseClicked(double x,double y,int button){
        boolean handled=super.mouseClicked(x,y,button);if(handled){motion.press();begin.run();}return handled;
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        try{return super.mouseReleased(x,y,button);}finally{if(button==0){end.run();commitValue();}}
    }
    OverlayOpacitySlider(int x,int width,float opacity,DoubleConsumer changed){
        this(x,width,30,"不透明度",0.05,false,opacity,changed);
    }
    OverlayOpacitySlider(int x,int width,int height,String label,double minimum,boolean inline,double initial,DoubleConsumer changed){
        super(x,0,width,height,new net.minecraft.text.LiteralText(""),Math.max(0,Math.min(1,(initial-minimum)/(1-minimum))));
        this.minimum=minimum;
        this.label=label;
        this.inline=inline;
        this.changed=changed;updateMessage();
    }
    float opacity(){return Math.round((minimum+value*(1-minimum))*100)/100f;}
    @Override protected void updateMessage(){setMessage(new net.minecraft.text.LiteralText(label+"："+Math.round(opacity()*100)+"%"));}
    @Override protected void applyValue(){if(changed!=null){changed.accept(opacity());pendingCommit=commit!=null;}}
    @Override public void renderButton(MatrixStack legacyMatrices,int mouseX,int mouseY,float delta){LegacyGuiContext context=new LegacyGuiContext(legacyMatrices);
        var ui=IndependentUi.INSTANCE;
        if(!inline){
        String label=getMessage().getString();int split=label.indexOf('：');
        if(split>0){String name=label.substring(0,split),value=label.substring(split+1);ui.text(name,getX(),getY(),width*.6,UiTheme.SECONDARY);double vw=ui.measure(value)+1;ui.text(value,getX()+width-vw,getY(),vw,UiTheme.TEXT);}
        else ui.text(label,getX(),getY(),width,UiTheme.TEXT);
        }
        double x=getX()+5+(width-10)*value,y=getY()+(inline?getHeight()/2.0:getHeight()-7);
        double hover=motion.hover(isHovered()||isFocused()),radius=5+hover*.6-motion.pressed()*.6;
        ui.roundRect(getX()+5,y-1.5,getX()+width-5,y+1.5,1.5,UiTheme.TRACK);
        ui.roundRect(getX()+5,y-1.5,x,y+1.5,1.5,UiTheme.ACCENT);
        ui.ring(x-radius,y-radius,x+radius,y+radius,radius,isFocused()?1:hover*.6);

        ui.roundRect(x-radius,y-radius,x+radius,y+radius,radius,UiTheme.DARK?UiTheme.TEXT:UiTheme.INPUT);
        ui.roundFrame(x-radius,y-radius,x+radius,y+radius,radius,UiMotion.mix(UiTheme.BORDER_STRONG,UiTheme.ACCENT,hover));
    }
}
