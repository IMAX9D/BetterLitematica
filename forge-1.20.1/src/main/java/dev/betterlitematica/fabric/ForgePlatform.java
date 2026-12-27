package dev.betterlitematica.fabric;

import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.LoadingModList;

public final class ForgePlatform {
    private static final ForgePlatform INSTANCE = new ForgePlatform();
    public static ForgePlatform getInstance(){return INSTANCE;}
    Path getGameDir(){return FMLPaths.GAMEDIR.get();}
    public Path getConfigDir(){return FMLPaths.CONFIGDIR.get();}
    boolean isModLoaded(String id){
        var list=LoadingModList.get();
        if(list==null)return false;
        return list.getModFileById(id)!=null || (id.equals("iris")&&list.getModFileById("oculus")!=null)
            || (id.equals("sodium")&&(list.getModFileById("embeddium")!=null||list.getModFileById("rubidium")!=null));
    }
    static void serverTick(Consumer<MinecraftServer> action){
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event)->{
            if(event.phase==TickEvent.Phase.END)action.accept(event.getServer());
        });
    }
}
