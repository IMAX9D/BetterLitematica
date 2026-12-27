package dev.betterlitematica.fabric;

import dev.betterlitematica.core.UiViewport;

final class NavigationInk {
    private static final double[] DIAMOND={0,-1, 1,0, 0,1, -1,0};
    private static final double[] CHEVRON={0,-.36, 1,-.94, 1,-.36, 0,.40, -1,-.36, -1,-.94};
    private static final double[] ARROW={1,0, -.76,.79, -.38,0, -.76,-.79};
    private final double[] xx=new double[6],yy=new double[6],cuts=new double[6];
    private double pixel;

    private double x,y,c,s,scale,opacity;

    void draw(UiViewport view,double cx,double cy,boolean edge,double rotation,
              int color,int core,double size,double alpha){
        render(view,cx,cy,edge,rotation,color,core,size,alpha,false);
    }
    void landing(UiViewport view,double x,double y){
        render(view,x,y,false,0,UiTheme.NAV_READY,UiTheme.NAV_READY,1,.96,true);
    }
    private void render(UiViewport view,double cx,double cy,boolean edge,double rotation,
                       int color,int core,double size,double alpha,boolean landing){
        if(alpha<.01)return;
        opacity=alpha;
        pixel=1/view.scale();scale=size;
        x=cx;y=cy;c=Math.cos(rotation);s=Math.sin(rotation);
        if(landing){
            shape(CHEVRON,0,-6,8.4,UiTheme.NAV_INK);
            shape(CHEVRON,0,-6,6.65,core);
            shape(CHEVRON,0,.5,8.4,UiTheme.NAV_INK);
            shape(CHEVRON,0,.5,6.65,core);
        }else if(edge){
            shape(ARROW,0,0,14,UiTheme.NAV_INK);
            shape(ARROW,0,0,11.1,color);
            shape(DIAMOND,0,0,3.2,UiTheme.NAV_INK);
            shape(DIAMOND,0,0,1.75,core);
        }else{
            shape(DIAMOND,0,0,11.5,UiTheme.NAV_INK);
            shape(DIAMOND,0,0,9.5,color);
            shape(DIAMOND,0,0,7.0,UiTheme.NAV_INK);
            shape(DIAMOND,0,0,4.4,core);
        }
    }
    private void shape(double[] p,double dx,double dy,double radius,int tint){
        double cx=x+(dx*c-dy*s)*scale,cy=y+(dx*s+dy*c)*scale;
        double r=radius*scale;int n=p.length/2;
        for(int i=0;i<n;i++){
            double u=p[i*2],v=p[i*2+1];
            xx[i]=cx+(u*c-v*s)*r;yy[i]=cy+(u*s+v*c)*r;
        }
        double low=yy[0],high=low;
        for(int i=1;i<n;i++){low=Math.min(low,yy[i]);high=Math.max(high,yy[i]);}
        // Scan in physical pixels. IndependentUi applies the current HUD transform
        // and submits spans through the game's own rendering backend.
        var ui=IndependentUi.INSTANCE;
        int color=UiMotion.alpha(tint,opacity);
        for(double row=Math.floor(low/pixel)*pixel;row<high;row+=pixel){
            double mid=row+pixel*.5;
            int count=0;
            for(int i=0,j=n-1;i<n;j=i++){
                if((yy[i]>mid)==(yy[j]>mid))continue;
                cuts[count++]=xx[i]+(mid-yy[i])*(xx[j]-xx[i])/(yy[j]-yy[i]);
            }
            java.util.Arrays.sort(cuts,0,count);
            for(int i=1;i<count;i+=2)ui.rect(cuts[i-1],row,cuts[i],row+pixel,color);
        }
    }
}
