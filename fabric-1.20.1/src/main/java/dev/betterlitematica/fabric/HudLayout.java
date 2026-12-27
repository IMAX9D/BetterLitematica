package dev.betterlitematica.fabric;

import dev.betterlitematica.core.UiViewport;
import net.minecraft.client.MinecraftClient;

record HudLayout(UiViewport viewport,double left,double top,double right,double bottom,
                 double statusWidth,double informationWidth,java.util.List<Rect> occupied) {
    record Rect(double left,double top,double right,double bottom){}
    void reserve(double x,double y,double width,double height){
        occupied.add(new Rect(x-3,y-3,x+width+3,y+height+3));
    }
    boolean free(double cx,double cy,double halfWidth,double halfHeight){
        for(int i=0;i<occupied.size();i++){
            var r=occupied.get(i);
            if(cx+halfWidth>r.left() && cx-halfWidth<r.right() && cy+halfHeight>r.top() && cy-halfHeight<r.bottom())return false;
        }
        return true;
    }
    void panel(IndependentUi ui,double x,double y,double width,double height){
        reserve(x,y,width,height);
        card(ui,x,y,width,height);
    }
    static final double GAP=6;
    static boolean menuHidesHud(net.minecraft.client.gui.screen.Screen screen){return screen!=null&&!(screen instanceof ModeWheelScreen);}
    static HudLayout of(MinecraftClient client,boolean doubleInformation){
        var w=client.getWindow();
        return of(UiViewport.fit(Math.max(1,w.getFramebufferWidth()),Math.max(1,w.getFramebufferHeight()),
            Math.max(1,w.getScaledWidth()),Math.max(1,w.getScaledHeight()),w.getScaleFactor()),doubleInformation);
    }
    static HudLayout of(UiViewport view,boolean doubleInformation){
        double left=view.localPixelX(view.pixelWidth()*.05),right=view.localPixelX(view.pixelWidth()*.95);
        double top=view.localPixelY(view.pixelHeight()*.05),bottom=view.localPixelY(view.pixelHeight()*.95);
        double available=right-left;
        double status=150;
        double information=doubleInformation?Math.min(228,(available-status-GAP*2)/2):228;
        return new HudLayout(view,left,top,right,bottom,status,information,new java.util.ArrayList<>(6));
    }
    private double toolEdgePixels(){return Math.max(8,5*viewport.scale());}
    double toolLeft(){return viewport.localPixelX(toolEdgePixels());}
    double toolBottom(){return viewport.localPixelY(viewport.pixelHeight()-toolEdgePixels());}
    static void card(IndependentUi ui,double x,double y,double width,double height){
        double radius=UiTheme.CARD_RADIUS;

        ui.roundRect(x,y,x+width,y+height,radius,UiTheme.OVERLAY_PANEL);
        ui.roundFrame(x,y,x+width,y+height,radius,UiMotion.alpha(UiTheme.BORDER,.85));
        ui.sheen(x,y+ui.pixel(),x+width,radius);
    }
}
