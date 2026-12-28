package dev.betterlitematica.fabric;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.block.FluidRenderer;

final class ClientApi {
    private ClientApi() {}

    static CommandNode<?> commandRoot(ClientPacketListener connection) {
        return connection.commandSuggestions().parse("", connection.getSuggestionsProvider())
                .parseResults().getContext().getRootNode();
    }

    static FluidRenderer.Output fluids(VertexConsumer out) {
        return (layer,x,y,z,quad,color,brightness,light) -> {
            for(int i=0;i<4;i++){
                var point=quad.position(i);
                long uv=quad.packedUV(i);
                out.addVertex(x+point.x(),y+point.y(),z+point.z())
                        .setUv(UVPair.unpackU(uv),UVPair.unpackV(uv))
                        .setColor(((color>>>16)&255)*brightness/255, ((color>>>8)&255)*brightness/255,
                                (color&255)*brightness/255, color>>>24);
            }
        };
    }
}
