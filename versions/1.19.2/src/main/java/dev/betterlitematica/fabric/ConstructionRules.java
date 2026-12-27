package dev.betterlitematica.fabric;

import dev.betterlitematica.construction.WorkOrder.Phase;
import dev.betterlitematica.core.PrinterQueue;
import net.minecraft.block.*;
import net.minecraft.block.enums.*;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.*;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.*;
import java.util.*;

final class ConstructionRules {
    private ConstructionRules() {}

    static boolean secondary(BlockState state) {
        return state.contains(Properties.DOUBLE_BLOCK_HALF) && state.get(Properties.DOUBLE_BLOCK_HALF)==DoubleBlockHalf.UPPER
            || state.contains(Properties.BED_PART) && state.get(Properties.BED_PART)==BedPart.HEAD;
    }
    static BlockPos mate(BlockState state, BlockPos pos) {
        if(state.contains(Properties.DOUBLE_BLOCK_HALF)) return secondary(state)?pos.down():pos.up();
        if(state.contains(Properties.BED_PART) && state.contains(Properties.HORIZONTAL_FACING)) {
            Direction d=state.get(Properties.HORIZONTAL_FACING);
            return pos.offset(secondary(state)?d.getOpposite():d);
        }
        return null;
    }
    static boolean crosses(dev.betterlitematica.construction.WorkZones zones,
                           dev.betterlitematica.core.Vec3i at, BlockState state) {
        if(zones.count()==1 || !(state.contains(Properties.DOUBLE_BLOCK_HALF)||state.contains(Properties.BED_PART)))return false;
        var other=mate(state,new BlockPos(at.x(),at.y(),at.z()));
        if(other==null)return false;
        return zones.zone(at)!=zones.zone(new dev.betterlitematica.core.Vec3i(other.getX(),other.getY(),other.getZ()));
    }
    static Phase phase(BlockState wanted) {
        Block b=wanted.getBlock();
        if (secondary(wanted) || b instanceof ObserverBlock || b instanceof FluidBlock
            || b instanceof RedstoneWireBlock || b instanceof AbstractRedstoneGateBlock) return Phase.FINISH;
        if (b instanceof FallingBlock || b instanceof PlantBlock || b instanceof AbstractRailBlock
            || b instanceof TorchBlock || b instanceof WallMountedBlock || b instanceof LadderBlock
            || b instanceof AbstractSignBlock || b instanceof CarpetBlock || b instanceof MultifaceGrowthBlock
            || b instanceof BedBlock || b instanceof DoorBlock || b instanceof AbstractPressurePlateBlock) return Phase.ATTACHED;
        if (wanted.contains(Properties.FACING) || wanted.contains(Properties.HORIZONTAL_FACING)
            || wanted.contains(Properties.AXIS) || wanted.contains(Properties.ROTATION)
            || b instanceof PaneBlock || b instanceof FenceBlock || b instanceof WallBlock) return Phase.ORIENTED;
        return Phase.FOUNDATION;
    }
    static Phase phase(PrinterQueue.Job job,PrinterSettings settings) {
        if (!settings.smartOrder || PrinterMaterialBatch.enabled(settings)) return Phase.FOUNDATION;
        return switch(job.kind()) {
            case PLACE -> phase(Block.getStateFromRawId(job.expected()));
            case ADJUST -> Phase.FINISH;
            default -> Phase.FOUNDATION;
        };
    }
    static boolean supported(ClientWorld world, BlockPos pos, BlockState wanted, PrinterSettings s) {
        if (wanted.getBlock() instanceof FallingBlock && s.fallingCheck && FallingBlock.canFallThrough(world.getBlockState(pos.down()))) return false;
        if (!wanted.canPlaceAt(world,pos)) return false;
        if (!s.airPlace) {
            for (Direction d:Direction.values()) {
                var other=pos.offset(d);
                if (WorldChunks.loaded(world,other) && !world.getBlockState(other).getMaterial().isReplaceable()) return true;
            }
            return false;
        }
        return true;
    }

    static boolean filtered(BlockState wanted,PrinterSettings s) {
        return PrinterRules.filtered(wanted,s.skip) || s.skipWaterlogged && wanted.contains(Properties.WATERLOGGED)
            && wanted.get(Properties.WATERLOGGED);
    }
    static boolean blocked(BlockState current,BlockState wanted,PrinterSettings s) {
        return !current.isAir() && !(s.replace && current.getMaterial().isReplaceable() && PrinterRules.filtered(current,s.replaceable))
            && !PrinterRules.adjustable(current,wanted,s);
    }
    static boolean unsupported(BlockState wanted) {
        if (PrinterRules.forbiddenPrint(wanted)) return true;
        if (secondary(wanted) || wanted.isAir() || wanted.getBlock() instanceof FluidBlock) return false;
        return BuildMaterials.forState(wanted).isEmpty();
    }

    /** Count the remaining units, not both halves of a bed/door or all layers of a partial stack. */
    static List<BuildMaterials.Requirement> needs(BlockState wanted,BlockState current,PrinterSettings s) {
        if (secondary(wanted) || wanted.isAir()) return List.of();
        if (PrinterIcePolicy.waterSource(wanted) && s.waterToIce)
            return current.isOf(Blocks.ICE)?List.of():List.of(new BuildMaterials.Requirement(Items.ICE,1));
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
        if (wanted.contains(Properties.WATERLOGGED) && wanted.get(Properties.WATERLOGGED)
            && !(current.contains(Properties.WATERLOGGED) && current.get(Properties.WATERLOGGED)))
            need.add(new BuildMaterials.Requirement(Items.WATER_BUCKET,1));
        return need;
    }
}
