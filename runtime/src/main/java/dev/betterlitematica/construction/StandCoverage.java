package dev.betterlitematica.construction;

import dev.betterlitematica.core.*;
import java.util.*;

/**
 * Horizontal run sums around an anchor. Scoring a stance costs one subtraction
 * per reachable (Y,Z) row, independent of the size of the schematic.
 */
public final class StandCoverage {
    public record Offset(int x,int y,int z) {}
    private record Run(int y,int z,int lo,int hi){}
    private final List<Offset> candidates=new ArrayList<>();
    private final List<Run> runs=new ArrayList<>();
    private final int radius,side;
    private final short[] prefix;
    private final Vec3i anchor;
    private boolean sealed;

    public StandCoverage(Vec3i anchor,double reach,double eyeHeight,PrinterRange.Shape shape) {
        if(!Double.isFinite(reach)||reach<=0||reach>8||!Double.isFinite(eyeHeight)||eyeHeight<0||eyeHeight>3)
            throw new IllegalArgumentException("无效施工距离");
        this.anchor=anchor;
        int bound=(int)Math.ceil(reach)+1;
        radius=2*bound+2;
        side=radius*2+1;
        prefix=new short[side*side*side];
        var center=new Vec3i(1,(int)Math.round(eyeHeight),1);
        double squared=reach*reach;
        for(int y=center.y()-bound;y<=center.y()+bound;y++)for(int z=-bound;z<=bound;z++){
            int lo=Integer.MAX_VALUE,hi=Integer.MIN_VALUE;
            for(int x=-bound;x<=bound;x++){
                double dx=Math.max(0,Math.abs(x)-.5), dz=Math.max(0,Math.abs(z)-.5);
                double dy=Math.max(0,Math.abs(y+.5-eyeHeight)-.5);
                if(dx*dx+dy*dy+dz*dz>squared)continue;
                if(shape!=PrinterRange.Shape.SPHERE && !PrinterRange.contains(new Vec3i(x,y,z),center,reach,shape))continue;
                candidates.add(new Offset(-x,-y,-z));lo=Math.min(lo,x);hi=Math.max(hi,x);
            }
            if(lo<=hi)runs.add(new Run(y,z,lo,hi));
        }
    }
    public int radius(){return radius;}
    public int size(){return candidates.size();}
    public Vec3i feet(int index){
        Offset o=candidates.get(index);
        return new Vec3i(anchor.x()+o.x(),anchor.y()+o.y(),anchor.z()+o.z());
    }
    public void add(int x,int y,int z){
        if(sealed)throw new IllegalStateException();
        int dx=x-anchor.x()+radius,dy=y-anchor.y()+radius,dz=z-anchor.z()+radius;
        if(dx>=0&&dx<side&&dy>=0&&dy<side&&dz>=0&&dz<side)
            prefix[(dy*side+dz)*side+dx]=1;
    }
    public void seal(){
        if(sealed)return;
        for(int row=0;row<prefix.length;row+=side)
            for(int x=1;x<side;x++)prefix[row+x]+=prefix[row+x-1];
        sealed=true;
    }
    public int count(int index){
        if(!sealed)throw new IllegalStateException();
        Offset o=candidates.get(index);
        int result=0;
        for(Run run:runs){
            int row=((radius+o.y()+run.y())*side+radius+o.z()+run.z())*side+radius+o.x();
            result+=prefix[row+run.hi()]-prefix[row+run.lo()-1];
        }
        return result;
    }
}
