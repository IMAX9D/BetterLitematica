package dev.betterlitematica.fabric;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** Client-thread ledger. A locally predicted change never establishes a server-confirmed stack. */
public final class InventoryReceipts {
    private static final long[] slots = new long[41];
    private static final net.minecraft.world.item.Item[] reportedItems=new net.minecraft.world.item.Item[36];
    private static final int[] reportedAmounts=new int[36];
    private static Inventory owner;
    private static long revision,containerRevision,snapshotRevision;
    private InventoryReceipts() {}

    static long stamp(int slot){return slot>=0&&slot<slots.length?slots[slot]:-1;}
    static long containerStamp(){return containerRevision;}
    static long snapshotStamp(){return snapshotRevision;}
    static boolean completePlayerInventory(long seen){return (seen&((1L<<36)-1))==((1L<<36)-1);}

    static int confirmedCount(Inventory inventory,int index) {
        if(owner!=inventory||index<0||index>=36)return 0;
        var live=inventory.getItem(index);
        if(live.isEmpty()||live.getComponentsPatch().isEmpty()==false||reportedItems[index]!=live.getItem())return 0;
        return Math.min(reportedAmounts[index],live.getCount());
    }
    static boolean confirmedEmpty(Inventory inventory,int index){
        return owner==inventory&&index>=0&&index<9&&reportedItems[index]==net.minecraft.world.item.Items.AIR
            &&inventory.getItem(index).isEmpty();
    }

    private static void record(Inventory inventory,int index,ItemStack reported) {
        if(index<0||index>=slots.length)return;
        if(owner!=inventory){
            java.util.Arrays.fill(reportedItems,null);
            owner=inventory;
        }
        slots[index]=++revision;
        if(index<36){
            reportedItems[index]=reported.isEmpty()?net.minecraft.world.item.Items.AIR:reported.getComponentsPatch().isEmpty()==false?null:reported.getItem();
            reportedAmounts[index]=reported.getCount();
        }
    }

    private static int receipt(Inventory inventory,AbstractContainerMenu handler,int slot,ItemStack reported) {
        if(slot<0||slot>=handler.slots.size())return -1;
        var value=handler.getSlot(slot);
        if(value.container!=inventory)return -1;
        record(inventory,value.getContainerSlot(),reported);
        return value.getContainerSlot();
    }

    public static void inventory(ClientboundContainerSetContentPacket packet) {
        var player=Minecraft.getInstance().player;
        if(player==null)return;
        var handler=packet.containerId()==0?player.inventoryMenu:player.containerMenu;
        if(handler.containerId!=packet.containerId())return;
        long seen=0;
        for(int i=0;i<Math.min(handler.slots.size(),packet.items().size());i++){
            int index=receipt(player.getInventory(),handler,i,packet.items().get(i));
            if(index>=0&&index<36)seen|=1L<<index;
        }
        if(completePlayerInventory(seen)){
            snapshotRevision=++revision;
            if(packet.containerId()>0)containerRevision=snapshotRevision;
        }
    }
    public static void slot(ClientboundContainerSetSlotPacket packet) {
        var player=Minecraft.getInstance().player;
        if(player==null)return;
        if(packet.getContainerId()==-2) {
            record(player.getInventory(),packet.getSlot(),packet.getItem());
            return;
        }
        var handler=packet.getContainerId()==0?player.inventoryMenu:player.containerMenu;
        if(handler.containerId==packet.getContainerId())receipt(player.getInventory(),handler,packet.getSlot(),packet.getItem());}
    public static void playerInventory(net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket packet){if(Minecraft.getInstance().player!=null&&packet.slot()>=0&&packet.slot()<slots.length)record(Minecraft.getInstance().player.getInventory(),packet.slot(),packet.contents());
    }
    static void clear() {
        java.util.Arrays.fill(slots,0);
        java.util.Arrays.fill(reportedItems,null);
        java.util.Arrays.fill(reportedAmounts,0);
        owner=null;revision=containerRevision=snapshotRevision=0;
    }
}
