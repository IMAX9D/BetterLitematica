package dev.betterlitematica.fabric.mixin;

import dev.betterlitematica.fabric.BetterLitematicaClient;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
abstract class ForgeClientCloseMixin {
    @Inject(method="close", at=@At("HEAD"))
    private void betterlitematica$closeBeforeTextureManager(CallbackInfo ci) {
        BetterLitematicaClient.closeClient();
    }
}
