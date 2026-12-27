package dev.betterlitematica.fabric;

import dev.betterlitematica.team.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import java.util.*;

final class CrewTransport {
    private final CrewClient owner;
    CrewTransport(CrewClient owner){this.owner=owner;}
    void register(){
        CrewServer.register();
        ClientPlayNetworking.registerGlobalReceiver(CrewPackets.RESPONSE,(wire,context)->{
            var buf=wire.buffer();
            try{
                var value=CrewPackets.readResponse(buf);
                if(context.client().player==context.player())owner.accept(value.session(),value.reply());
            }catch(RuntimeException invalid){/* ignore malformed acknowledgements */}
            finally{buf.release();}
        });
    }
    boolean available(){
        return Minecraft.getInstance().getConnection()!=null && ClientPlayNetworking.canSend(CrewPackets.REQUEST);
    }
    void release(UUID previous){ClientPlayNetworking.send(CrewPackets.wrap(CrewPackets.REQUEST,CrewPackets.release(previous)));}
    void send(CrewBoard.Request request){ClientPlayNetworking.send(CrewPackets.wrap(CrewPackets.REQUEST,CrewPackets.request(request)));}
}
