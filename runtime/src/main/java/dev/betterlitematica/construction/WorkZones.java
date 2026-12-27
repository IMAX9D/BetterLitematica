package dev.betterlitematica.construction;

import dev.betterlitematica.core.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Contiguous strips of world coordinates. The same plan works with different local placement IDs. */
public record WorkZones(PlacementBounds bounds, LayerRange.Axis axis, int count) {
    public static final int MAX = 16;

    public WorkZones {
        Objects.requireNonNull(axis);
        if (count < 1 || count > MAX || count > span(bounds, axis))
            throw new IllegalArgumentException("分区数超过投影宽度");
    }

    public static long span(PlacementBounds box, LayerRange.Axis axis) {
        return (long)coord(box.max(),axis) - coord(box.min(),axis) + 1;
    }
    public static int coord(Vec3i p, LayerRange.Axis axis) {
        return switch (axis) { case X -> p.x(); case Y -> p.y(); case Z -> p.z(); };
    }
    public static LayerRange.Axis longest(PlacementBounds box) {
        var best = LayerRange.Axis.X;
        for (var a : LayerRange.Axis.values()) if (span(box,a) > span(box,best)) best = a;
        return best;
    }

    public int zone(Vec3i p) {
        if (!PlacementLayout.inside(bounds,p)) return -1;
        return (int)(((long)coord(p,axis)-coord(bounds.min(),axis))*count/span(bounds,axis));
    }

    private long boundary(int i) {
        return coord(bounds.min(),axis) + (i*span(bounds,axis)+count-1)/count;
    }
    public LayerRange strip(int i) {
        Objects.checkIndex(i,count);
        return new LayerRange(axis,(int)boundary(i),(int)(boundary(i+1)-1));
    }
    public String label(int i) {
        var range = strip(i);
        return (i+1)+" 区 · "+axis+" "+range.min()+" ～ "+range.max();
    }

    // No filenames, chat commands, server addresses, or player identifiers in clipboard codes.
    public static String fingerprint(Placement p, BlueprintMetadata metadata, String dimension) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            String header = metadata.sourceSha256()+"|"+dimension+"|"+p.transform()+"|"+p.overlapRule();
            digest.update(header.getBytes(StandardCharsets.UTF_8));
            for (Region r : metadata.regions()) {
                digest.update((r.min()+"|"+r.size()+"|"+r.anchor()+"|"+p.transformFor(r)+"|"
                    +p.region(r).enabled()+"\n").getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest(),0,12);
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    public String code(String fingerprint) {
        return "BL1-"+fingerprint+"-"+axis+"-"+count;
    }
    public static WorkZones parse(String code, String fingerprint, PlacementBounds bounds) {
        if (code == null || code.length() > 80 || !code.strip().matches("BL1-[a-f0-9]{24}-[XYZ]-([1-9]|1[0-6])"))
            throw new IllegalArgumentException("剪贴板中没有有效的分工码");
        String[] parts = code.strip().split("-");
        if (!fingerprint.equals(parts[1])) throw new IllegalArgumentException("投影文件、维度或摆放不一致");
        return new WorkZones(bounds,LayerRange.Axis.valueOf(parts[2]),Integer.parseInt(parts[3]));
    }
}
