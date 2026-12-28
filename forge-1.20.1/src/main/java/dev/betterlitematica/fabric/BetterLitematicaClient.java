package dev.betterlitematica.fabric;

import com.mojang.brigadier.arguments.*;
import dev.betterlitematica.core.LayerRange;
import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.*;
import org.lwjgl.glfw.GLFW;
import org.slf4j.*;

import net.minecraftforge.client.event.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import static net.minecraft.server.command.CommandManager.*;

@Mod.EventBusSubscriber(modid="betterlitematica",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class BetterLitematicaClient {
    private static volatile ProjectionController activeController;
    private static ProjectionController stoppingController;

    // Forge can announce shutdown in the middle of a tick. Oculus may still
    // sample the last HUD texture in the level pass that follows that tick.
    public static void closeClient(){
        var controller=stoppingController!=null?stoppingController:activeController;
        if(controller==null)return;
        activeController=stoppingController=null;
        interactions=null;
        try{controller.close();}
        finally{
            try{IndependentUi.INSTANCE.close();}
            finally{EntityOverlayMask.close();}
        }
    }

    private static ModeWheelInput modeWheelInput;
    private static StatusHud statusHud;
    public static boolean constructionOwnsInput(){var c=activeController;return c!=null&&(c.printer().running()||c.bedrock().enabled()||NativeMiner.acting()||AccuratePlacement.activeAction());}
    static void previewBadgePosition(IndependentUi ui,ProjectionController controller,dev.betterlitematica.core.UiViewport view){
        statusHud.drawBadges(ui,controller,view,true);
    }
    static boolean scrollNearby(double x,double y,double amount){return statusHud!=null&&statusHud.scroll(x,y,amount);}
    public static boolean wheelKey(long window,int key,int scan,int action){boolean consumed=modeWheelInput!=null&&modeWheelInput.key(window,key,scan,action);if(consumed&&interactions!=null)interactions.suspendInput();return consumed;}
    public static boolean wheelMouse(long window,int button,int action){return modeWheelInput!=null&&modeWheelInput.mouse(window,button,action);}
    public static boolean wheelBlocksWorldInput(){return modeWheelInput!=null&&modeWheelInput.blocksWorldInput();}
    public static boolean wheelSharesPlayerListHold(){return modeWheelInput!=null&&modeWheelInput.sharesPlayerListHold();}
    private final DeferredMenuOpen menuOpen=new DeferredMenuOpen();
    public static boolean toolInput(long window,int key,int action){return activeController!=null&&activeController.tool().event(window,key,action);}
    public static boolean toolBlocksWorld(){return activeController!=null&&activeController.tool().blocksVanilla();}
    public static void inputEvent(long window,int key,int action){if(interactions!=null)interactions.inputEvent(window,key,action);}
    private void openFromCommand(MinecraftClient client,ProjectionController controller,java.util.function.Function<net.minecraft.client.gui.screen.Screen,net.minecraft.client.gui.screen.Screen> factory){
        var origin=client.currentScreen;
        var parent=origin instanceof net.minecraft.client.gui.screen.ChatScreen?null:origin;
        menuOpen.request(client.world,client.getNetworkHandler(),origin,()->controller.action(()->client.setScreen(factory.apply(parent))));
    }
    public static boolean editUse(){return activeController!=null&&(activeController.tool().edit(true)||activeController.editor().use());}
    public static boolean editAttack(){return activeController!=null&&(activeController.tool().edit(false)||activeController.editor().attack());}
    public static boolean editActive(){return activeController!=null&&activeController.editor().claimsInput();}
    public static boolean editEscape(){return activeController!=null&&activeController.editor().escape();}
    public static void supplyOpened(int sync,net.minecraft.screen.ScreenHandlerType<?> type){var c=activeController;if(c!=null)c.printer().supplyOpened(sync,type);}
    public static void containerOpening(net.minecraft.screen.ScreenHandlerType<?> type){var c=activeController;if(c!=null&&MinecraftClient.getInstance().isOnThread())c.printer().containerOpening(type);}
    public static void supplyInventory(int sync){var c=activeController;if(c!=null)c.printer().supplyInventory(sync);}
    public static void containerInventory(net.minecraft.network.packet.s2c.play.InventoryS2CPacket packet){var c=activeController;if(c!=null)c.printer().containerInventory(packet);}
    public static void containerSlot(net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket packet){var c=activeController;if(c!=null)c.printer().containerSlot(packet);}
    public static void manualContainerInteraction(){var c=activeController;if(c!=null)c.printer().manualContainerInteraction();}
    public static boolean printerSignOpened(net.minecraft.block.entity.SignBlockEntity sign,boolean front){var c=activeController;return c!=null&&MinecraftClient.getInstance().isOnThread()&&c.printer().signOpened(sign,front);}
    public static void manualSignInteraction(net.minecraft.util.math.BlockPos pos){var c=activeController;if(c!=null&&MinecraftClient.getInstance().isOnThread())c.printer().manualSignInteraction(pos);}
    public static void manualInventory(){var c=activeController;if(c!=null)c.printer().manualInventory();}
    public static void confirmedProjectionBlock(net.minecraft.util.math.BlockPos pos,net.minecraft.block.BlockState state){var controller=activeController;if(controller!=null&&MinecraftClient.getInstance().isOnThread()){controller.printer().confirmed(pos,state);NativeMiner.update(pos,state);}}
    public static boolean nativeMiningBusy(){var c=activeController;return NativeMiner.busy()||c!=null&&(c.bedrock().enabled()||c.printer().running()&&c.options().printer.bedrock);}
    public static float miningYaw(float original){return NativeMiner.packetYaw(original);}
    public static float miningPitch(float original){return NativeMiner.packetPitch(original);}
    public static void projectionBlockChanged(net.minecraft.world.BlockView world,net.minecraft.util.math.BlockPos pos){var controller=activeController;if(controller!=null)controller.worldBlockChanged(world,pos);}
    public static void projectionChunkChanged(net.minecraft.world.BlockView world,int x,int z){var controller=activeController;if(controller!=null)controller.worldChunkChanged(world,x,z);}
    static int wheelKeyCode(){return activeController==null?GLFW.GLFW_KEY_TAB:ModeWheelInput.bindingCode(activeController.options().keys.getOrDefault("wheel","TAB"));}
    static BuildingInteractions interactions;
    public static boolean useProjection(){return interactions!=null&&interactions.use();}
    public static boolean pickProjection(){return interactions!=null&&interactions.pick();}
    public static boolean scrollTool(double amount){return interactions!=null&&interactions.scroll(amount);}
    public static boolean preservePrinterBreaking(){return interactions!=null&&interactions.preservePrinterBreaking();}
    public static void manualPrinterInteraction(){if(interactions!=null)interactions.manualPrinterInteraction();}
    static final Logger LOGGER=LoggerFactory.getLogger("betterlitematica");
    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event){ProjectionShaders.register(event);}

    @SubscribeEvent
    public static void registerResources(RegisterClientReloadListenersEvent event){
        event.registerReloadListener(
            (SynchronousResourceReloader)manager->MinecraftClient.getInstance().execute(()->{
                var controller=activeController;
                if(controller!=null){controller.resourcesReloaded();IndependentUi.INSTANCE.clearTextures();}
            }));
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event){
        event.enqueueWork(()->new BetterLitematicaClient().initialize());
    }

    private void initialize(){
        var bus=MinecraftForge.EVENT_BUS;
        dev.betterlitematica.io.SourceVersions.install(new SourceVersions1201());
        try{PrinterColdWarmup.initialize();}catch(RuntimeException e){LOGGER.warn("Printer read-only startup preparation unavailable",e);}
        MinecraftClient client=MinecraftClient.getInstance();ProjectionController controller=new ProjectionController(client);activeController=controller;controller.plan().crew().register();modeWheelInput=new ModeWheelInput(client,controller);
        BugReports.register(client,controller);
        interactions=new BuildingInteractions(client,controller);
        IndependentUi ui=IndependentUi.INSTANCE;
        var information=new ProjectionInformation();
        var toolHud=new ToolHud();
        statusHud=new StatusHud();
        int[] informationTick={0};
        bus.addListener((TickEvent.ClientTickEvent event)->{
            if(activeController==null)return;
            if(event.phase==TickEvent.Phase.START){
                modeWheelInput.tick();
                menuOpen.tick(client.world,client.getNetworkHandler(),client.currentScreen);
                return;
            }
            controller.tick();
            CompatibilityNotice.tick(client);
            interactions.tick();
            if(!controller.printer().running())PrinterColdWarmup.step(client);
            controller.printer().tickHud();
            controller.bedrock().tick();
            if(!controller.bedrock().enabled())controller.printer().tick();
            if(++informationTick[0]%4==0)information.update(client,controller);
        });
        bus.addListener((PlayerInteractEvent.LeftClickBlock event)->{
            if(activeController==null||event.getLevel()!=client.world||event.getAction()!=PlayerInteractEvent.LeftClickBlock.Action.START)return;
            var pos=event.getPos();
            if(controller.bedrock().attack(pos) || interactions.blockClick(true,new net.minecraft.util.hit.BlockHitResult(
                    net.minecraft.util.math.Vec3d.ofCenter(pos),event.getFace(),pos,false))){
                event.setCancellationResult(net.minecraft.util.ActionResult.FAIL);
                event.setCanceled(true);
            }
        });
        bus.addListener((PlayerInteractEvent.RightClickBlock event)->{
            if(activeController!=null && event.getLevel()==client.world && (controller.bedrock().use(event.getPos())||interactions.blockClick(false,event.getHitVec()))){
                event.setCancellationResult(net.minecraft.util.ActionResult.FAIL);
                event.setCanceled(true);
            }
        });
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut event)->client.execute(()->{
            if(activeController==null||client.getNetworkHandler()!=null && client.getNetworkHandler().getConnection()!=event.getConnection())return;
            modeWheelInput.clear();menuOpen.clear();controller.disconnect();EntityOverlayMask.close();
        }));
        bus.addListener((GameShuttingDownEvent event)->{
            // Forge can fire during a tick, before the final END and logout callbacks.
            if(activeController==null)return;
            stoppingController=activeController;activeController=null;interactions=null;
            modeWheelInput.clear();menuOpen.clear();
        });
        bus.addListener((RenderLevelStageEvent event)->{
            if(activeController==null || client.world==null || ProjectionShaderPass.shadowPass())return;
            var stage=event.getStage();
            if(stage==RenderLevelStageEvent.Stage.AFTER_SKY){
                if(ProjectionShaderPass.begin()){EntityOverlayMask.reset();interactions.frame();}
            }else if(stage==RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS){
                EntityOverlayMask.before(client,controller.entityOverlayMaskNeeded(new WorldRenderContext(event,client.world)));
            }else if(stage==RenderLevelStageEvent.Stage.AFTER_ENTITIES){
                EntityOverlayMask.after(client);
            }else if(stage==RenderLevelStageEvent.Stage.AFTER_WEATHER){
                // AFTER_LEVEL receives the projection setup stack, without camera rotation.
                // Snapshot the level view here while it still follows the player.
                ProjectionRenderStage.draw(controller,new WorldRenderContext(event,client.world));
            }else if(stage==RenderLevelStageEvent.Stage.AFTER_LEVEL){
                try{ProjectionShaderPass.flush(client.world);}
                finally{EntityOverlayMask.reset();}
            }
        });
        bus.addListener((RenderGuiEvent.Post event)->{
            var context=event.getGuiGraphics();
            if(activeController==null||client.world==null||client.player==null||client.options.hudHidden||HudLayout.menuHidesHud(client.currentScreen))return;
            var layout=HudLayout.of(client,false);if(!ui.beginHud(context,layout.viewport()))return;
            try{
                layout=information.arrange(ui,layout);
                double toolTop=toolHud.top(client,ui,controller,layout);
                statusHud.draw(ui,controller,layout,toolTop);
                information.draw(client,ui,layout);
                toolHud.draw(client,ui,controller,layout,toolTop);
                controller.plan().draw(ui,layout,statusHud);
            }finally{ui.end();}
        });
        bus.addListener((RegisterClientCommandsEvent event)->{
            var dispatcher=event.getDispatcher();
            var root=literal("bl").executes(c->{controller.report("在 /bl 后输入空格并按 Tab 查看指令。用 /bl list 查看投影，/bl load <文件名> 加载，/bl verify 校验，/bl settings 打开设置。");return 1;});
            root.then(literal("list").executes(c->controller.action(controller::listPlacements)));
            root.then(literal("select").then(argument("number",IntegerArgumentType.integer(1,8)).executes(c->controller.action(()->controller.selectNumber(IntegerArgumentType.getInteger(c,"number"))))));
            root.then(literal("duplicate").executes(c->controller.action(controller::duplicate)));
            root.then(literal("rename").then(argument("name",StringArgumentType.string()).executes(c->controller.action(()->controller.rename(StringArgumentType.getString(c,"name"))))));
            root.then(literal("lock").executes(c->controller.action(controller::toggleLock)));
            root.then(literal("reload").executes(c->controller.action(controller::reload)));
            root.then(literal("unloadall").executes(c->controller.action(controller::unloadAll)));
            root.then(literal("rendering").executes(c->controller.action(controller::toggleRendering)));
            root.then(literal("verify").executes(c->controller.action(controller::startAnalysis)));
            root.then(literal("pause").executes(c->controller.action(controller::pauseAnalysis)));
            root.then(literal("cancel").executes(c->controller.action(controller::cancelAnalysis)));
            root.then(literal("materials").executes(c->controller.action(()->openFromCommand(client,controller,parent->new AnalysisScreen(parent,controller,true)))));
            root.then(literal("pos1").executes(c->controller.action(()->controller.selectionCorner(true))));
            root.then(literal("pos2").executes(c->controller.action(()->controller.selectionCorner(false))));
            root.then(literal("area").then(argument("name",StringArgumentType.string()).executes(c->controller.action(()->controller.selectionAdd(StringArgumentType.getString(c,"name"))))));
            root.then(literal("capture").then(argument("file",StringArgumentType.string()).executes(c->controller.action(()->controller.capture(StringArgumentType.getString(c,"file"))))));
            root.then(literal("replace").then(argument("from",StringArgumentType.string()).then(argument("to",StringArgumentType.string()).then(argument("output",StringArgumentType.string()).executes(c->controller.action(()->controller.editReplace(StringArgumentType.getString(c,"from"),StringArgumentType.getString(c,"to"),StringArgumentType.getString(c,"output"),false)))))));
            root.then(literal("settings").executes(c->controller.action(()->openFromCommand(client,controller,parent->new OptionsScreen(parent,controller)))));
            root.then(literal("convert").then(argument("format",StringArgumentType.word()).then(argument("output",StringArgumentType.string()).executes(c->controller.action(()->controller.convertSource(StringArgumentType.getString(c,"format"),StringArgumentType.getString(c,"output")))))));
            root.then(literal("fill").then(argument("state",StringArgumentType.string()).executes(c->controller.action(()->controller.fill(StringArgumentType.getString(c,"state"),null)))));
            root.then(literal("replaceworld").then(argument("from",StringArgumentType.string()).then(argument("to",StringArgumentType.string()).executes(c->controller.action(()->controller.fill(StringArgumentType.getString(c,"to"),StringArgumentType.getString(c,"from")))))));
            root.then(literal("deletearea").executes(c->controller.action(()->controller.fill("minecraft:air",null))));
            root.then(literal("printer").executes(c->controller.action(()->openFromCommand(client,controller,parent->new PrinterScreen(parent,controller)))));
            root.then(literal("bedrock").executes(c->controller.action(()->openFromCommand(client,controller,parent->new BedrockScreen(parent,controller))))
                .then(literal("toggle").executes(c->controller.action(()->controller.bedrock().toggle())))
                .then(literal("clear").executes(c->controller.action(()->controller.bedrock().clear()))));
            root.then(literal("tasks").executes(c->controller.action(()->openFromCommand(client,controller,parent->new TaskScreen(parent,controller)))));
            root.then(literal("mcfunction").then(argument("output",StringArgumentType.string()).executes(c->controller.action(()->controller.commands(StringArgumentType.getString(c,"output"),dev.betterlitematica.core.ReplaceRule.ALL,true)))));
            root.then(literal("pastecommands").then(argument("replace",StringArgumentType.word()).executes(c->controller.action(()->controller.commands(null,dev.betterlitematica.core.ReplaceRule.valueOf(StringArgumentType.getString(c,"replace").toUpperCase(java.util.Locale.ROOT)),false)))));
            root.then(literal("projects").executes(c->controller.action(()->openFromCommand(client,controller,parent->new ProjectScreen(parent,controller)))));
            root.then(literal("load").then(argument("file",StringArgumentType.string()).executes(c->controller.action(()->controller.load(StringArgumentType.getString(c,"file"))))));
            root.then(literal("unload").executes(c->controller.action(controller::unload)));
            root.then(literal("here").executes(c->controller.action(controller::here)));
            root.then(literal("rotate").then(argument("degrees",IntegerArgumentType.integer(-360,360)).executes(c->controller.action(()->controller.rotate(IntegerArgumentType.getInteger(c,"degrees"))))));
            root.then(literal("mirror").then(argument("axis",StringArgumentType.word()).executes(c->controller.action(()->controller.mirror(StringArgumentType.getString(c,"axis"))))));
            root.then(literal("move").then(argument("x",IntegerArgumentType.integer(-30_000_000,30_000_000))
                .then(argument("y",IntegerArgumentType.integer(-30_000_000,30_000_000))
                    .then(argument("z",IntegerArgumentType.integer(-30_000_000,30_000_000))
                        .executes(c->controller.action(()->controller.move(IntegerArgumentType.getInteger(c,"x"),IntegerArgumentType.getInteger(c,"y"),IntegerArgumentType.getInteger(c,"z"))))))));
            var layer=literal("layer");layer.then(literal("all").executes(c->controller.action(controller::allLayers)));
            for(LayerRange.Axis axis:LayerRange.Axis.values())layer.then(literal(axis.name().toLowerCase(java.util.Locale.ROOT))
                .then(argument("min",IntegerArgumentType.integer(-30_000_000,30_000_000))
                    .then(argument("max",IntegerArgumentType.integer(-30_000_000,30_000_000))
                        .executes(c->controller.action(()->controller.layer(axis,IntegerArgumentType.getInteger(c,"min"),IntegerArgumentType.getInteger(c,"max")))))));
            root.then(layer);
            root.then(literal("alpha").then(argument("opacity",FloatArgumentType.floatArg(0.05f,1f)).executes(c->controller.action(()->controller.opacity(FloatArgumentType.getFloat(c,"opacity"))))));
            root.then(literal("show").executes(c->controller.action(controller::toggle)));
            root.then(literal("info").executes(c->controller.action(controller::info)));
            root.then(literal("counts").executes(c->controller.action(controller::blockCounts)));
            dispatcher.register(root);
        });
    }
}
