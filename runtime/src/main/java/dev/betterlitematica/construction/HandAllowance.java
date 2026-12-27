package dev.betterlitematica.construction;

import java.util.Arrays;

/**
 * A late inventory snapshot can put an already consumed item back on the HUD.
 * Keep a short conservative upper bound per stack, never change the actual inventory.
 */
public final class HandAllowance<T> {
    private final Object[] item=new Object[9];
    private final int[] remaining=new int[9],lastUse=new int[9];
    public int available(int slot,T material,int displayed,int tick) {
        if(slot<0||slot>=9||item[slot]!=material||tick-lastUse[slot]>20)return displayed;
        return Math.min(remaining[slot],displayed);
    }
    public void spent(int slot,T material,int before,int after,int tick) {
        if(before<=after||slot<0||slot>=9)return;
        int previous=available(slot,material,before,tick);
        item[slot]=material;
        remaining[slot]=Math.max(0,previous-(before-after));
        lastUse[slot]=tick;
    }
    /** A snapshot of a previously consumed stack may name the incoming item as well.
     * Keep the identity past the short count cap until a replacement or lifecycle reset. */
    public boolean reused(int slot,T incoming){
        return slot>=0&&slot<item.length&&incoming!=null&&item[slot]==incoming;
    }
    public void replaced(int slot){if(slot>=0&&slot<9)item[slot]=null;}
    public void clear(){Arrays.fill(item,null);}
}
