package dev.betterlitematica.fabric;

import dev.betterlitematica.team.CrewServer;
import net.minecraftforge.fml.common.Mod;

/** The server loads the in-memory coordination channel only. */
@Mod("betterlitematica")
public final class ForgeEntry {
    public ForgeEntry(){
        CrewServer.register();
    }
}
