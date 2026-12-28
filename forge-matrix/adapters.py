"""Adapt the reviewed shared sources only at game/loader API boundaries."""

import json
import re

from matrix import package, port, put, read, root

native = port / "src/main/java" / package


def translate(s):
    for a, b in (
        ("net.minecraft.client.MinecraftClient", "net.minecraft.client.Minecraft"),
        ("MinecraftClient", "Minecraft"),
        ("net.minecraft.util.Identifier", "net.minecraft.resources.Identifier"),
        ("Identifier.of(", "Identifier.fromNamespaceAndPath("),
        ("new Identifier(", "Identifier.fromNamespaceAndPath("),
        ("net.minecraft.item.ItemPlacementContext", "net.minecraft.world.item.context.BlockPlaceContext"),
        ("ItemPlacementContext", "BlockPlaceContext"),
        ("net.minecraft.item.", "net.minecraft.world.item."),
        ("net.minecraft.registry.Registries", "net.minecraft.core.registries.BuiltInRegistries"),
        ("Registries.ITEM.getRawId", "BuiltInRegistries.ITEM.getId"),
        ("net.minecraft.util.Hand", "net.minecraft.world.InteractionHand"),
        ("Hand hand", "InteractionHand hand"),
        ("Hand.MAIN_HAND", "InteractionHand.MAIN_HAND"),
        (
            "net.minecraft.server.network.ServerPlayNetworkHandler",
            "net.minecraft.server.network.ServerGamePacketListenerImpl",
        ),
        ("ServerPlayNetworkHandler", "ServerGamePacketListenerImpl"),
        ("net.minecraft.server.network.ServerPlayerEntity", "net.minecraft.server.level.ServerPlayer"),
        ("ServerPlayerEntity", "ServerPlayer"),
        ("net.minecraft.util.hit.BlockHitResult", "net.minecraft.world.phys.BlockHitResult"),
        ("PacketByteBuf", "FriendlyByteBuf"),
        ("getNetworkHandler()", "getConnection()"),
        ("getUuid()", "getUUID()"),
        ("getPlayerManager()", "getPlayerList()"),
        ("player.getWorld()", "player.level()"),
        (".getRegistryKey().getValue()", ".dimension().identifier()"),
        (".networkHandler", ".connection"),
        ("context.getBlockPos()", "context.getClickedPos()"),
        ("getGameProfile().getName()", "getGameProfile().name()"),
        ("readString(", "readUtf("),
        ("writeString(", "writeUtf("),
        ("readUuid()", "readUUID()"),
        ("writeUuid(", "writeUUID("),
        ("connection.isOpen()", "connection.isConnected()"),
        ("connection.isLocal()", "connection.isMemoryConnection()"),
    ):
        s = s.replace(a, b)
    return s


def networking(t, emit):
    api = t.major

    def source(name):
        return read(native / (name + ".java"))

    server = source("team/CrewServer")
    check = source("team/PlacementCheck")
    transport = source("fabric/CrewTransport")
    channels = source("fabric/ForgeChannels")
    buffers = source("team/ForgeBuffers")
    packets = read(root / "fabric-1.20.1/src/main/java" / package / "team/CrewPackets.java")
    packets = packets.replace("import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;", "").replace(
        "PacketByteBufs.create()", "ForgeBuffers.create()"
    )
    if api <= 41:
        channels = (
            channels[: channels.index("        var list=")]
            + "        return false;\n"
            + channels[channels.index("    }\n    static void send") :]
        )
    if api < 41:
        server = server.replace("event.getEntity()", "event.getPlayer()")
    if api < 44:
        check = check.replace(
            "net.minecraft.registry.Registries", "net.minecraft.util.registry.Registry"
        ).replace("Registries.ITEM", "Registry.ITEM")
    if api >= 48:
        server = server.replace("import net.minecraftforge.network.event.EventNetworkChannel;", "")
        server = server.replace(
            'NetworkRegistry.newEventChannel(name,()->"1", NetworkRegistry.acceptMissingOr("1"),NetworkRegistry.acceptMissingOr("1"))',
            "ChannelBuilder.named(name).networkProtocolVersion(2).optional().eventNetworkChannel()",
        )
        server = server.replace(
            "ctx.getPacketDispatcher().sendPacket(CrewPackets.RESPONSE,CrewPackets.response(session,reply));",
            "RESPONSE.send(CrewPackets.response(session,reply),ctx.getConnection());",
        )

        def modern(s):
            return (
                re.sub(
                    r"(?:net\.minecraftforge\.network\.)?NetworkEvent\.(Client|Server)CustomPayloadEvent",
                    "net.minecraftforge.event.network.CustomPayloadEvent",
                    s,
                )
                .replace("event.getSource().get()", "event.getSource()")
                .replace("ctx.getNetworkManager()", "ctx.getConnection()")
                .replace("ctx.getDirection()!=NetworkDirection.PLAY_TO_SERVER", "!ctx.isServerSide()")
                .replace(
                    "ctx.getDirection()!=net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER",
                    "!ctx.isServerSide()",
                )
                .replace(
                    "ctx.getDirection()!=net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT",
                    "!ctx.isClientSide()",
                )
            )

        server, check, transport = map(modern, (server, check, transport))
        channels = channels.replace(
            "import net.minecraft.network.packet.c2s.play.CustomPayloadC2SPacket;", ""
        )
        channels = (
            channels[: channels.index("        var remote=")]
            + """        return NetworkContext.get(connection).getRemoteChannels().contains(name);
    }
    static void send(Identifier name,PacketByteBuf data){
        var handler=MinecraftClient.getInstance().getNetworkHandler();
        if(handler==null)return;
        if(name.equals(CrewPackets.REQUEST))CrewServer.REQUEST.send(data,handler.getConnection());
        else if(name.equals(PlacementCheck.CHANNEL))CrewServer.PLACEMENT.send(data,handler.getConnection());
        else LegacyPayloads.send(name,data);
    }
}
"""
        )
        if api < 50:
            channels = channels.replace(
                "else LegacyPayloads.send(name,data);",
                "else handler.getConnection().send(net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER.buildPacket(data,name).getThis());",
            )
    if api >= 51:
        packets = packets.replace("new Identifier(", "Identifier.of(")
        check = check.replace("new Identifier(", "Identifier.of(")
    if api >= 56:
        server = server.replace("import net.minecraftforge.common.MinecraftForge;", "")
        for cls in ["PlayerEvent.PlayerLoggedOutEvent", "ServerStoppedEvent"]:
            server = server.replace(
                "MinecraftForge.EVENT_BUS.addListener((" + cls, cls + ".BUS.addListener((" + cls
            )
    if api >= 59 and not t.official:
        server = server.replace("player.getWorld()", "player.getEntityWorld()").replace(
            "getGameProfile().getName()", "getGameProfile().name()"
        )
        check = check.replace("player.getWorld()", "player.getEntityWorld()")
    if api >= 59:
        server = server.replace(
            "player.getServer()==null||player.getServer().getPlayerManager()",
            "player.networkHandler==null||player.networkHandler.player!=player||player.getEntityWorld().getServer().getPlayerManager()",
        )
    if t.official:
        server = server.replace("player.getEntityWorld().getServer()", "player.level().getServer()")
    for name, body in [
        ("team/CrewServer", server),
        ("team/PlacementCheck", check),
        ("team/CrewPackets", packets),
        ("team/ForgeBuffers", buffers),
        ("fabric/CrewTransport", transport),
        ("fabric/ForgeChannels", channels),
    ]:
        emit(name, translate(body) if t.official else body)


def common(t, s):
    s = s.replace(
        "net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext",
        "dev.betterlitematica.fabric.WorldRenderContext",
    )
    s = s.replace(
        "net.fabricmc.loader.api.FabricLoader", "dev.betterlitematica.fabric.ForgePlatform"
    ).replace("FabricLoader.getInstance()", "ForgePlatform.getInstance()")
    s = s.replace(
        "net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register",
        "ForgePlatform.serverTick",
    )
    s = s.replace(
        "net.fabricmc.fabric.api.networking.v1.PacketByteBufs", "dev.betterlitematica.team.ForgeBuffers"
    ).replace("PacketByteBufs.create()", "ForgeBuffers.create()")
    s = s.replace(
        "net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking",
        "dev.betterlitematica.fabric.ForgeChannels",
    ).replace("ClientPlayNetworking.", "ForgeChannels.")
    s = s.replace(
        "dev.betterlitematica.team.CrewPackets.wrap(dev.betterlitematica.team.PlacementCheck.CHANNEL,buf));",
        "dev.betterlitematica.team.PlacementCheck.CHANNEL,buf);",
    )
    s = s.replace(
        "connection.sendPacket(dev.betterlitematica.fabric.ForgeChannels.createC2SPacket(CARPET,reply));",
        "ForgeChannels.send(CARPET,reply);",
    )
    return s


def legacy(t, s):
    s = (
        s[: s.index("    static void initialize()")]
        + """    static void initialize(){}
    static void send(Identifier channel,PacketByteBuf data){
        var handler=MinecraftClient.getInstance().getNetworkHandler();
        if(handler==null){data.release();throw new IllegalStateException("未连接服务器");}
        var payload=net.minecraftforge.network.ForgePayload.create(channel,data);
        handler.sendPacket(new net.minecraft.network.packet.c2s.common.CustomPayloadC2SPacket(payload));
    }
    static byte[] copy(net.minecraft.client.network.ClientPlayNetworkHandler connection,CustomPayload payload){
        if(!(payload instanceof net.minecraftforge.network.ForgePayload raw)||raw.data()==null||raw.data().readableBytes()>LIMIT)return null;
        return io.netty.buffer.ByteBufUtil.getBytes(raw.data());
    }
}
"""
    )
    if not t.official:
        s = s.replace("Id<Raw> type,byte[]", "Id<Raw> channel,byte[]").replace(
            "getId(){return type;}", "getId(){return channel;}"
        )
    if t.official:
        s = translate(s).replace(
            "net.minecraft.network.packet.c2s.common.CustomPayloadC2SPacket",
            "net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket",
        )
        s = s.replace("handler.sendPacket(", "handler.send(").replace(
            "net.minecraft.client.network.ClientPlayNetworkHandler",
            "net.minecraft.client.multiplayer.ClientPacketListener",
        )
        s = s.replace("connection,CustomPayload payload", "connection,CustomPacketPayload payload")
    return re.sub(r"import net\.fabricmc\.fabric\..+?;\n", "", s)


def terrain(t, name, body):
    """Adapt the Forge task and dispatcher constructors for each supported line."""
    if name in ("fabric/mixin/TerrainDataPublishMixin", "fabric/mixin/TerrainSortUploadMixin") and t.major <= 50:
        # Through 1.20.6 Forge adds a ChunkPos overload to both task types.
        # The overload may be invoked directly or via the vanilla constructor.
        site = '@Inject(method="<init>",at=@At("RETURN"))'
        capture = "betterlitematica$stamp=((TerrainSectionOwner)"
        if body.count(site) != 1 or body.count(capture) != 1:
            raise ValueError(f"{t.game}: unexpected task constructor in {name}")
        return body.replace(site, '@Inject(method="<init>*",at=@At("RETURN"),require=2)').replace(
            capture, "if(betterlitematica$stamp==null)" + capture
        )
    if name == "fabric/mixin/TerrainUploadQueueMixin" and t.major <= 48:
        # Only the full constructor creates queues. Match by invocation rather
        # than the vanilla constructor signature, which is just a delegate.
        site = 'method="<init>",at=@At(value="INVOKE",'
        if body.count(site) != 2:
            raise ValueError(f"{t.game}: unexpected worker or builder count hook in {name}")
        return body.replace(site, 'method="<init>*",at=@At(value="INVOKE",')
    return body


def generate(t):
    import callbacks
    import world

    inputs = t.sources / package
    output = t.output / package
    injects = []

    def src(name):
        return read(inputs / ("fabric/" + name + ".java"))

    def emit(name, body):
        if "net.fabricmc." in body:
            raise ValueError(name + ": " + next(l for l in body.splitlines() if "net.fabricmc." in l))
        put(output / (name + ".java"), body)

    def inject(name, body):
        emit("fabric/mixin/" + name, body.replace("class MIXIN", "class " + name))
        injects.append(name)

    original = t.game == "1.20.1"
    for file in inputs.rglob("*.java"):
        rel = file.relative_to(inputs)
        name = rel.with_suffix("").as_posix()
        if original and (native / rel).exists():
            emit(name, read(native / rel))
            continue
        if not original and name in [
            "team/CrewServer",
            "team/PlacementCheck",
            "team/CrewPackets",
            "fabric/CrewTransport",
        ]:
            continue
        s = read(file)
        if not original:
            if name.startswith("fabric/mixin/Terrain"):
                s = terrain(t, name, s)
            if name == "fabric/BetterLitematicaClient":
                s = callbacks.client(t, s)
            if name == "fabric/BugReports":
                s = callbacks.feedback(t, s)
            if name == "fabric/PasteChunks" and t.official:
                s = re.sub(
                    r"    static void initialize\(\).*?\n",
                    "",
                    s.replace("private static final TicketType TICKET", "static final TicketType TICKET"),
                )
            if name == "fabric/LegacyPayloads":
                s = legacy(t, s)
            if name == "fabric/ProjectionFrame" or name == "fabric/ProjectionRenderStage" and t.major < 59:
                continue
            if name == "fabric/ProjectionShaders" and "CoreShaderRegistrationCallback" in s:
                body = read(native / "fabric/ProjectionShaders.java")
                s = (
                    s[: s.index("static void register()")].replace(
                        "import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;",
                        "import net.minecraftforge.client.event.RegisterShadersEvent;",
                    )
                    + "static void register(){}\n static void register(RegisterShadersEvent"
                    + body.split("static void register(RegisterShadersEvent")[1]
                )
                s = s.replace(
                    'new ShaderProgram(resources,"betterlitematica:',
                    'new ShaderProgram(resources,"betterlitematica:',
                )
                if t.major <= 43:
                    s = s.replace("new ShaderProgram(", "new Shader(").replace(
                        "event.getResourceProvider()", "event.getResourceManager()"
                    )
                emit(
                    "fabric/ForgeShaders",
                    """package dev.betterlitematica.fabric;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
@Mod.EventBusSubscriber(modid="betterlitematica",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class ForgeShaders {
    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void register(net.minecraftforge.client.event.RegisterShadersEvent event){ProjectionShaders.register(event);}
}
""",
                )
            if name == "fabric/OptionalMixins":
                s = s.replace(
                    "public void onLoad(String mixinPackage){",
                    "public void onLoad(String mixinPackage){\n        com.llamalad7.mixinextras.MixinExtrasBootstrap.init();",
                )
        if name == "fabric/AccuratePlacement" and t.major in (48, 49):
            s = (
                s.replace(
                    "if(payload instanceof net.fabricmc.fabric.impl.networking.payload.RetainedPayload retained){",
                    "{",
                )
                .replace(
                    "var source=retained.buf();",
                    "var source=new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.buffer(256,1048576));try{payload.write(source);",
                )
                .replace(
                    "MinecraftClient.getInstance().execute(()->readCarpet(connection,bytes));",
                    "MinecraftClient.getInstance().execute(()->readCarpet(connection,bytes));}finally{source.release();}",
                )
            )
        emit(name, common(t, s))
    if original:
        injects.append("ForgeClientCloseMixin")
        for p in native.rglob("*.java"):
            emit(p.relative_to(native).with_suffix("").as_posix(), read(p))
    else:
        networking(t, emit)
        entry = read(native / "fabric/ForgeEntry.java")
        if t.official:
            entry = entry.replace(
                "public ForgeEntry(){",
                """public ForgeEntry(net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext context){
        var tickets=net.minecraftforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.TICKET_TYPE,"betterlitematica");
        tickets.register("paste",()->PasteChunks.TICKET);
        tickets.register(context.getModBusGroup());""",
            )
        emit("fabric/ForgeEntry", entry)
        s = read(native / "fabric/ForgePlatform.java")
        s = (
            s[: s.index("    static void serverTick(")]
            + """    private static Consumer<MinecraftServer> serverTick;
    static void serverTick(Consumer<MinecraftServer> action){serverTick=action;}
    public static void tick(MinecraftServer server){if(serverTick!=null)serverTick.accept(server);}
}
"""
        )
        if t.official:
            s = (
                s.replace("var list=LoadingModList.get();", "")
                .replace("if(list==null)return false;", "")
                .replace("list.getModFileById", "LoadingModList.getModFileById")
            )
        emit(
            "fabric/ForgePlatform",
            s.replace("import net.minecraftforge.common.MinecraftForge;", "").replace(
                "import net.minecraftforge.event.TickEvent;", ""
            ),
        )
        callbacks.lifecycle(t, emit, inject)
        world.rendering(t, src, emit, inject)
    limits = "dev/betterlitematica/io/SchematicReadLimits.java"
    put(t.output / limits, common(t, read(root / "blueprint-io/src/main/java" / limits)))
    mix = json.loads(read(t.resources / "betterlitematica.mixins.json"))
    mix["client"].extend(injects)
    mix["minVersion"] = "0.8.5"
    put(t.work / "betterlitematica.mixins.json", json.dumps(mix, indent=2))
