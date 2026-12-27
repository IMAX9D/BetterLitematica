package dev.betterlitematica.team;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Optional server relay. It never places blocks or accepts a player identity from the client. */
public final class CrewServer implements ModInitializer {
    @Override public void onInitialize() { register(); }
    public static void register(){
        CrewPackets.register();
        PlacementCheck.register();
        var board=new CrewBoard();
        var pending=ConcurrentHashMap.<UUID>newKeySet();
        var next=new HashMap<UUID,Long>();
        ServerPlayNetworking.registerGlobalReceiver(CrewPackets.REQUEST,(wire,context)->{
            var player=context.player();var server=player.getServer();if(server==null)return;
            if(wire.data().length<16)return;
            var buf=wire.buffer();

            var id=player.getUuid();
            UUID session;
            CrewBoard.Request request;
            try{
                session=buf.readUuid();
                request=buf.isReadable()?CrewPackets.readRequest(session,buf):null;
            }catch(RuntimeException invalid){return;}finally{buf.release();}
            if(!pending.add(id))return;
            server.execute(()->{
                try{
                    if(server.getPlayerManager().getPlayer(id)!=player)return;
                    if(request==null){board.release(id,session);next.remove(id);return;}
                    long now=System.nanoTime();
                    if(now-next.getOrDefault(id,now)<0)return;
                    next.put(id,now+75_000_000L);
                    if(!ServerPlayNetworking.canSend(player,CrewPackets.RESPONSE))return;
                    var reply=board.join(id,player.getGameProfile().getName(),player.getWorld().getRegistryKey().getValue().toString(),request,now);
                    ServerPlayNetworking.send(player,CrewPackets.wrap(CrewPackets.RESPONSE,CrewPackets.response(session,reply)));
                }finally{pending.remove(id);}
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{
            UUID id=handler.player.getUuid();board.disconnect(id);next.remove(id);pending.remove(id);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server->{board.clear();next.clear();pending.clear();});
    }
}
