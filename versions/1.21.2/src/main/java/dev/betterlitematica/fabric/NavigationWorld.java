package dev.betterlitematica.fabric;

import dev.betterlitematica.core.Vec3i;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.util.math.Box;
import org.joml.Matrix4f;

final class NavigationWorld {
    private static final int SEGMENTS=64;
    private static final double[] X=new double[SEGMENTS+1],Z=new double[SEGMENTS+1];
    static {
        for(int i=0;i<=SEGMENTS;i++){
            double angle=2*Math.PI*i/SEGMENTS;
            X[i]=Math.cos(angle);Z[i]=Math.sin(angle);
        }
    }
    private NavigationWorld(){}

    static void draw(MinecraftClient client,WorldRenderContext context,Vec3i pos,StandAdvisor.Tip stand,
                     int color,double near,double pulse,double alpha) {
        var matrices=context.matrixStack();var camera=context.camera().getPos();
        var buffers=client.getBufferBuilders().getEntityVertexConsumers();
        var lines=OverlayLayers.lines(true);
        var faces=OverlayLayers.faces(true);
        double x=pos.x()-camera.x,y=pos.y()-camera.y,z=pos.z()-camera.z;
        var box=new Box(x-.012,y-.012,z-.012,x+1.012,y+1.012,z+1.012);
        boolean outside=!box.contains(0,0,0);
        if(outside){
            var vertices=buffers.getBuffer(lines);
            net.minecraft.client.render.VertexRendering.drawBox(matrices,vertices,box,red(color),green(color),blue(color),
                (float)(alpha*(.67+.25*near+.08*pulse)));
            buffers.draw(lines);
        }
        var matrix=matrices.peek().getPositionMatrix();
        if(near>.01&&outside){
            var vertices=buffers.getBuffer(faces);
            double a=near*alpha*(.075+.038*pulse);
            double line=Math.max(.007,Math.min(.033,Math.sqrt(x*x+y*y+z*z)*.006));
            for(int axis=0;axis<3;axis++){
                double plane=axis==0?x:axis==1?y:z;
                if(plane<=0 && plane>=-1)continue;
                double face=plane>0?-.01:1.01;
                patch(vertices,matrix,x,y,z,axis,face,0,0,1,1,color,a);
                for(int u=0;u<=1;u++)for(int v=0;v<=1;v++){
                    double du=u==0?1:-1,dv=v==0?1:-1;
                    for(int pass=0;pass<2;pass++){
                        double length=.18+(pass==0?line*.6:0);
                        double width=line*(pass==0?1.82:1);
                        int tint=pass==0?UiTheme.NAV_INK:color;
                        double opacity=near*alpha*(pass==0?.85:1);
                        patch(vertices,matrix,x,y,z,axis,face,u,v,du*length,dv*width,tint,opacity);
                        patch(vertices,matrix,x,y,z,axis,face,u,v+dv*width,du*width,dv*(length-width),tint,opacity);
                    }
                }
            }
            buffers.draw(faces);
        }
        if(stand!=null){
            var p=stand.feet();
            double dx=p.x()+.5-camera.x,dy=p.y()+.042-camera.y,dz=p.z()+.5-camera.z;
            double distance=client.player.squaredDistanceTo(p.x()+.5,p.y(),p.z()+.5);
            if(distance>72*72)return;
            double intensity=distance<.25?.4:1;
            var vertices=buffers.getBuffer(faces);
            double radius=.50+pulse*.018;
            band(vertices,matrix,dx,dy,dz,0,radius-.085,UiTheme.NAV_READY,.13*intensity,false);
            band(vertices,matrix,dx,dy,dz,radius-.095,radius+.026,UiTheme.NAV_INK,.83*intensity,true);
            band(vertices,matrix,dx,dy,dz,radius-.075,radius,UiTheme.NAV_READY,.98*intensity,true);
            // Short inward ticks keep the landing point legible when projected onto busy terrain.
            for(int i=0;i<SEGMENTS;i+=SEGMENTS/4){
                int previous=(i+SEGMENTS-2)%SEGMENTS,next=i+2;
                vertex(vertices,matrix,dx+.40*X[previous],dy,dz+.40*Z[previous],UiTheme.NAV_READY,intensity);
                vertex(vertices,matrix,dx+.40*X[next],dy,dz+.40*Z[next],UiTheme.NAV_READY,intensity);
                vertex(vertices,matrix,dx+.254*X[i],dy,dz+.254*Z[i],UiTheme.NAV_READY,intensity);
                vertex(vertices,matrix,dx+.254*X[i],dy,dz+.254*Z[i],UiTheme.NAV_READY,intensity);
            }
            buffers.draw(faces);
        }
    }
    private static void patch(VertexConsumer vertices,Matrix4f matrix,double x,double y,double z,
                              int axis,double face,double left,double bottom,double width,double height,int color,double opacity){
        for(int n=0;n<4;n++){
            double u=left+(n==1||n==2?width:0),v=bottom+(n>=2?height:0);
            vertex(vertices,matrix,x+(axis==0?face:u),y+(axis==1?face:axis==0?u:v),
                z+(axis==2?face:v),color,opacity);
        }
    }
    private static void band(VertexConsumer v,Matrix4f m,double x,double y,double z,double inner,double outer,
                             int color,double alpha,boolean broken) {
        for(int i=0;i<SEGMENTS;i++){
            if(broken&&(i%16==0||i%16==15))continue;
            vertex(v,m,x+inner*X[i],y,z+inner*Z[i],color,alpha);
            vertex(v,m,x+outer*X[i],y,z+outer*Z[i],color,alpha);
            vertex(v,m,x+outer*X[i+1],y,z+outer*Z[i+1],color,alpha);
            vertex(v,m,x+inner*X[i+1],y,z+inner*Z[i+1],color,alpha);
        }
    }
    private static float red(int c){return ((c>>>16)&255)/255f;}
    private static float green(int c){return ((c>>>8)&255)/255f;}
    private static float blue(int c){return (c&255)/255f;}
    private static void vertex(VertexConsumer out,Matrix4f m,double x,double y,double z,int color,double a){
        out.vertex(m,(float)x,(float)y,(float)z).color(red(color),green(color),blue(color),(float)a);
    }
}
