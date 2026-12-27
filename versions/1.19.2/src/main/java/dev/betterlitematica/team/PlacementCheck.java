package dev.betterlitematica.team;

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.registry.Registry;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Veto only. Never use an untrusted client coordinate to look up, load or change a world cell. */
public final class PlacementCheck {
    public static final Identifier CHANNEL=new Identifier("betterlitematica","placement_check_v1");
    private static final Map<ServerPlayNetworkHandler,PlacementIntents> connections=
        Collections.synchronizedMap(new WeakHashMap<>());
    private PlacementCheck(){}

    static void register(){
        ServerPlayNetworking.registerGlobalReceiver(CHANNEL,(server,player,handler,buf,sender)->{
            if(buf.readableBytes()!=16)return;
            int sequence=buf.readInt();
            long target=buf.readLong();
            int item=buf.readInt();
            if(sequence<=0||item<=0)return;
            connections.computeIfAbsent(handler,h->new PlacementIntents()).offer(sequence,target,item,System.nanoTime());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->connections.remove(handler));
    }

    public static boolean permits(ServerPlayerEntity player,Hand hand,ItemStack stack,BlockHitResult hit,int sequence){
        var book=connections.get(player.networkHandler);
        if(book==null)return true;
        var expected=book.take(sequence,System.nanoTime());
        if(expected==null)return true;
        if(hand!=Hand.MAIN_HAND||stack.isEmpty()||stack.getItem().getClass()!=BlockItem.class)return false;
        var context=new ItemPlacementContext(player,hand,stack,hit);
        var at=context.getBlockPos();
        return PlacementIntents.matches(expected,at.asLong(),net.minecraft.util.registry.Registry.ITEM.getRawId(stack.getItem()))
            &&player.getWorld().getBlockState(at).isAir();
    }
}
