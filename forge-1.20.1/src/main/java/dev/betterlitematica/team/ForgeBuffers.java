package dev.betterlitematica.team;
import net.minecraft.network.PacketByteBuf;
import io.netty.buffer.Unpooled;

public final class ForgeBuffers {
    private ForgeBuffers(){}
    public static PacketByteBuf create(){return new PacketByteBuf(Unpooled.buffer());}
}
