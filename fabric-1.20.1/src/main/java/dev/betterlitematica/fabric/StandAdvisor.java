package dev.betterlitematica.fabric;

import dev.betterlitematica.construction.*;
import dev.betterlitematica.core.*;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import java.util.function.Function;

/** Read-only, time-sliced search. This class never moves the player or starts the printer. */
final class StandAdvisor {
    record Tip(Vec3i feet,int blocks,boolean flying){}
    private final MinecraftClient client;
    private final ProjectionController controller;
    private ConstructionSurvey survey;
    private Vec3i anchor;
    private StandCoverage coverage;
    private Tip tip,best;
    private boolean flying;
    private double reach,eyeHeight,bestDistance;
    private int index,ticks,next;
    private Function<Vec3i,ProjectionController.PrinterSample> projected;
    private PrinterRange.Shape shape;

    StandAdvisor(MinecraftClient client,ProjectionController controller){
        this.client=client;this.controller=controller;
    }
    void reset(){
        survey=null;anchor=null;tip=best=null;coverage=null;projected=null;next=0;
    }
    Tip tip(){return tip;}

    void update(ConstructionPlan plan){
        ticks++;
        var s=plan.survey();
        var player=client.player;
        var target=s==null?null:s.target();
        if(!controller.options().display.recommendStand || !plan.guiding() || plan.locating()
            || target==null || target.issue()!=SurveyTotals.Issue.READY || target.missing(controller.printer().stock())!=null
            || client.interactionManager==null || player==null || player.isSpectator() || player.isDead()
            || player.hasVehicle() || player.isFallFlying() || player.isSwimming()
            || plan.crew().joined()&&!plan.crew().granted() || !s.error().isEmpty()){
            reset();return;
        }
        var settings=controller.options().printer;
        double maxReach=client.interactionManager.getReachDistance();
        double range=Math.min(8,settings.range==0?maxReach:Math.min(maxReach,settings.range));
        double height=player.getEyeHeight(player.getPose());
        boolean airborne=player.getAbilities().flying;
        if(range<=0||height<=0||height>3){reset();return;}
        if(s!=survey||!target.pos().equals(anchor)||flying!=airborne||reach!=range||eyeHeight!=height||shape!=settings.shape){
            reset();survey=s;anchor=target.pos();flying=airborne;reach=range;eyeHeight=height;shape=settings.shape;
        }
        if(tip!=null && !fits(tip.feet())){tip=null;next=0;}
        if(ticks<next)return;
        long end=System.nanoTime()+550_000L;
        if(coverage==null) {
            coverage=new StandCoverage(anchor,reach,eyeHeight,shape);
            survey.fillCoverage(anchor,coverage);
            projected=controller.printerSampler(plan.id());
            index=0;best=null;bestDistance=Double.POSITIVE_INFINITY;
        }
        int attempts=0;
        while(index<coverage.size() && attempts++<160 && (attempts==1||System.nanoTime()<end)){
            int i=index++;
            var feet=coverage.feet(i);
            if(!fits(feet))continue;
            int score=coverage.count(i);
            if(score==0||best!=null&&score<best.blocks())continue;
            double distance=player.squaredDistanceTo(feet.x()+.5,feet.y(),feet.z()+.5);
            if(tip!=null && feet.equals(tip.feet()))distance-=2;
            if(best!=null&&score==best.blocks()&&distance>=bestDistance)continue;
            if(reserved(feet)||reserved(feet.add(UP)))continue;
            best=new Tip(feet,score,flying);
            bestDistance=distance;
        }
        if(index>=coverage.size()){
            tip=best!=null&&fits(best.feet())?best:null;
            coverage=null;next=ticks+12;
        }
    }

    private static final Vec3i UP=new Vec3i(0,1,0);
    private boolean reserved(Vec3i p){
        var sample=projected.apply(p);
        return sample==null||sample.inside()&&(sample.state()==null||!sample.state().isAir());
    }
    private boolean fits(Vec3i point){
        var world=client.world;
        var p=new BlockPos(point.x(),point.y(),point.z());
        if(world.isOutOfHeightLimit(p)||world.isOutOfHeightLimit(p.up())||!world.getWorldBorder().contains(p)
                ||!WorldChunks.loaded(world,p))return false;
        if(!flying){
            var floor=p.down();var state=world.getBlockState(floor);
            if(!state.isSideSolidFullSquare(world,floor,Direction.UP) || unsafe(state) ||
                state.isOf(Blocks.MAGMA_BLOCK) || state.isOf(Blocks.POWDER_SNOW))return false;
        }
        if(unsafe(world.getBlockState(p))||unsafe(world.getBlockState(p.up())))return false;
        double x=point.x()+.5,z=point.z()+.5,y=point.y();
        return world.isSpaceEmpty(client.player,new Box(x-.31,y,z-.31,x+.31,y+1.81,z+.31));
    }
    private static boolean unsafe(BlockState state){
        return !state.getFluidState().isEmpty() || state.getBlock() instanceof AbstractFireBlock
            || state.getBlock() instanceof CampfireBlock || state.isOf(Blocks.CACTUS)
            || state.isOf(Blocks.SWEET_BERRY_BUSH) || state.isOf(Blocks.WITHER_ROSE)
            || state.isOf(Blocks.POWDER_SNOW) || state.isOf(Blocks.NETHER_PORTAL)
            || state.isOf(Blocks.END_PORTAL) || state.isOf(Blocks.END_GATEWAY);
    }
}
