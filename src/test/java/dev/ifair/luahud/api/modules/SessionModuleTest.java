package dev.ifair.luahud.api.modules;

import com.mojang.authlib.GameProfile;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.core.CobaltRuntime;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.ServerList;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtIo;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerMetadata;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.GameMode;
import net.minecraft.world.SaveProperties;
import net.minecraft.world.level.storage.LevelStorage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sun.misc.Unsafe;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionModuleTest {
    @TempDir Path gameDirectory;

    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void listsSavedEntriesAndReadsLiveFieldsForTheConnectedServer() throws Exception {
        MinecraftClient client = allocate(MinecraftClient.class);
        setField(MinecraftClient.class, client, "runDirectory", gameDirectory.toFile());
        Path saves = Files.createDirectory(gameDirectory.resolve("saves"));
        setField(MinecraftClient.class, client, "levelStorage", LevelStorage.create(saves));
        writeWorld(saves, "old-world", "Older World", 100);
        writeWorld(saves, "new-world", "Newer World", 200);

        var savedServers = new ServerList(client);
        savedServers.add(server("First Server", "first.example:25566"), false);
        savedServers.add(server("Second Server", "second.example"), false);
        savedServers.add(server("Direct Connect", "hidden.example"), true);
        savedServers.saveFile();

        var registry = new ApiRegistry(message -> { throw new AssertionError(message); });
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        SessionModule.register(api, client, models, RenderModule.register(registry, models));
        registry.freeze();

        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@field entry (WorldEntry | ServerEntry)?"));
        assertTrue(stub.contains("---@field worlds WorldEntry[]"));
        assertTrue(stub.contains("---@field servers ServerEntry[]"));
        assertTrue(stub.contains("---@field players TabPlayer[]"));
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                assert(lh.session.entry == nil)
                assert(#lh.session.players == 0)
                local worlds = lh.session.worlds
                assert(#worlds == 2 and worlds[1].name == 'Newer World' and worlds[2].name == 'Older World')
                assert(worlds[1].kind == 'world' and worlds[1].icon == nil and worlds[1].ping == nil)
                servers = lh.session.servers
                assert(#servers == 2 and servers[2].name == 'Second Server')
                local first = servers[1]
                assert(first.kind == 'server' and first.name == 'First Server' and first.address == 'first.example:25566')
                assert(first.icon == nil and first.ping == nil and first.playerCount == nil)
                assert(first.maxPlayers == nil and first.motd == nil)
                """, "saved-entries");

        client.world = allocate(ClientWorld.class);
        var activeServer = server("Active Server", "first.example:25566");
        var handler = allocate(ClientPlayNetworkHandler.class);
        setField(ClientCommonNetworkHandler.class, handler, "serverInfo", activeServer);
        client.player = allocate(ClientPlayerEntity.class);
        setField(ClientPlayerEntity.class, client.player, "networkHandler", handler);
        var profile = new GameProfile(UUID.randomUUID(), "LocalPlayer");
        //? if <1.21.9 {
        UUID playerId = profile.getId();
        //?} else {
        /*UUID playerId = profile.id();
        *///?}
        client.player.setUuid(playerId);
        var playerEntry = new PlayerListEntry(profile, false);
        playerEntry.setDisplayName(Text.literal("Tab Name").formatted(Formatting.AQUA));
        var setGameMode = PlayerListEntry.class.getDeclaredMethod("setGameMode", GameMode.class);
        setGameMode.setAccessible(true);
        setGameMode.invoke(playerEntry, GameMode.CREATIVE);
        var setLatency = PlayerListEntry.class.getDeclaredMethod("setLatency", int.class);
        setLatency.setAccessible(true);
        setLatency.invoke(playerEntry, 37);
        var hiddenId = UUID.randomUUID();
        var hiddenEntry = new PlayerListEntry(new GameProfile(hiddenId, "HiddenPlayer"), false);
        setField(ClientPlayNetworkHandler.class, handler, "playerListEntries", Map.of(playerId, playerEntry, hiddenId, hiddenEntry));
        setField(ClientPlayNetworkHandler.class, handler, "listedPlayerListEntries", Set.of(playerEntry));
        activeServer.setStatus(ServerInfo.Status.UNREACHABLE);
        activeServer.label = Text.literal("Can't connect to server");

        runtime.execute("""
                current = assert(lh.session.entry)
                assert(current.kind == 'server' and current.name == 'Active Server')
                assert(current.address == lh.session.ip and current.name == lh.session.name)
                assert(current.ping == 37 and current.playerCount == 1)
                assert(current.maxPlayers == nil and current.motd == nil)
                assert(servers[1].ping == current.ping and servers[2].ping == nil)
                local listed = lh.session.players
                assert(#listed == 1)
                tabPlayer = listed[1]
                assert(tabPlayer.name:plain() == 'Tab Name' and tabPlayer.username == 'LocalPlayer')
                assert(tabPlayer.name.color == "#55ffff" and tabPlayer.nameText == nil)
                assert(tabPlayer.gamemode == 'creative' and tabPlayer.ping == 37 and tabPlayer.x == nil)
                """, "connected-server");
        runtime.execute("assert(tabPlayer.uuid == '" + playerId + "')", "tab-player-uuid");

        activeServer.players = new ServerMetadata.Players(20, 3, List.of());
        activeServer.label = Text.literal("Welcome").formatted(Formatting.BOLD);
        activeServer.setStatus(ServerInfo.Status.SUCCESSFUL);
        setLatency.invoke(playerEntry, 61);
        playerEntry.setDisplayName(null);
        var scoreboard = new Scoreboard();
        var team = scoreboard.addTeam("test");
        team.setPrefix(Text.literal("[Test] "));
        scoreboard.addScoreHolderToTeam("LocalPlayer", team);
        setField(ClientPlayNetworkHandler.class, handler, "scoreboard", scoreboard);
        runtime.execute("""
                assert(current.maxPlayers == 20 and current.motd:plain() == 'Welcome')
                assert(current.motd.bold and current.motdText == nil)
                assert(current.ping == 61 and current.playerCount == 1)
                assert(tabPlayer.name:plain() == '[Test] LocalPlayer' and tabPlayer.ping == 61)
                """, "updated-server-status");

        var integrated = allocate(IntegratedServer.class);
        var saveProperties = Proxy.newProxyInstance(SaveProperties.class.getClassLoader(),
                new Class<?>[]{SaveProperties.class}, (self, method, arguments) -> "Active World");
        setField(MinecraftServer.class, integrated, "saveProperties", saveProperties);
        setField(MinecraftClient.class, client, "server", integrated);
        client.player = null;
        runtime.execute("""
                local current = assert(lh.session.entry)
                assert(current.kind == 'world' and current.name == 'Active World')
                assert(current.address == nil and current.playerCount == nil)
                assert(#lh.session.players == 0)
                """, "active-world");
    }

    private static ServerInfo server(String name, String address) {
        return new ServerInfo(name, address, ServerInfo.ServerType.OTHER);
    }

    private static void writeWorld(Path saves, String directory, String name, long lastPlayed) throws Exception {
        Path world = Files.createDirectory(saves.resolve(directory));
        var data = NbtHelper.putDataVersion(new NbtCompound());
        data.putInt("version", 19133);
        data.putString("LevelName", name);
        data.putLong("LastPlayed", lastPlayed);
        var root = new NbtCompound();
        root.put("Data", data);
        NbtIo.writeCompressed(root, world.resolve("level.dat"));
    }

    private static void setField(Class<?> owner, Object target, String name, Object value) throws Exception {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }
}
