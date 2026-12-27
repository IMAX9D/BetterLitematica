package dev.betterlitematica.team;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.network.*;
import net.minecraftforge.network.event.EventNetworkChannel;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Channels are optional for both peers. All world-independent state lives on the server thread. */
public final class CrewServer {
    public static final EventNetworkChannel REQUEST=channel(CrewPackets.REQUEST);
    public static final EventNetworkChannel RESPONSE=channel(CrewPackets.RESPONSE);
    public static final EventNetworkChannel PLACEMENT=channel(PlacementCheck.CHANNEL);
    private static EventNetworkChannel channel(net.minecraft.util.Identifier name) {
        return NetworkRegistry.newEventChannel(name,()->"1", NetworkRegistry.acceptMissingOr("1"),NetworkRegistry.acceptMissingOr("1"));
    }
    public static void register(){
        PlacementCheck.register();
        var board=new CrewBoard();
        var pending=ConcurrentHashMap.<UUID>newKeySet();
        var next=new HashMap<UUID,Long>();
        REQUEST.addListener((NetworkEvent.ClientCustomPayloadEvent event)->{
            var ctx=event.getSource().get();
            ctx.setPacketHandled(true);
            if(ctx.getDirection()!=NetworkDirection.PLAY_TO_SERVER)return;
            var player=ctx.getSender();var buf=event.getPayload();
            if(player==null||buf==null||buf.readableBytes()<16||buf.readableBytes()>1024)return;
            var id=player.getUuid();
            UUID session;
            CrewBoard.Request request;
            try{
                session=buf.readUuid();
                request=buf.isReadable()?CrewPackets.readRequest(session,buf):null;
            }catch(RuntimeException invalid){return;}
            if(!pending.add(id))return;
            ctx.enqueueWork(()->{
                try{
                    if(player.getServer()==null||player.getServer().getPlayerManager().getPlayer(id)!=player)return;
                    if(request==null){board.release(id,session);next.remove(id);return;}
                    long now=System.nanoTime();
                    if(now-next.getOrDefault(id,now)<0)return;
                    next.put(id,now+75_000_000L);
                    var reply=board.join(id,player.getGameProfile().getName(),player.getWorld().getRegistryKey().getValue().toString(),request,now);
                    ctx.getPacketDispatcher().sendPacket(CrewPackets.RESPONSE,CrewPackets.response(session,reply));
                }finally{pending.remove(id);}
            });
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event)->{
            UUID id=event.getEntity().getUuid();
            board.disconnect(id);next.remove(id);pending.remove(id);
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event)->{board.clear();next.clear();pending.clear();});
    }
}
