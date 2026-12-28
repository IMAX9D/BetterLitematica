"""Map lifecycle, input and HUD callbacks to native events and vanilla injection points."""

import re


def event(t, name):
    return (
        (
            name + ".BUS.addListener(("
            if t.major >= 56
            else "net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(("
        )
        + name
        + " event)->{"
    )


def feedback(t, s):
    name = (
        "net.minecraftforge.client.event.ScreenEvent."
        + ("InitScreenEvent" if t.major <= 40 else "Init")
        + ".Post"
    )
    s = re.sub(
        r"private static String version\(String id\).*",
        'private static String version(String id){return net.minecraftforge.fml.ModList.get().getModContainerById(id).map(mod->mod.getModInfo().getVersion().toString()).orElse("unknown");}',
        s,
    )
    if t.official:
        s = s.replace("ModList.get().getModContainerById", "ModList.getModContainerById")
    a = s.index("service();net.fabricmc")
    b = s.index("            if(screen instanceof", a)
    s = (
        s[:a]
        + """service();
        ForgeClientHooks.join=()->enteredWorld=true;
        """
        + event(t, name)
        + """
            var mc=client;var screen=event.getScreen();int width=screen.width,height=screen.height;
"""
        + s[b:]
    )
    return re.sub(
        r"net\.fabricmc\.fabric\.api\.client\.screen\.v1\.Screens\.get\w+\(screen\)\.add\(",
        "event.addListener(",
        s,
    )


def client(t, s):
    s = re.sub(r"^import (?:static )?net\.fabricmc\..*?;\n", "", s, flags=re.M)
    cmd = "net.minecraft.commands.Commands" if t.official else "net.minecraft.server.command.CommandManager"
    s = s.replace(
        "package dev.betterlitematica.fabric;",
        "package dev.betterlitematica.fabric;\nimport static " + cmd + ".*;",
    )
    s = s.replace(" implements ClientModInitializer", "").replace(
        "@Override public void onInitializeClient()", "public void onInitializeClient()"
    )
    s = s.replace(
        "net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.", "ClientLifecycleEvents."
    )
    for name, hook in [
        ("ClientTickEvents.START_CLIENT_TICK", "start"),
        ("ClientTickEvents.END_CLIENT_TICK", "end"),
        ("ClientLifecycleEvents.CLIENT_STARTED", "started"),
        ("ClientLifecycleEvents.CLIENT_STOPPING", "stopping"),
        ("ClientPlayConnectionEvents.DISCONNECT", "disconnect"),
        ("HudRenderCallback.EVENT", "hud"),
        ("net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT", "attack"),
        ("net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT", "use"),
    ]:
        s = s.replace(name + ".register(", "ForgeClientHooks." + hook + "(")
    s = re.sub(
        r'net\.fabricmc\.fabric\.api\.client\.rendering\.v1\.hud\.HudElementRegistry\.addLast\(Identifier.fromNamespaceAndPath\("betterlitematica","hud"\),',
        "ForgeClientHooks.hud(",
        s,
    )
    if t.major >= 67:
        # Starting in 26.4 the HUD extractor carries the delta tracker itself.
        s = s.replace("ForgeClientHooks.hud(context->", "ForgeClientHooks.hud((context,delta)->")
    s = re.sub(r"WorldRenderEvents\.(\w+)\.register\(", r"ForgeWorldHooks.\1(", s)
    s = re.sub(
        r"net\.fabricmc\.fabric\.api\.client\.rendering\.v1\.level\.LevelRenderEvents\.(\w+)\.register\(",
        r"ForgeWorldHooks.\1(",
        s,
    )
    a = s.index("        ResourceManagerHelper.get(")
    b = s.index("            var root=literal(", a)
    s = (
        s[:a]
        + """        ForgeClientHooks.reload=()->{controller.resourcesReloaded();ui.clearTextures();};
        """
        + event(t, "net.minecraftforge.client.event.RegisterClientCommandsEvent")
        + """
            var dispatcher=event.getDispatcher();
"""
        + s[b:]
    )
    s = s.replace("dispatcher.register(root);\n        }\n", "dispatcher.register(root);\n        });\n")
    s = s.replace("PasteChunks.initialize();", "")
    s = s.replace("var frame=new ProjectionFrame(context);", "var frame=context;")
    if "CoreShader" in s:
        raise ValueError("Shader registration moved to Forge mod bus")
    return s


def mixin(target, body):
    return (
        """package dev.betterlitematica.fabric.mixin;
import dev.betterlitematica.fabric.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.sugar.Local;
@Mixin("""
        + target
        + """.class)
abstract class MIXIN {
"""
        + body
        + "\n}\n"
    )


def lifecycle(t, emit, inject):
    api = t.major
    mc = "net.minecraft.client.Minecraft" if t.official else "net.minecraft.client.MinecraftClient"
    hud = "net.minecraft.client.gui." + ("Hud" if api >= 65 else "Gui" if t.official else "hud.InGameHud")
    gui = (
        "net.minecraft.client.gui.GuiGraphicsExtractor"
        if t.official
        else "net.minecraft.client.gui.DrawContext"
        if api >= 46
        else "net.minecraft.client.util.math.MatrixStack"
    )
    world = "net.minecraft.world.level.Level" if t.official else "net.minecraft.world.World"
    pos = "net.minecraft.core.BlockPos" if t.official else "net.minecraft.util.math.BlockPos"
    side = "net.minecraft.core.Direction" if t.official else "net.minecraft.util.math.Direction"
    result = "net.minecraft.world.InteractionResult" if t.official else "net.minecraft.util.ActionResult"
    hit = "net.minecraft.world.phys.BlockHitResult" if t.official else "net.minecraft.util.hit.BlockHitResult"
    connection = "getConnection" if t.official else "getNetworkHandler"
    level = "level" if t.official else "world"
    manager = (
        "net.minecraft.client.multiplayer.MultiPlayerGameMode"
        if t.official
        else "net.minecraft.client.network.ClientPlayerInteractionManager"
    )
    emit(
        "fabric/ForgeClientHooks",
        f"""package dev.betterlitematica.fabric;
import java.util.function.*;
public final class ForgeClientHooks {{
    interface Attack {{ {result} run(Object player,{world} world,Object hand,{pos} pos,{side} side); }}
    interface Use {{ {result} run(Object player,{world} world,Object hand,{hit} hit); }}
    private static Consumer<{mc}> first,last,init,exit;
    private static BiConsumer<Object,{mc}> lost;
    private static BiConsumer<{gui},Float> overlay;
    private static Attack attack;
    private static Use use;
    private static Object previous;
    static Runnable reload,join;
    static void start(Consumer<{mc}> value){{first=first==null?value:first.andThen(value);}}
    static void end(Consumer<{mc}> value){{last=last==null?value:last.andThen(value);}}
    static void stopping(Consumer<{mc}> value){{exit=value;}}
    static void started(Consumer<{mc}> value){{init=value;}}
    static void disconnect(BiConsumer<Object,{mc}> value){{lost=value;}}
    static void hud(BiConsumer<{gui},Float> value){{overlay=value;}}
    static void attack(Attack value){{attack=value;}}
    static void use(Use value){{use=value;}}
    public static void tick(boolean head){{
        var mc={mc}.getInstance();
        if(first==null){{
            new BetterLitematicaClient().onInitializeClient();
            if(init!=null)init.accept(mc);
        }}
        if(!head){{last.accept(mc);return;}}
        var current=mc.{connection}();
        if(current!=previous){{
            if(previous!=null)lost.accept(previous,mc);
            if(current!=null&&join!=null)join.run();
            previous=current;
        }}
        first.accept(mc);
    }}
    public static void close(){{if(exit!=null)exit.accept({mc}.getInstance());}}
    public static void draw({gui} graphics){{if(overlay!=null)overlay.accept(graphics,0f);}}
    public static void resources(){{if(reload!=null)reload.run();}}
    public static boolean attackBlock({pos} p,{side} direction){{
        var mc={mc}.getInstance();
        return attack!=null && attack.run(mc.player,mc.{level},null,p,direction)=={result}.FAIL;
    }}
    public static boolean useBlock({hit} hit){{
        var mc={mc}.getInstance();
        return use!=null && use.run(mc.player,mc.{level},null,hit)=={result}.FAIL;
    }}
}}
""",
    )
    inject(
        "ForgeGameLoopMixin",
        mixin(
            mc,
            """
    @Inject(method="tick",at=@At("HEAD"))
    private void bl$begin(CallbackInfo ci){ForgeClientHooks.tick(true);}
    @Inject(method="tick",at=@At("RETURN"))
    private void bl$finish(CallbackInfo ci){ForgeClientHooks.tick(false);}
    @Inject(method="close",at=@At("HEAD"))
    private void bl$shutdown(CallbackInfo ci){ForgeClientHooks.close();}
""",
        ),
    )
    # These SecureModules builds use a shared, interruptible ZipFileSystem.
    # Interrupting a sound buffer read can close the Minecraft JAR for every
    # class loader. The executor has already set its volatile shutdown flag
    # and waits with LockSupport.park(). Wake it without interrupting I/O.
    # Leave join() and the caller's interrupt restoration (ordinal 1) intact.
    affected = {"securemodules-2.2.7.jar", "securemodules-2.2.19.jar", "securemodules-2.2.21.jar"}
    if any(p.name in affected for p in t.libs):
        inject(
            "ForgeSoundShutdownMixin",
            mixin(
                "net.minecraft.client.sound.SoundExecutor",
                """
    @Redirect(method="STOP", at=@At(value="INVOKE", target="Ljava/lang/Thread;interrupt()V", ordinal=0))
    private void betterlitematica$wakeSoundWorker(Thread worker){
        java.util.concurrent.locks.LockSupport.unpark(worker);
    }
""".replace("STOP", "stop" if api >= 59 else "restart"),
            ),
        )
    inject(
        "ForgeHudMixin",
        mixin(
            hud,
            f'''
    @Inject(method="{"extractRenderState" if t.official else "render"}",at=@At("RETURN"))
    private void bl$draw(CallbackInfo ci,@Local(argsOnly=true) {gui} graphics){{ForgeClientHooks.draw(graphics);}}
''',
        ),
    )
    inject(
        "ForgeInteractionMixin",
        mixin(
            manager,
            f'''
    @Inject(method="{"startDestroyBlock" if t.official else "attackBlock"}",at=@At("HEAD"),cancellable=true)
    private void bl$attack({pos} pos,{side} face,CallbackInfoReturnable<Boolean> ci){{
        if(ForgeClientHooks.attackBlock(pos,face))ci.setReturnValue(false);
    }}
    @Inject(method="{"useItemOn" if t.official else "interactBlock"}",at=@At("HEAD"),cancellable=true)
    private void bl$use(CallbackInfoReturnable<{result}> ci,@Local(argsOnly=true) {hit} hit){{
        if(ForgeClientHooks.useBlock(hit))ci.setReturnValue({result}.FAIL);
    }}
''',
        ),
    )
    inject(
        "ForgeIntegratedTickMixin",
        mixin(
            "net.minecraft.server.MinecraftServer",
            f'''
    @Inject(method="{"tickServer" if t.official else "tick"}",at=@At("RETURN"))
    private void bl$tick(CallbackInfo ci){{ForgePlatform.tick((net.minecraft.server.MinecraftServer)(Object)this);}}
''',
        ),
    )
