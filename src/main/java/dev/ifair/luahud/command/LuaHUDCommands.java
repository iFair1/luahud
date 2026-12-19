package dev.ifair.luahud.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.config.ConfigInstaller;
import dev.ifair.luahud.core.Engine;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.gui.GuiUtils;
import dev.ifair.luahud.gui.LuaHUDErrorsScreen;
import dev.ifair.luahud.gui.LuaHUDScreen;
import dev.ifair.luahud.gui.components.HeaderWidget;
import dev.ifair.luahud.render.pipeline.RenderBuffer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

import java.io.IOException;

import static com.mojang.brigadier.arguments.BoolArgumentType.bool;
import static com.mojang.brigadier.arguments.BoolArgumentType.getBool;
import static com.mojang.brigadier.arguments.LongArgumentType.getLong;
import static com.mojang.brigadier.arguments.LongArgumentType.longArg;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static com.mojang.brigadier.arguments.StringArgumentType.string;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public final class LuaHUDCommands {
    private LuaHUDCommands() {
    }

    public static void register(Engine engine, ApiRegistry api) {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> register(dispatcher, engine, api));
    }

    static void register(CommandDispatcher<FabricClientCommandSource> dispatcher, Engine engine, ApiRegistry api) {
        dispatcher.register(
                literal("luahud")
                        .executes(context -> openMenu(context.getSource().getClient()))
                        .then(literal("menu")
                                .executes(context -> openMenu(context.getSource().getClient())))
                        .then(literal("errors")
                                .executes(context -> openErrors(context.getSource().getClient(), null))
                                .then(argument("entry", longArg(1))
                                        .executes(context -> openErrors(context.getSource().getClient(),
                                                getLong(context, "entry")))))
                        .then(literal("reload")
                                .executes(context -> reload(context.getSource(), engine)))
                        .then(literal("trigger")
                                .then(argument("payload", greedyString())
                                        .executes(context -> {
                                            engine.fireEvent("trigger", getString(context, "payload"));
                                            return 1;
                                        })))
                        .then(literal("regenerate")
                                .then(regenerateTarget("stubs", force -> ConfigInstaller.generateStub(api, force) ? 1 : 0))
                                .then(regenerateTarget("examples", ConfigInstaller::generateExamples))
                                .then(regenerateTarget("system", force -> ConfigInstaller.generateSystem(force) ? 1 : 0))
                                .then(regenerateTarget("luarc", force -> ConfigInstaller.generateLuarc(force) ? 1 : 0)))
                        .then(literal("clear")
                                .executes(context -> {
                                    RenderBuffer.clear();
                                    return 1;
                                }))
                        .then(literal("help")
                                .executes(context -> GuiUtils.openInBrowser(HeaderWidget.DOCS_URL)))
                        .then(literal("report")
                                .then(literal("system")
                                        .then(argument("phase", string())
                                                .then(argument("message", greedyString())
                                                        .executes(context -> report(null,
                                                                getString(context, "phase"),
                                                                getString(context, "message"))))))
                                .then(literal("profile")
                                        .then(argument("profile", string())
                                                .then(argument("phase", string())
                                                        .then(argument("message", greedyString())
                                                                .executes(context -> report(
                                                                        getString(context, "profile"),
                                                                        getString(context, "phase"),
                                                                        getString(context, "message"))))))))
        );
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> regenerateTarget(String target,
                                                                                     Regenerator regenerator) {
        return literal(target)
                .executes(context -> regenerate(context.getSource(), target, regenerator, false))
                .then(argument("force", bool())
                        .executes(context -> regenerate(context.getSource(), target, regenerator, getBool(context, "force"))));
    }

    private static int regenerate(FabricClientCommandSource source, String target, Regenerator regenerator, boolean force) {
        try {
            int written = regenerator.generate(force);
            source.sendFeedback(written == 0
                    ? Text.translatable("command.luahud.regenerate.skipped", target)
                    : Text.translatable("command.luahud.regenerate.written", target, written));
            return 1;
        } catch (IOException error) {
            ErrorManager.reportSystem("regenerate " + target, error);
            source.sendError(Text.translatable("command.luahud.regenerate.failed", target));
            return 0;
        }
    }

    @FunctionalInterface
    private interface Regenerator {
        int generate(boolean force) throws IOException;
    }

    private static int openMenu(MinecraftClient client) {
        client.send(() -> client.setScreen(new LuaHUDScreen()));
        return 1;
    }

    private static int openErrors(MinecraftClient client, Long entryId) {
        client.send(() -> client.setScreen(new LuaHUDErrorsScreen(null, entryId)));
        return 1;
    }

    private static int reload(FabricClientCommandSource source, Engine engine) {
        engine.reloadAll();
        if (!engine.isReady()) {
            ErrorManager.reportSystem("engine", "Runtime could not be started.");
            return 0;
        }
        return 1;
    }

    private static int report(String profile, String phase, String message) {
        if (profile == null) {
            ErrorManager.reportSystem(phase, message);
        } else {
            ErrorManager.reportProfile(profile, phase, message);
        }
        return 1;
    }
}
