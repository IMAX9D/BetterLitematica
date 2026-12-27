package dev.betterlitematica.team;

import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import io.netty.buffer.Unpooled;
import static dev.betterlitematica.team.CrewBoard.*;

public final class CrewPackets {
    public static final CustomPacketPayload.Type<Wire> REQUEST=new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("betterlitematica","crew_v2"));
    public static final CustomPacketPayload.Type<Wire> RESPONSE=new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("betterlitematica","crew_status_v2"));
    public record Update(UUID session,Reply reply){}
    private CrewPackets(){}
    public record Wire(CustomPacketPayload.Type<Wire> id,byte[] data) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<Wire> type(){return id;}
        public FriendlyByteBuf buffer(){return new FriendlyByteBuf(Unpooled.wrappedBuffer(data));}
    }
    public static Wire wrap(CustomPacketPayload.Type<Wire> id,FriendlyByteBuf b){
        try{return new Wire(id,io.netty.buffer.ByteBufUtil.getBytes(b));}
        finally{b.release();}
    }
    static StreamCodec<FriendlyByteBuf,Wire> codec(CustomPacketPayload.Type<Wire> id,int limit){
        return new StreamCodec<>(){
            public Wire decode(FriendlyByteBuf b){
                if(b.readableBytes()>limit)throw new IllegalArgumentException("合作数据过长");
                byte[] bytes=new byte[b.readableBytes()];b.readBytes(bytes);return new Wire(id,bytes);
            }
            public void encode(FriendlyByteBuf b,Wire value){b.writeBytes(value.data());}
        };
    }
    static void register(){
        PayloadTypeRegistry.serverboundPlay().register(REQUEST,codec(REQUEST,1024));
        PayloadTypeRegistry.clientboundPlay().register(RESPONSE,codec(RESPONSE,4096));
    }
    private static Progress readProgress(FriendlyByteBuf b) {
        return new Progress(b.readVarLong(),b.readVarLong(),b.readVarLong(),b.readBoolean());
    }
    private static void progress(FriendlyByteBuf b,Progress p) {
        b.writeVarLong(p.matched());b.writeVarLong(p.total());b.writeVarLong(p.unknown());b.writeBoolean(p.scanned());
    }
    public static FriendlyByteBuf release(UUID session){
        var b=new FriendlyByteBuf(Unpooled.buffer());b.writeUUID(session);return b;
    }
    public static FriendlyByteBuf request(Request r) {
        var b=release(r.session());
        b.writeUtf(r.project(),24);b.writeByte(r.axis());b.writeByte(r.count());b.writeByte(r.zone());progress(b,r.progress());b.writeByte(r.ready());writeBatch(b,r.stamp(),r.bids());
        return b;
    }
    public static Request readRequest(UUID session,FriendlyByteBuf b) {
        var r=new Request(session,b.readUtf(24),b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedByte(),readProgress(b),b.readUnsignedByte(),b.readLong(),readBatch(b));
        if(b.isReadable())throw new IllegalArgumentException();
        return r;
    }
    public static FriendlyByteBuf response(UUID session,Reply reply) {
        var b=release(session);
        b.writeByte(reply.status().ordinal());b.writeByte(reply.members().size());
        for(Member m:reply.members()){
            b.writeUtf(m.player(),32);b.writeByte(m.zone());progress(b,m.progress());
        }
        writeBatch(b,reply.stamp(),reply.grants());
        return b;
    }
    private static void writeBatch(FriendlyByteBuf b,long stamp,List<Long> positions){
        b.writeLong(stamp);b.writeByte(positions.size());
        for(long pos:positions)b.writeLong(pos);
    }
    private static List<Long> readBatch(FriendlyByteBuf b){
        int count=b.readUnsignedByte();
        if(count>BATCH || b.readableBytes()!=8*count)throw new IllegalArgumentException();
        var values=new ArrayList<Long>(count);
        for(int i=0;i<count;i++)values.add(b.readLong());
        return List.copyOf(values);
    }
    public static Update readResponse(FriendlyByteBuf b) {
        UUID session=b.readUUID();
        var status=Status.values()[b.readUnsignedByte()];
        int count=b.readUnsignedByte();
        if(count>MAX)throw new IllegalArgumentException();
        var members=new ArrayList<Member>();
        for(int i=0;i<count;i++){
            String name=b.readUtf(32);
            int zone=b.readUnsignedByte();
            if(zone>=MAX)throw new IllegalArgumentException();
            members.add(new Member(name,zone,readProgress(b)));
        }
        return new Update(session,new Reply(status,List.copyOf(members),b.readLong(),readBatch(b)));
    }
}
