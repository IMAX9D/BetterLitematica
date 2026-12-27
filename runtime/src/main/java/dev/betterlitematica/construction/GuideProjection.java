package dev.betterlitematica.construction;

/** Camera clip coordinates -> HUD units relative to the center of the viewport.
 * Keep the sign of x/y in the rear hemisphere: perspective division alone mirrors the arrow. */
public final class GuideProjection {
    public record Pin(boolean edge,double x,double y,double angle) {}
    private GuideProjection(){}

    public static Pin place(double clipX,double clipY,double w,double halfWidth,double halfHeight,
                            double left,double top,double right,double bottom,int rearSide) {
        if(!Double.isFinite(clipX)||!Double.isFinite(clipY)||!Double.isFinite(w)
            ||halfWidth<=0||halfHeight<=0||left>=0||top>=0||right<=0||bottom<=0)return null;
        double dx=clipX*halfWidth, dy=-clipY*halfHeight;
        if(w>1e-6){
            double x=dx/w,y=dy/w;
            if(x>=left && x<=right && y>=top && y<=bottom)return new Pin(false,x,y,0);
        }
        // The exact antipode has no unique turn. Hold the last side within a small cone.
        if(Math.hypot(dx,dy)<Math.max(1e-8,-w*halfHeight*.045)){
            dx=rearSide<0?-1:1;dy=0;
        }
        double ratio=Math.max(dx<0?dx/left:dx/right,dy<0?dy/top:dy/bottom);
        return new Pin(true,dx/ratio,dy/ratio,Math.atan2(dy,dx));
    }
    /** Blend the camera projection into a yaw/pitch turn for the rear hemisphere.
     * Tilting the view must not send a player looking straight up to turn around. */
    public static Pin camera(double clipX,double clipY,double w,double halfWidth,double halfHeight,
                             double left,double top,double right,double bottom,int rearSide,
                             double yawDelta,double pitchDelta,double horizontalFraction,double distance) {
        if(w>=0 || distance<1e-6)return place(clipX,clipY,w,halfWidth,halfHeight,left,top,right,bottom,rearSide);
        double yaw=Math.IEEEremainder(yawDelta,Math.PI*2);
        if(Math.abs(yaw)>Math.PI-.08)yaw=Math.copySign(Math.PI,rearSide<0?-1:1);
        double turn=yaw*horizontalFraction;
        double k=ease(-w/(distance*.52));
        double headingX=clipX*halfWidth,headingY=-clipY*halfHeight;
        double len=Math.max(1e-7,Math.hypot(headingX,headingY));
        double turnLen=Math.max(1e-7,Math.hypot(turn,pitchDelta));
        double x=headingX/len*(1-k)+turn/turnLen*k;
        double y=headingY/len*(1-k)+pitchDelta/turnLen*k;
        return place(x/halfWidth,-y/halfHeight,0,halfWidth,halfHeight,left,top,right,bottom,rearSide);
    }
    public static double ease(double value) {
        double t=Math.max(0,Math.min(1,value));return t*t*(3-2*t);
    }
}
