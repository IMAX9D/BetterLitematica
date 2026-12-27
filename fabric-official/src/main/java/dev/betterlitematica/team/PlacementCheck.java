package dev.betterlitematica.team;

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Veto only. Never use an untrusted client coordinate to look up, load or change a world cell. */
public final class PlacementCheck {
    public static final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<CrewPackets.Wire> CHANNEL=
        new net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("betterlitematica","placement_check_v1"));
    private static final Map<ServerGamePacketListenerImpl,PlacementIntents> connections=
        Collections.synchronizedMap(new WeakHashMap<>());
    private PlacementCheck(){}

    static void register(){
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(CHANNEL,CrewPackets.codec(CHANNEL,16));
        ServerPlayNetworking.registerGlobalReceiver(CHANNEL,(wire,context)->{
            var handler=context.player().connection;
            var buf=java.nio.ByteBuffer.wrap(wire.data());
            if(buf.remaining()!=16)return;
            int sequence=buf.getInt();
            long target=buf.getLong();
            int item=buf.getInt();
            if(sequence<=0||item<=0)return;
            connections.computeIfAbsent(handler,h->new PlacementIntents()).offer(sequence,target,item,System.nanoTime());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->connections.remove(handler));
    }

    public static boolean permits(ServerPlayer player,InteractionHand hand,ItemStack stack,BlockHitResult hit,int sequence){
        var book=connections.get(player.connection);
        if(book==null)return true;
        var expected=book.take(sequence,System.nanoTime());
        if(expected==null)return true;
        if(hand!=InteractionHand.MAIN_HAND||stack.isEmpty()||stack.getItem().getClass()!=BlockItem.class)return false;
        var context=new BlockPlaceContext(player,hand,stack,hit);
        var at=context.getClickedPos();
        return PlacementIntents.matches(expected,at.asLong(),BuiltInRegistries.ITEM.getId(stack.getItem()))
            &&player.level().getBlockState(at).isAir();
    }
}
