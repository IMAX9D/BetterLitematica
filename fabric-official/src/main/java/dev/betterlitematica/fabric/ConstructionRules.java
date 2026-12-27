package dev.betterlitematica.fabric;
import net.minecraft.world.level.block.state.BlockState;

import dev.betterlitematica.construction.WorkOrder.Phase;
import dev.betterlitematica.core.PrinterQueue;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.*;
import java.util.*;

final class ConstructionRules {
    private ConstructionRules() {}

    static boolean secondary(BlockState state) {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)==DoubleBlockHalf.UPPER
            || state.hasProperty(BlockStateProperties.BED_PART) && state.getValue(BlockStateProperties.BED_PART)==BedPart.HEAD;
    }
    static BlockPos mate(BlockState state, BlockPos pos) {
        if(state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) return secondary(state)?pos.below():pos.above();
        if(state.hasProperty(BlockStateProperties.BED_PART) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            Direction d=state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            return pos.relative(secondary(state)?d.getOpposite():d);
        }
        return null;
    }
    static boolean crosses(dev.betterlitematica.construction.WorkZones zones,
                           dev.betterlitematica.core.Vec3i at, BlockState state) {
        if(zones.count()==1 || !(state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)||state.hasProperty(BlockStateProperties.BED_PART)))return false;
        var other=mate(state,new BlockPos(at.x(),at.y(),at.z()));
        if(other==null)return false;
        return zones.zone(at)!=zones.zone(new dev.betterlitematica.core.Vec3i(other.getX(),other.getY(),other.getZ()));
    }
    static Phase phase(BlockState wanted) {
        Block b=wanted.getBlock();
        if (secondary(wanted) || b instanceof ObserverBlock || b instanceof LiquidBlock
            || b==Blocks.REDSTONE_WIRE || b instanceof DiodeBlock) return Phase.FINISH;
        if (b instanceof FallingBlock || b instanceof BushBlock || b instanceof BaseRailBlock
            || b instanceof TorchBlock || b instanceof FaceAttachedHorizontalDirectionalBlock || b instanceof LadderBlock
            || b instanceof net.minecraft.world.level.block.SignBlock || b instanceof CarpetBlock || b instanceof MultifaceBlock
            || b instanceof BedBlock || b instanceof DoorBlock || b instanceof BasePressurePlateBlock) return Phase.ATTACHED;
        if (wanted.hasProperty(BlockStateProperties.FACING) || wanted.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
            || wanted.hasProperty(BlockStateProperties.AXIS) || wanted.hasProperty(BlockStateProperties.ROTATION_16)
            || b instanceof IronBarsBlock || b instanceof FenceBlock || b instanceof WallBlock) return Phase.ORIENTED;
        return Phase.FOUNDATION;
    }
    static Phase phase(PrinterQueue.Job job,PrinterSettings settings) {
        if (!settings.smartOrder || PrinterMaterialBatch.enabled(settings)) return Phase.FOUNDATION;
        return switch(job.kind()) {
            case PLACE -> phase(Block.stateById(job.expected()));
            case ADJUST -> Phase.FINISH;
            default -> Phase.FOUNDATION;
        };
    }
    static boolean supported(ClientLevel world, BlockPos pos, BlockState wanted, PrinterSettings s) {
        if (wanted.getBlock() instanceof FallingBlock && s.fallingCheck && FallingBlock.isFree(world.getBlockState(pos.below()))) return false;
        if (!wanted.canSurvive(world,pos)) return false;
        if (!s.airPlace) {
            for (Direction d:Direction.values()) {
                var other=pos.relative(d);
                if (WorldChunks.loaded(world,other) && !world.getBlockState(other).canBeReplaced()) return true;
            }
            return false;
        }
        return true;
    }

    static boolean filtered(BlockState wanted,PrinterSettings s) {
        return PrinterRules.filtered(wanted,s.skip) || s.skipWaterlogged && wanted.hasProperty(BlockStateProperties.WATERLOGGED)
            && wanted.getValue(BlockStateProperties.WATERLOGGED);
    }
    static boolean blocked(BlockState current,BlockState wanted,PrinterSettings s) {
        return !current.isAir() && !(s.replace && current.canBeReplaced() && PrinterRules.filtered(current,s.replaceable))
            && !PrinterRules.adjustable(current,wanted,s);
    }
    static boolean unsupported(BlockState wanted) {
        if (PrinterRules.forbiddenPrint(wanted)) return true;
        if (secondary(wanted) || wanted.isAir() || wanted.getBlock() instanceof LiquidBlock) return false;
        return BuildMaterials.forState(wanted).isEmpty();
    }

    /** Count the remaining units, not both halves of a bed/door or all layers of a partial stack. */
    static List<BuildMaterials.Requirement> needs(BlockState wanted,BlockState current,PrinterSettings s) {
        if (secondary(wanted) || wanted.isAir()) return List.of();
        if (PrinterIcePolicy.waterSource(wanted) && s.waterToIce)
            return current.is(Blocks.ICE)?List.of():List.of(new BuildMaterials.Requirement(Items.ICE,1));
        boolean adjust=PrinterRules.adjustable(current,wanted,s);
        var need=new ArrayList<BuildMaterials.Requirement>();
        var existing=adjust ? BuildMaterials.forState(current) : List.<BuildMaterials.Requirement>of();
        if (!(adjust && s.stripLogs && PrinterRules.isUnstripped(current,wanted))) {
            for (var requirement:BuildMaterials.forState(wanted)) {
                int n=requirement.count();
                for(var old:existing) if(old.item()==requirement.item()) n-=old.count();
                if (n>0 && requirement.item()!=Items.AIR) need.add(new BuildMaterials.Requirement(requirement.item(),n));
            }
        }
        if (wanted.hasProperty(BlockStateProperties.WATERLOGGED) && wanted.getValue(BlockStateProperties.WATERLOGGED)
            && !(current.hasProperty(BlockStateProperties.WATERLOGGED) && current.getValue(BlockStateProperties.WATERLOGGED)))
            need.add(new BuildMaterials.Requirement(Items.WATER_BUCKET,1));
        return need;
    }
}
