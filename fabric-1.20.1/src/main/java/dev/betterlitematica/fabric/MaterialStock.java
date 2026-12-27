package dev.betterlitematica.fabric;

import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtElement;

final class MaterialStock {
    private final MinecraftClient client;
    private final Map<Item,Long> counts=new HashMap<>();
    private final Map<Item,Integer> usable=new HashMap<>();
    private long stockRevision;
    private boolean creative;
    long revision(){return stockRevision;}
    private void availabilityChanged(){
        // Only thresholds that affect a single placement can alter navigation.
        boolean now=client.player.isCreative();
        boolean changed=now!=creative || usable.size()!=counts.size();
        creative=now;
        if(!changed)for(var e:counts.entrySet()){
            if(usable.getOrDefault(e.getKey(),-1)!=Math.min(8L,e.getValue())){changed=true;break;}
        }
        if(changed){
            stockRevision++;
            usable.clear();
            counts.forEach((item,count)->usable.put(item,(int)Math.min(8L,count)));
        }
    }
    private Object world;private int nextTick;private long inventoryRevision;
    MaterialStock(MinecraftClient client){this.client=client;}
    long available(Item item){return client.player!=null&&client.player.isCreative()?Long.MAX_VALUE:counts.getOrDefault(item,0L);}
    void refresh(int tick,PrinterSupply.Source source){
        if(world!=client.world){world=client.world;nextTick=0;counts.clear();}
        long revision=0;for(int i=0;i<36;i++)revision=Math.max(revision,InventoryReceipts.stamp(i));
        if(tick<nextTick&&revision==inventoryRevision)return;inventoryRevision=revision;nextTick=tick+4;counts.clear();
        if(client.player==null)return;
        for(int i=0;i<36;i++){
            var stack=client.player.getInventory().getStack(i);if(stack.isEmpty())continue;
            counts.merge(stack.getItem(),(long)stack.getCount(),Long::sum);
            if(source==PrinterSupply.Source.NONE)continue;
            var tag=BlockItem.getBlockEntityNbt(stack);
            if(!(stack.getItem() instanceof BlockItem b)||!(b.getBlock() instanceof net.minecraft.block.ShulkerBoxBlock)||tag==null)continue;
            var entries=tag.getList("Items",NbtElement.COMPOUND_TYPE);
            for(int j=0;j<Math.min(27,entries.size());j++){var inner=ItemStack.fromNbt(entries.getCompound(j));if(!inner.isEmpty())counts.merge(inner.getItem(),(long)inner.getCount(),Long::sum);}
        }
        availabilityChanged();
    }
}
