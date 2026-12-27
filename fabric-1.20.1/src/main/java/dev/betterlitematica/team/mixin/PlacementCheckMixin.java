package dev.betterlitematica.team.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.betterlitematica.team.PlacementCheck;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.network.ServerPlayerInteractionManager;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerPlayNetworkHandler.class)
abstract class PlacementCheckMixin {
    // Keep vanilla reach, permissions, acknowledgement and both block corrections intact.
    @WrapOperation(method="onPlayerInteractBlock",at=@At(value="INVOKE",
        target="Lnet/minecraft/server/network/ServerPlayerInteractionManager;interactBlock(Lnet/minecraft/server/network/ServerPlayerEntity;Lnet/minecraft/world/World;Lnet/minecraft/item/ItemStack;Lnet/minecraft/util/Hand;Lnet/minecraft/util/hit/BlockHitResult;)Lnet/minecraft/util/ActionResult;"))
    private ActionResult betterlitematica$checkPosition(ServerPlayerInteractionManager manager,
            ServerPlayerEntity player,World world,ItemStack stack,Hand hand,BlockHitResult hit,
            Operation<ActionResult> original,PlayerInteractBlockC2SPacket packet){
        if(!PlacementCheck.permits(player,hand,stack,hit,packet.getSequence()))return ActionResult.FAIL;
        return original.call(manager,player,world,stack,hand,hit);
    }
}
