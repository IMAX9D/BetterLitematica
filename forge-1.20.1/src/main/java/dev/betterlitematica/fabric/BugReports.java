package dev.betterlitematica.fabric;

import com.google.gson.JsonObject;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;

final class BugReports {
    private static BugReportClient service;
    private static boolean enteredWorld;
    private BugReports(){}
    static void register(MinecraftClient client,ProjectionController controller){

        service();
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event)->enteredWorld=true);
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Init.Post event)->{
            var mc=client;var screen=event.getScreen();int width=screen.width;
            if(screen instanceof net.minecraft.client.gui.screen.TitleScreen){
                var window=mc.getWindow();var viewport=dev.betterlitematica.core.UiViewport.fit(window.getFramebufferWidth(),window.getFramebufferHeight(),window.getScaledWidth(),window.getScaledHeight(),window.getScaleFactor());
                int w=Math.max(60,(int)Math.round(92*viewport.drawScale())),h=Math.max(14,(int)Math.round(20*viewport.drawScale()));
                event.addListener(new TitleFeedbackButton(width-w-12,12,w,h,()->mc.setScreen(new BugReportScreen(screen,controller))));
            }
        });
    }
    static boolean previousSession(boolean titleScreen){return titleScreen&&!enteredWorld;}
    static synchronized BugReportClient service(){if(service==null){var client=MinecraftClient.getInstance();service=new BugReportClient(client.runDirectory.toPath(),BugReportClient.API,()->client.getSession().getUsername(),java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime());}return service;}
    private static String version(String id){return ModList.get().getModContainerById(id).map(mod->mod.getModInfo().getVersion().toString()).orElse("unknown");}
    static String versionSummary(){return "Minecraft "+version("minecraft")+"  ·  BetterLitematica "+version("betterlitematica");}
    static JsonObject environment(ProjectionController controller){
        var result=new JsonObject();result.addProperty("mod_version",BugReportClient.bounded(version("betterlitematica"),80));
        result.addProperty("minecraft_version",BugReportClient.bounded(version("minecraft"),40));
        result.addProperty("loader","forge");result.addProperty("loader_version",BugReportClient.bounded(version("forge"),80));
        result.addProperty("java_version",BugReportClient.bounded(System.getProperty("java.version","unknown"),120));
        result.addProperty("os",BugReportClient.bounded(System.getProperty("os.name","unknown")+" "+System.getProperty("os.version","")+" "+System.getProperty("os.arch",""),200));
        var diagnostics=new JsonObject();var settings=controller.options().printer;
        diagnostics.addProperty("printer_state",controller.printer().state().name());
        diagnostics.addProperty("print",settings.print);diagnostics.addProperty("fill",settings.fill);diagnostics.addProperty("drain",settings.fluid);diagnostics.addProperty("bedrock",settings.bedrock);
        diagnostics.addProperty("range",settings.range);diagnostics.addProperty("interval",settings.interval);diagnostics.addProperty("per_tick",settings.perTick);diagnostics.addProperty("cooldown",settings.cooldown);
        diagnostics.addProperty("easy_place",controller.options().easyPlace);diagnostics.addProperty("hold",controller.options().hold);
        result.add("diagnostics",diagnostics);return result;
    }
}
