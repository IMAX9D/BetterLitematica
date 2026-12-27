package dev.betterlitematica.fabric;

import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

record WorldRenderContext(MatrixStack matrixStack, Matrix4f projectionMatrix, Camera camera, Frustum frustum,
                          float tickDelta,ClientWorld world) {
    WorldRenderContext(RenderLevelStageEvent event,ClientWorld world){
        this(event.getPoseStack(),event.getProjectionMatrix(),event.getCamera(),event.getFrustum(),event.getPartialTick(),world);
    }
    WorldRenderContext snapshot(){
        var copy=new MatrixStack();
        copy.peek().getPositionMatrix().set(matrixStack.peek().getPositionMatrix());
        copy.peek().getNormalMatrix().set(matrixStack.peek().getNormalMatrix());
        return new WorldRenderContext(copy,new Matrix4f(projectionMatrix),camera,frustum,tickDelta,world);
    }
}
