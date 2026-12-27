package dev.betterlitematica.fabric;

import dev.betterlitematica.team.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.c2s.play.CustomPayloadC2SPacket;
import net.minecraft.util.Identifier;
import net.minecraftforge.network.*;

final class ForgeChannels {
    static boolean canSend(Identifier name){
        var handler=MinecraftClient.getInstance().getNetworkHandler();
        if(handler==null)return false;
        var connection=handler.getConnection();
        if(!connection.isOpen())return false;
        if(name.equals(CrewPackets.REQUEST) && (connection.isLocal()||CrewServer.REQUEST.isRemotePresent(connection)))return true;
        if(name.equals(PlacementCheck.CHANNEL) && (connection.isLocal()||CrewServer.PLACEMENT.isRemotePresent(connection)))return true;
        var remote=NetworkHooks.getConnectionData(connection);
        if(remote!=null&&remote.getChannels().containsKey(name))return true;
        var list=NetworkHooks.getChannelList(connection);
        return list!=null && list.getRemoteLocations().contains(name);
    }
    static void send(Identifier name,PacketByteBuf data){
        var handler=MinecraftClient.getInstance().getNetworkHandler();
        if(handler!=null)handler.sendPacket(new CustomPayloadC2SPacket(name,data));
    }
}
