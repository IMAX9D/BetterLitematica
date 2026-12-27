"""Bridge the world camera and render state into the shared projection renderer."""

from callbacks import mixin


def rendering(t, src, emit, inject):
    api = t.major
    world = (
        "net.minecraft.client.renderer.LevelRenderer"
        if t.official
        else "net.minecraft.client.render.WorldRenderer"
    )
    reload = "allChanged" if t.official else "reload"
    body = """
    @Inject(method="RELOAD",at=@At("RETURN"))
    private void bl$reload(CallbackInfo ci){ForgeClientHooks.resources();}
""".replace("RELOAD", reload)
    if t.official:
        context = src("ProjectionFrame").replace(
            "import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;", ""
        )
        context = context.replace(
            "LevelExtractionContext context",
            "net.minecraft.client.renderer.state.level.LevelRenderState level,net.minecraft.client.DeltaTracker deltaTracker",
        )
        context = context.replace("context.levelState()", "level").replace(
            "context.deltaTracker()", "deltaTracker"
        )
        emit("fabric/ProjectionFrame", context)
        method = "extractLevel" if api <= 64 else "extractRenderState"
        body += """
    @Shadow @Final private net.minecraft.client.renderer.state.level.LevelRenderState levelRenderState;
    @Inject(method="EXTRACT",at=@At("RETURN"))
    private void bl$extract(CallbackInfo ci,@Local(argsOnly=true) net.minecraft.client.DeltaTracker ticks){
        ForgeWorldHooks.extract(levelRenderState,ticks);
    }
""".replace("EXTRACT", method)
        if api >= 65:
            world = "net.minecraft.client.renderer.GameRenderer"
            body = """
    @Inject(method="extract",at=@At("RETURN"))
    private void bl$extract(net.minecraft.client.DeltaTracker ticks,boolean active,CallbackInfo ci){
        var game=((net.minecraft.client.renderer.GameRenderer)(Object)this).gameRenderState();
        if(net.minecraft.client.Minecraft.getInstance().level!=null)
            ForgeWorldHooks.extract(game.levelRenderState,ticks);
    }
"""
            inject(
                "ForgeReloadMixin",
                mixin(
                    "net.minecraft.client.Minecraft",
                    """
    @Inject(method="reloadResourcePacks()Ljava/util/concurrent/CompletableFuture;",at=@At("RETURN"))
    private void bl$reload(CallbackInfoReturnable<java.util.concurrent.CompletableFuture<Void>> ci){
        ci.getReturnValue().thenRunAsync(ForgeClientHooks::resources,net.minecraft.client.Minecraft.getInstance());
    }
""",
                ),
            )
        emit(
            "fabric/ForgeWorldHooks",
            """package dev.betterlitematica.fabric;
import java.util.function.*;
public final class ForgeWorldHooks {
    private static Consumer<ProjectionFrame> extract;
    private static Consumer<Object> before,after;
    static void END_EXTRACTION(Consumer<ProjectionFrame> action){extract=action;}
    static void AFTER_OPAQUE_TERRAIN(Consumer<Object> action){before=action;}
    static void AFTER_SOLID_FEATURES(Consumer<Object> action){after=action;}
    public static void extract(net.minecraft.client.renderer.state.level.LevelRenderState level,net.minecraft.client.DeltaTracker ticks){
        if(extract!=null)extract.accept(new ProjectionFrame(level,ticks));
    }
    public static void before(){if(before!=null)before.accept(null);}
    public static void after(){if(after!=null)after.accept(null);}
}
""",
        )
    elif api < 59:
        mat = "net.minecraft.util.math.Matrix4f" if api <= 43 else "org.joml.Matrix4f"
        stack = "net.minecraft.client.util.math.MatrixStack"
        tick = "float" if api < 51 else "net.minecraft.client.render.RenderTickCounter"
        camera = "net.minecraft.client.render.Camera"
        emit(
            "fabric/WorldRenderContext",
            f"""package dev.betterlitematica.fabric;
record WorldRenderContext({stack} matrixStack,{mat} projectionMatrix,{camera} camera,
    net.minecraft.client.render.Frustum frustum,{tick} {"tickDelta" if api < 51 else "tickCounter"},
    net.minecraft.client.world.ClientWorld world){{
    {mat} positionMatrix(){{return matrixStack.peek().getPositionMatrix();}}
}}
""",
        )
        emit(
            "fabric/ProjectionRenderStage",
            """package dev.betterlitematica.fabric;
final class ProjectionRenderStage {
    static void draw(ProjectionController controller,WorldRenderContext context){
        if(ProjectionShaderPass.shadowPass())return;
        ProjectionShaderPass.defer(context.world(),()->{
            try{controller.render(context);controller.capturePreview();}
            finally{EntityOverlayMask.reset();}
        });
    }
}
""",
        )
        emit(
            "fabric/ForgeWorldHooks",
            """package dev.betterlitematica.fabric;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.util.math.MatrixStack;
public final class ForgeWorldHooks {
    private static Consumer<WorldRenderContext> begin,mask,entities,last,end;
    private static WorldRenderContext frame;
    static void START(Consumer<WorldRenderContext> callback){begin=callback;}
    static void BEFORE_ENTITIES(Consumer<WorldRenderContext> callback){mask=callback;}
    static void AFTER_ENTITIES(Consumer<WorldRenderContext> callback){entities=callback;}
    static void LAST(Consumer<WorldRenderContext> callback){last=callback;}
    static void END(Consumer<WorldRenderContext> callback){end=callback;}
    public static void begin(CAMERA camera,TICKS ticks,MATRIX pose,MATRIX projection){
        var client=MinecraftClient.getInstance();
        frame=null;
        if(begin==null||client.world==null||ProjectionShaderPass.shadowPass())return;
        var stack=new MatrixStack();
        stack.peek().getPositionMatrix().COPY(pose);
        var frustum=new Frustum(pose,projection);
        var at=camera.getPos();
        frustum.setPosition(at.x,at.y,at.z);
        frame=new WorldRenderContext(stack,projection,camera,frustum,ticks,client.world);
        begin.accept(frame);
        last.accept(frame);
    }
    public static void before(){if(frame!=null&&mask!=null)mask.accept(frame);}
    public static void after(){if(frame!=null&&entities!=null)entities.accept(frame);}
    public static void finish(){if(frame!=null&&end!=null)end.accept(frame);frame=null;}
}
""".replace("CAMERA", camera)
            .replace("TICKS", tick)
            .replace("MATRIX", mat)
            .replace("COPY", "load" if api <= 43 else "set"),
        )
        first = f"{stack} matrices" if api < 50 else f"{mat} position"
        projection = 0 if api < 50 else 1
        pose = "matrices.peek().getPositionMatrix()" if api < 50 else "position"
        body += f"""
    @Inject(method="render",at=@At("HEAD"))
    private void bl$frame(CallbackInfo ci,@Local(argsOnly=true) {camera} camera,
        @Local(argsOnly=true,ordinal=0) {tick} ticks,@Local(argsOnly=true,ordinal=0) {first},
        @Local(argsOnly=true,ordinal={projection}) {mat} projection){{
        ForgeWorldHooks.begin(camera,ticks,{pose},projection);
    }}
    @Inject(method="render",at=@At("RETURN"))
    private void bl$end(CallbackInfo ci){{ForgeWorldHooks.finish();}}
"""
        if api < 53:
            body += """
    @Inject(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V",args="ldc=entities"),require=0)
    private void bl$mask(CallbackInfo ci){ForgeWorldHooks.before();}
    @Inject(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V",args="ldc=blockentities"),require=0)
    private void bl$entities(CallbackInfo ci){ForgeWorldHooks.after();}
"""
        else:
            body += """
    @Inject(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V",args="ldc=entities"),require=0)
    private void bl$mask(CallbackInfo ci){ForgeWorldHooks.before();}
"""
    inject("ForgeWorldMixin", mixin(world, body))
