package dev.betterlitematica.fabric;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.screen.ScreenHandler;

/** Client-thread ledger. A locally predicted change never establishes a server-confirmed stack. */
public final class InventoryReceipts {
    private static final long[] slots = new long[41];
    private static final net.minecraft.item.Item[] reportedItems=new net.minecraft.item.Item[36];
    private static final int[] reportedAmounts=new int[36];
    private static PlayerInventory owner;
    private static long revision,containerRevision,snapshotRevision;
    private InventoryReceipts() {}

    static long stamp(int slot){return slot>=0&&slot<slots.length?slots[slot]:-1;}
    static long containerStamp(){return containerRevision;}
    static long snapshotStamp(){return snapshotRevision;}
    static boolean completePlayerInventory(long seen){return (seen&((1L<<36)-1))==((1L<<36)-1);}

    static int confirmedCount(PlayerInventory inventory,int index) {
        if(owner!=inventory||index<0||index>=36)return 0;
        var live=inventory.getStack(index);
        if(live.isEmpty()||live.getComponentChanges().isEmpty()==false||reportedItems[index]!=live.getItem())return 0;
        return Math.min(reportedAmounts[index],live.getCount());
    }
    static boolean confirmedEmpty(PlayerInventory inventory,int index){
        return owner==inventory&&index>=0&&index<9&&reportedItems[index]==net.minecraft.item.Items.AIR
            &&inventory.getStack(index).isEmpty();
    }

    private static void record(PlayerInventory inventory,int index,ItemStack reported) {
        if(index<0||index>=slots.length)return;
        if(owner!=inventory){
            java.util.Arrays.fill(reportedItems,null);
            owner=inventory;
        }
        slots[index]=++revision;
        if(index<36){
            reportedItems[index]=reported.isEmpty()?net.minecraft.item.Items.AIR:reported.getComponentChanges().isEmpty()==false?null:reported.getItem();
            reportedAmounts[index]=reported.getCount();
        }
    }

    private static int receipt(PlayerInventory inventory,ScreenHandler handler,int slot,ItemStack reported) {
        if(slot<0||slot>=handler.slots.size())return -1;
        var value=handler.getSlot(slot);
        if(value.inventory!=inventory)return -1;
        record(inventory,value.getIndex(),reported);
        return value.getIndex();
    }

    public static void inventory(InventoryS2CPacket packet) {
        var player=MinecraftClient.getInstance().player;
        if(player==null)return;
        var handler=packet.getSyncId()==0?player.playerScreenHandler:player.currentScreenHandler;
        if(handler.syncId!=packet.getSyncId())return;
        long seen=0;
        for(int i=0;i<Math.min(handler.slots.size(),packet.getContents().size());i++){
            int index=receipt(player.getInventory(),handler,i,packet.getContents().get(i));
            if(index>=0&&index<36)seen|=1L<<index;
        }
        if(completePlayerInventory(seen)){
            snapshotRevision=++revision;
            if(packet.getSyncId()>0)containerRevision=snapshotRevision;
        }
    }
    public static void slot(ScreenHandlerSlotUpdateS2CPacket packet) {
        var player=MinecraftClient.getInstance().player;
        if(player==null)return;
        if(packet.getSyncId()==-2) {
            record(player.getInventory(),packet.getSlot(),packet.getStack());
            return;
        }
        var handler=packet.getSyncId()==0?player.playerScreenHandler:player.currentScreenHandler;
        if(handler.syncId==packet.getSyncId())receipt(player.getInventory(),handler,packet.getSlot(),packet.getStack());
    }
    public static void player(int slot,ItemStack stack){
        var player=MinecraftClient.getInstance().player;
        if(player!=null)record(player.getInventory(),slot,stack);
    }
    static void clear() {
        java.util.Arrays.fill(slots,0);
        java.util.Arrays.fill(reportedItems,null);
        java.util.Arrays.fill(reportedAmounts,0);
        owner=null;revision=containerRevision=snapshotRevision=0;
    }
}
