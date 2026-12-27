package dev.betterlitematica.fabric;

import dev.betterlitematica.team.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import java.util.*;

final class CrewTransport {
    private final CrewClient owner;
    CrewTransport(CrewClient owner){this.owner=owner;}
    void register(){
        CrewServer.register();
        ClientPlayNetworking.registerGlobalReceiver(CrewPackets.RESPONSE,(client,handler,buf,sender)->{
            if(buf.readableBytes()>4096)return;
            try{
                var value=CrewPackets.readResponse(buf);
                client.execute(()->{
                    if(handler!=client.getNetworkHandler())return;
                    owner.accept(value.session(),value.reply());
                });
            }catch(RuntimeException invalid){/* no acknowledgement; printer remains paused */}
        });
    }
    boolean available(){
        return MinecraftClient.getInstance().getNetworkHandler()!=null && ClientPlayNetworking.canSend(CrewPackets.REQUEST);
    }
    void release(UUID previous){ClientPlayNetworking.send(CrewPackets.REQUEST,CrewPackets.release(previous));}
    void send(CrewBoard.Request request){ClientPlayNetworking.send(CrewPackets.REQUEST,CrewPackets.request(request));}
}
