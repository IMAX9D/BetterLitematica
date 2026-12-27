package dev.betterlitematica.team.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.betterlitematica.team.PlacementCheck;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class PlacementCheckMixin {
    // Keep vanilla reach, permissions, acknowledgement and both block corrections intact.
    @WrapOperation(method="handleUseItemOn",at=@At(value="INVOKE",
        target="Lnet/minecraft/server/level/ServerPlayerGameMode;useItemOn(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult betterlitematica$checkPosition(ServerPlayerGameMode manager,
            ServerPlayer player,Level world,ItemStack stack,InteractionHand hand,BlockHitResult hit,
            Operation<InteractionResult> original,ServerboundUseItemOnPacket packet){
        if(!PlacementCheck.permits(player,hand,stack,hit,packet.getSequence()))return InteractionResult.FAIL;
        return original.call(manager,player,world,stack,hand,hit);
    }
}
