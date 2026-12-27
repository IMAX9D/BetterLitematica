package dev.betterlitematica.team;

import java.util.*;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.Identifier;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.network.codec.PacketCodec;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import io.netty.buffer.Unpooled;
import static dev.betterlitematica.team.CrewBoard.*;

public final class CrewPackets {
    public static final CustomPayload.Id<Wire> REQUEST=new CustomPayload.Id<>(new Identifier("betterlitematica","crew_v2"));
    public static final CustomPayload.Id<Wire> RESPONSE=new CustomPayload.Id<>(new Identifier("betterlitematica","crew_status_v2"));
    public record Update(UUID session,Reply reply){}
    private CrewPackets(){}
    public record Wire(CustomPayload.Id<Wire> id,byte[] data) implements CustomPayload {
        @Override public CustomPayload.Id<Wire> getId(){return id;}
        public PacketByteBuf buffer(){return new PacketByteBuf(Unpooled.wrappedBuffer(data));}
    }
    public static Wire wrap(CustomPayload.Id<Wire> id,PacketByteBuf b){
        try{return new Wire(id,io.netty.buffer.ByteBufUtil.getBytes(b));}
        finally{b.release();}
    }
    static PacketCodec<PacketByteBuf,Wire> codec(CustomPayload.Id<Wire> id,int limit){
        return new PacketCodec<>(){
            public Wire decode(PacketByteBuf b){
                if(b.readableBytes()>limit)throw new IllegalArgumentException("合作数据过长");
                byte[] bytes=new byte[b.readableBytes()];b.readBytes(bytes);return new Wire(id,bytes);
            }
            public void encode(PacketByteBuf b,Wire value){b.writeBytes(value.data());}
        };
    }
    static void register(){
        PayloadTypeRegistry.playC2S().register(REQUEST,codec(REQUEST,1024));
        PayloadTypeRegistry.playS2C().register(RESPONSE,codec(RESPONSE,4096));
    }
    private static Progress readProgress(PacketByteBuf b) {
        return new Progress(b.readVarLong(),b.readVarLong(),b.readVarLong(),b.readBoolean());
    }
    private static void progress(PacketByteBuf b,Progress p) {
        b.writeVarLong(p.matched());b.writeVarLong(p.total());b.writeVarLong(p.unknown());b.writeBoolean(p.scanned());
    }
    public static PacketByteBuf release(UUID session){
        var b=new PacketByteBuf(Unpooled.buffer());b.writeUuid(session);return b;
    }
    public static PacketByteBuf request(Request r) {
        var b=release(r.session());
        b.writeString(r.project(),24);b.writeByte(r.axis());b.writeByte(r.count());b.writeByte(r.zone());progress(b,r.progress());b.writeByte(r.ready());writeBatch(b,r.stamp(),r.bids());
        return b;
    }
    public static Request readRequest(UUID session,PacketByteBuf b) {
        var r=new Request(session,b.readString(24),b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedByte(),readProgress(b),b.readUnsignedByte(),b.readLong(),readBatch(b));
        if(b.isReadable())throw new IllegalArgumentException();
        return r;
    }
    public static PacketByteBuf response(UUID session,Reply reply) {
        var b=release(session);
        b.writeByte(reply.status().ordinal());b.writeByte(reply.members().size());
        for(Member m:reply.members()){
            b.writeString(m.player(),32);b.writeByte(m.zone());progress(b,m.progress());
        }
        writeBatch(b,reply.stamp(),reply.grants());
        return b;
    }
    private static void writeBatch(PacketByteBuf b,long stamp,List<Long> positions){
        b.writeLong(stamp);b.writeByte(positions.size());
        for(long pos:positions)b.writeLong(pos);
    }
    private static List<Long> readBatch(PacketByteBuf b){
        int count=b.readUnsignedByte();
        if(count>BATCH || b.readableBytes()!=8*count)throw new IllegalArgumentException();
        var values=new ArrayList<Long>(count);
        for(int i=0;i<count;i++)values.add(b.readLong());
        return List.copyOf(values);
    }
    public static Update readResponse(PacketByteBuf b) {
        UUID session=b.readUuid();
        var status=Status.values()[b.readUnsignedByte()];
        int count=b.readUnsignedByte();
        if(count>MAX)throw new IllegalArgumentException();
        var members=new ArrayList<Member>();
        for(int i=0;i<count;i++){
            String name=b.readString(32);
            int zone=b.readUnsignedByte();
            if(zone>=MAX)throw new IllegalArgumentException();
            members.add(new Member(name,zone,readProgress(b)));
        }
        return new Update(session,new Reply(status,List.copyOf(members),b.readLong(),readBatch(b)));
    }
}
