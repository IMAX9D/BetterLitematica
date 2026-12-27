package dev.betterlitematica.fabric.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.betterlitematica.fabric.TerrainDataUpdates;
import dev.betterlitematica.fabric.TerrainBuffer;
import dev.betterlitematica.fabric.TerrainBuildStamp;
import dev.betterlitematica.fabric.TerrainSectionOwner;
import dev.betterlitematica.fabric.TerrainUploadOwner;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.chunk.ChunkBuilder;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="net.minecraft.client.render.chunk.ChunkBuilder$BuiltChunk$RebuildTask")
public abstract class TerrainDataPublishMixin {
    @Shadow @Final private ChunkBuilder.BuiltChunk field_20839;
    @Unique private TerrainBuildStamp betterlitematica$stamp;
    // The Forge-specific path includes a ChunkPos. Cover both it and the vanilla entry.
    @Inject(method="<init>*",at=@At("RETURN"),require=2)
    private void betterlitematica$capture(CallbackInfo ci){if(betterlitematica$stamp==null)betterlitematica$stamp=((TerrainSectionOwner)field_20839).betterlitematica$stamp(true);}
    @WrapOperation(method="method_22788",at=@At(value="INVOKE",target="Lnet/minecraft/client/render/chunk/ChunkBuilder;scheduleUpload(Lnet/minecraft/client/render/BufferBuilder$BuiltBuffer;Lnet/minecraft/client/gl/VertexBuffer;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Void> betterlitematica$queue(ChunkBuilder builder,BufferBuilder.BuiltBuffer data,VertexBuffer buffer,Operation<CompletableFuture<Void>> original){
        return buffer instanceof TerrainBuffer terrain
            ?((TerrainUploadOwner)builder).betterlitematica$uploads().offer(terrain,data,betterlitematica$stamp):original.call(builder,data,buffer);
    }
    @WrapOperation(method="method_23619",at=@At(value="INVOKE",target="Ljava/util/concurrent/atomic/AtomicReference;set(Ljava/lang/Object;)V"))
    private void betterlitematica$publishCategory(AtomicReference<?> reference,Object value,Operation<Void> original){
        if(betterlitematica$stamp.current()){
            TerrainDataUpdates.publish(field_20839,reference,value,original);
            ((TerrainSectionOwner)field_20839).betterlitematica$published(betterlitematica$stamp.generation());
        }
    }
}
