package dev.betterlitematica.fabric;

import dev.betterlitematica.team.*;

import net.minecraft.client.MinecraftClient;
import java.util.*;

final class CrewTransport {
    private final CrewClient owner;
    CrewTransport(CrewClient owner){this.owner=owner;}
    void register(){
        CrewServer.RESPONSE.addListener((net.minecraftforge.network.NetworkEvent.ServerCustomPayloadEvent event)->{
            var ctx=event.getSource().get();
            ctx.setPacketHandled(true);
            var buf=event.getPayload();
            if(ctx.getDirection()!=net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT || buf==null || buf.readableBytes()>4096)return;
            var client=MinecraftClient.getInstance();
            try{
                var value=CrewPackets.readResponse(buf);
                ctx.enqueueWork(()->{
                    if(client.getNetworkHandler()==null || ctx.getNetworkManager()!=client.getNetworkHandler().getConnection())return;
                    owner.accept(value.session(),value.reply());
                });
            }catch(RuntimeException invalid){/* no acknowledgement; printer remains paused */}
        });
    }
    boolean available(){
        return MinecraftClient.getInstance().getNetworkHandler()!=null && ForgeChannels.canSend(CrewPackets.REQUEST);
    }
    void release(UUID previous){ForgeChannels.send(CrewPackets.REQUEST,CrewPackets.release(previous));}
    void send(CrewBoard.Request request){ForgeChannels.send(CrewPackets.REQUEST,CrewPackets.request(request));}
}
