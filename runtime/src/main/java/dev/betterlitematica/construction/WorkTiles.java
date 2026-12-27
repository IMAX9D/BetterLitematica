package dev.betterlitematica.construction;

import dev.betterlitematica.core.*;
import java.util.*;

/**
 * Lazy world-space subdivision. Overlapping/rotated regions are scanned once.
 * The frontier only grows with tree depth, even on sparse panoramas.
 */
public final class WorkTiles {
    private final PlacementLayout layout;
    private final Deque<PlacementBounds> pending = new ArrayDeque<>();

    public WorkTiles(PlacementLayout layout, LayerRange layer) {
        this.layout = layout;
        var box = layout.enabledBounds();
        if (box==null) return;
        int a=layer.axis().ordinal();
        int[] lo=coords(box.min()), hi=coords(box.max());
        lo[a]=Math.max(lo[a],layer.min());
        hi[a]=Math.min(hi[a],layer.max());
        if(lo[a]<=hi[a]) pending.push(box(lo,hi));
    }

    public boolean finished() { return pending.isEmpty(); }

    /** Advance a bounded number of nodes. A null result can also mean "resume next tick". */
    public PlacementBounds poll(Vec3i eye, int budget) {
        while (!pending.isEmpty() && budget-->0) {
            var current = pending.pop();
            if (!layout.intersects(current)) continue;
            var lo=coords(current.min());
            var hi=coords(current.max());
            int width=0, a=-1;
            for (int i=0;i<3;i++) {
                int span=(hi[i]>>4)-(lo[i]>>4);
                if (span>width) { width=span; a=i; }
            }
            if (a<0) return current;
            int cut=((lo[a]>>4)+(width+1)/2)<<4;
            int[] end=hi.clone(), start=lo.clone();
            end[a]=cut-1;
            start[a]=cut;
            var before=box(lo,end);
            var after=box(start,hi);
            boolean low=coords(eye)[a]<cut;
            pending.push(low?after:before);
            pending.push(low?before:after);
        }
        return null;
    }

    public static Vec3i key(Vec3i p) {return new Vec3i(p.x()>>4,p.y()>>4,p.z()>>4);}
    public static double distance2(Vec3i p, Vec3i q) {
        double x=(double)p.x()-q.x(),y=(double)p.y()-q.y(),z=(double)p.z()-q.z();
        return x*x+y*y+z*z;
    }
    private static int[] coords(Vec3i p) { return new int[]{p.x(),p.y(),p.z()}; }
    private static PlacementBounds box(int[] a,int[] b) {return new PlacementBounds(new Vec3i(a[0],a[1],a[2]),new Vec3i(b[0],b[1],b[2]));}
}
