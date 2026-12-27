package dev.betterlitematica.fabric;

import dev.betterlitematica.construction.GuideProjection;
import dev.betterlitematica.core.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;

import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Capture the actual world camera and projection before the HUD switches to orthographic rendering. */
final class NavigationDisplay {
    private final MinecraftClient client;
    private final ConstructionPlan plan;
    private final NavigationInk ink=new NavigationInk();
    private final Matrix4f viewProjection=new Matrix4f();
    private final java.nio.FloatBuffer temp=java.nio.FloatBuffer.allocate(16);
    private final Matrix4f legacyModel=new Matrix4f();
    private Matrix4f convert(net.minecraft.util.math.Matrix4f src,Matrix4f out){
        // JOML may read a FloatBuffer through its native address. This buffer
        // is heap-backed, so pass the backing array explicitly.
        temp.clear();src.writeColumnMajor(temp);return out.set(temp.array());
    }
    private final Vector4f clip=new Vector4f(),top=new Vector4f();
    private final Vector4f stand=new Vector4f();
    private double yawDelta,pitchDelta,horizontalFraction,range;
    private Vec3i target;
    private long changed;
    private double startX,startY,startZ,cx,cy,cz;
    private double distance,near,pulse;
    private int core,color,rearSide=1;
    private boolean frame;
    private GuideProjection.Pin pin;

    NavigationDisplay(MinecraftClient client,ConstructionPlan plan){this.client=client;this.plan=plan;}
    void reset(){target=null;pin=null;frame=false;}
    GuideProjection.Pin pin(){return pin;}

    void render(WorldRenderContext context,StandAdvisor.Tip tip) {
        frame=false;
        var pos=plan.marker();
        if(pos==null || client.player==null || client.options.hudHidden || HudLayout.menuHidesHud(client.currentScreen)
                || context.matrixStack()==null || context.projectionMatrix()==null){reset();return;}
        var camera=context.camera().getPos();
        var eye=client.player.getEyePos();
        var now=System.nanoTime();
        double x=pos.x()+.5,y=pos.y()+.5,z=pos.z()+.5;
        if(!pos.equals(target)){
            boolean slide=target!=null && Math.abs(cx-x)+Math.abs(cy-y)+Math.abs(cz-z)<48;
            startX=slide?cx:x;startY=slide?cy:y;startZ=slide?cz:z;
            target=pos;changed=now;
        }
        double t=GuideProjection.ease((now-changed)/185_000_000d);
        cx=startX+(x-startX)*t;cy=startY+(y-startY)*t;cz=startZ+(z-startZ)*t;
        distance=eye.distanceTo(new net.minecraft.util.math.Vec3d(x,y,z));
        near=1-GuideProjection.ease((distance-3.35)/2.15);
        pulse=.5+.5*Math.sin(now*3.15e-9);
        core=plan.markerTint();
        color=core==UiTheme.NAV_READY?UiTheme.NAV_GOLD:core;
        convert(context.projectionMatrix(),viewProjection).mul(convert(context.matrixStack().peek().getPositionMatrix(),legacyModel));
        clip.set((float)(cx-camera.x),(float)(cy-camera.y),(float)(cz-camera.z),1);
        top.set(clip);top.y+=.55f;
        viewProjection.transform(clip);viewProjection.transform(top);
        double dx=cx-camera.x,dy=cy-camera.y,dz=cz-camera.z;
        range=Math.sqrt(dx*dx+dy*dy+dz*dz);
        double horizontal=Math.hypot(dx,dz);
        horizontalFraction=horizontal/Math.max(range,1e-6);
        yawDelta=Math.atan2(-dx,dz)-Math.toRadians(context.camera().getYaw());
        pitchDelta=Math.atan2(-dy,horizontal)-Math.toRadians(context.camera().getPitch());
        stand.w=-1;
        if(tip!=null){
            var p=tip.feet();
            double dist2=client.player.squaredDistanceTo(p.x()+.5,p.y(),p.z()+.5);
            if(dist2>1.5 && dist2<72*72){
                stand.set((float)(p.x()+.5-camera.x),(float)(p.y()+.05-camera.y),(float)(p.z()+.5-camera.z),1);
                viewProjection.transform(stand);
            }
        }
        frame=true;
        NavigationWorld.draw(client,context,pos,tip,UiMotion.mix(color,core,near),near,pulse,.55+.45*t);
    }

    void hud(IndependentUi ui,HudLayout layout){
        if(!frame || target==null || !target.equals(plan.marker())){pin=null;return;}
        var view=layout.viewport();
        double w=view.pixelWidth()/(2*view.scale()),h=view.pixelHeight()/(2*view.scale());
        double centerX=UiViewport.WIDTH/2d,centerY=UiViewport.HEIGHT/2d;
        double margin=Math.min(32,Math.min(w,h)*.22);
        double lower=h-margin;
        double gui=view.guiScale()/view.scale();
        layout.reserve(centerX-99*gui,centerY+h-46*gui,198*gui,46*gui);
        double projectedX=clip.x*w,projectedY=-clip.y*h;
        if(projectedY>0 && Math.abs(projectedX/projectedY)*lower<108*view.guiScale()/view.scale()+24)
            lower=Math.max(64,h-48*view.guiScale()/view.scale()-15);
        pin=GuideProjection.camera(clip.x,clip.y,clip.w,w,h,-w+margin,-h+margin,w-margin,lower,rearSide,
            yawDelta,pitchDelta,horizontalFraction,range);
        if(pin==null)return;
        if(Math.abs(pin.x())>5)rearSide=pin.x()>0?1:-1;
        double x=centerX+pin.x(),y=centerY+pin.y();
        double angle=pin.angle();
        if(stand.w>.05){
            double sx=w*stand.x/stand.w,sy=-h*stand.y/stand.w-11-pulse*2;
            boolean clear=Math.abs(sx)<w-margin && sy> -h+margin && sy<Math.min(lower,h-40)
                && Math.hypot(sx,sy)>22 && Math.hypot(sx-pin.x(),sy-pin.y())>27
                && (Math.abs(sx-pin.x())>52 || sy>pin.y() || sy<pin.y()-90);
            if(clear && layout.free(centerX+sx,centerY+sy-4,10,13))
                ink.landing(view,centerX+sx,centerY+sy);
        }
        if(pin.edge()){
            double labelX=0,labelY=0;
            // Preserve the true direction even when the anchor has to slide
            // around the badges, supply list, inspector or hotbar.
            double preferred=Math.atan2(pin.y(),pin.x());
            for(int i=0;i<121;i++){
                double theta=preferred+((i&1)==0?1:-1)*((i+1)/2)*Math.PI/180;
                double ux=Math.cos(theta),uy=Math.sin(theta);
                double radius=Math.min((w-margin)/Math.abs(ux),(uy>0?lower:h-margin)/Math.abs(uy));
                double px=centerX+ux*radius,py=centerY+uy*radius;
                double offset=25+12*Math.abs(ux);
                double lx=px-ux*offset,ly=py-uy*offset;
                if(layout.free(px,py,16,16)&&layout.free(lx,ly,23,10)){
                    x=px;y=py;labelX=lx;labelY=ly;break;
                }
            }
            ink.draw(view,x,y,true,angle,color,core,1+.045*pulse,1);
            if(labelX!=0||labelY!=0)distance(ui,labelX,labelY,1);
            return;
        }
        double fade=1-near;
        if(distance<2.05 && layout.free(x,y,24,24)){
            // At arm's length all four physical corners can be outside the view.
            // Keep the center transparent, including the crosshair itself.
            double fadeIn=GuideProjection.ease((2.05-distance)/.55);
            if(Math.hypot(pin.x(),pin.y())<28){x=centerX;y=centerY;}
            for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2){
                for(int pass=0;pass<=1;pass++){
                    double pad=pass==0?1:0,dx=x+i*17,dy=y+j*17;
                    int tint=UiMotion.alpha(pass==0?UiTheme.NAV_INK:core,fadeIn*.95);
                    ui.roundRect(Math.min(dx,dx-i*7)-pad,dy-1-pad,Math.max(dx,dx-i*7)+pad,dy+1+pad,1,tint);
                    ui.roundRect(dx-1-pad,Math.min(dy,dy-j*7)-pad,dx+1+pad,Math.max(dy,dy-j*7)+pad,1,tint);
                }
            }
        }
        if(fade<=.01)return;
        double upper=top.w>0?-h*top.y/top.w:pin.y();
        double lift=Math.max(0,Math.min(58,pin.y()-upper))+19+2.5*pulse;
        double yy=y-lift,dir=1;
        if(yy<centerY-h+17){yy=y+lift;dir=-1;}
        // Keep the reticle and the target face clear when aiming just below the pin.
        if(Math.abs(x-centerX)<20 && Math.abs(yy-centerY)<22)yy=centerY+(yy>centerY?22:-22);
        if(!layout.free(x,yy,14,14)){dir=-dir;yy=y-dir*lift;}
        yy=Math.max(centerY-h+15,Math.min(centerY+lower,yy));
        double tail=yy+dir*(12+pulse);
        double end=tail+dir*6;
        ui.roundRect(x-1.35,Math.min(tail,end),x+1.35,Math.max(tail,end),1.3,UiMotion.alpha(UiTheme.NAV_INK,fade));
        ui.roundRect(x-.62,Math.min(tail,end),x+.62,Math.max(tail,end),.6,UiMotion.alpha(color,fade));
        ink.draw(view,x,yy,false,0,color,core,1+.08*pulse,fade);
        if(distance>6.25){
            double side=pin.x()>w-95?-1:1;
            if(Math.abs(x+side*32-centerX)<31&&Math.abs(yy-centerY)<17)side=-side;
            if(!layout.free(x+side*34,yy,24,9))side=-side;
            if(layout.free(x+side*34,yy,24,9))distance(ui,x+side*34,yy,GuideProjection.ease((distance-6.25)/1.25));
        }
    }
    private void distance(IndependentUi ui,double x,double y,double fade){
        String text=Math.max(1,Math.round(distance))+" 格";
        double width=Math.ceil(ui.measureSmall(text))+10,h=Math.ceil(ui.smallLineHeight())+5;
        ui.roundRect(x-width/2,y-h/2,x+width/2,y+h/2,h/2,UiMotion.alpha(UiTheme.OVERLAY_PANEL,fade));
        ui.smallText(text,x-width/2+5,y-ui.smallLineHeight()/2,width-8,UiMotion.alpha(UiTheme.TEXT,fade));
    }
}
