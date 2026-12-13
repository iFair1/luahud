package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.api.models.ColorType;
import dev.ifair.luahud.api.models.CoreModels;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.ChunkRandom;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.Biome;
//? if >=1.21.11 {
/*import net.minecraft.world.attribute.EnvironmentAttributes;
*///?}

public final class PositionModule {
    private PositionModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models) {
        ModelBuilder<CoreModels.BlockView> block = models.block();
        api.root().namespace("pos", pos -> {
            pos.namespace("biome", biome -> biome
                    .string("id", "Namespaced biome ID", () -> client.world.getBiome(client.player.getBlockPos()).getIdAsString())
                    .string("name", "Localized biome name", () -> biomeName(client))
                    .string("precipitation", "Biome precipitation type", () -> String.valueOf(precipitation(client)))
                    .number("temperature", "Biome temperature",  () -> (double) biome(client).getTemperature())
                    .value("waterColor", ColorType.COLOR, LuaDoc.of("Water color of the biome as an ARGB integer"),
                            () -> ColorType.fromRgb(biome(client).getWaterColor()))
                    .value("skyColor", ColorType.COLOR, LuaDoc.of("Sky color of the biome as an ARGB integer"),
                            () -> ColorType.fromRgb(skyColor(client)))
                    .value("foliageColor", ColorType.COLOR, LuaDoc.of("Foliage color of the biome as an ARGB integer"),
                            () -> ColorType.fromRgb(biome(client).getFoliageColor()))
                    .value("grassColor", ColorType.COLOR, LuaDoc.of("Grass color of the biome as an ARGB integer"),
                            () -> ColorType.fromRgb(biome(client).getGrassColorAt(client.player.getBlockX(), client.player.getBlockZ()))));

            pos.namespace("chunk", chunk -> chunk
                    .bool("slimeChunk", "Whether the chunk is a slime chunk", () -> isSlimeChunk(client))
                    .integer("localX", "In chunk x coordinate", () -> client.player.getBlockX() & 15)
                    .integer("localY", "In chunk y coordinate", () -> client.player.getBlockY() & 15)
                    .integer("localZ", "In chunk z coordinate", () -> client.player.getBlockZ() & 15));

            pos.namespace("light", light -> light
                    .integer("block", "Block light at the player's block (0-15)",
                            () -> client.world.getLightLevel(LightType.BLOCK, client.player.getBlockPos()))
                    .integer("sky", "Sky light at the player's block before ambient darkness (0-15)",
                            () -> client.world.getLightLevel(LightType.SKY, client.player.getBlockPos()))
                    .integer("total", "Combined light at the player's block after ambient darkness (0-15)",
                            () -> client.world.getBaseLightLevel(client.player.getBlockPos(), client.world.getAmbientDarkness())));

            pos.namespace("velocity", velocity -> velocity
                    .number("x", "X velocity in blocks per second", () -> client.player.getVelocity().x * 20)
                    .number("y", "Y velocity in blocks per second", () -> client.player.getVelocity().y * 20)
                    .number("z", "Z velocity in blocks per second", () -> client.player.getVelocity().z * 20)
                    .number("horizontal", "Horizontal speed in blocks per second", () -> client.player.getVelocity().horizontalLength() * 20)
                    .number("total", "Total speed in blocks per second", () -> client.player.getVelocity().length() * 20));

            pos.string("dimension", "Namespaced dimension ID", () -> client.world.getRegistryKey().getValue().toString())
                    .model("highestBlock", block, "Highest block at player coordinates", () -> getHighestBlock(client))
                    .number("x", "X coordinate", () -> client.player.getX())
                    .number("y", "Y coordinate", () -> client.player.getY())
                    .number("z", "Z coordinate", () -> client.player.getZ())
                    .integer("blockX", "X Block Coordinate", () -> client.player.getBlockX())
                    .integer("blockY", "Y Block Coordinate", () -> client.player.getBlockY())
                    .integer("blockZ", "Z Block Coordinate", () -> client.player.getBlockZ());
        });
    }

    private static Biome biome(MinecraftClient client) {
        return client.world.getBiome(client.player.getBlockPos()).value();
    }

    private static Biome.Precipitation precipitation(MinecraftClient client) {
        //? if <1.21.2 {
        return biome(client).getPrecipitation(client.player.getBlockPos());
        //?} else {
        /*return biome(client).getPrecipitation(client.player.getBlockPos(), client.world.getSeaLevel());
        *///?}
    }

    private static int skyColor(MinecraftClient client) {
        //? if <1.21.11 {
        return biome(client).getSkyColor();
        //?} else {
        /*var attribute = EnvironmentAttributes.SKY_COLOR_VISUAL;
        return biome(client).getEnvironmentAttributes().apply(attribute, attribute.getDefaultValue());
        *///?}
    }

    private static String biomeName(MinecraftClient client) {
        return client.world.getBiome(client.player.getBlockPos()).getKey()
                .map(key -> Text.translatable(Util.createTranslationKey("biome", key.getValue())).getString())
                .orElse("");
    }

    private static boolean isSlimeChunk(MinecraftClient client) {
        if (client.getServer() == null) return false;

        ChunkPos pos = client.player.getChunkPos();

        long seed = client.getServer()
                .getSaveProperties()
                .getGeneratorOptions()
                .getSeed();

        return ChunkRandom.getSlimeRandom(
            pos.x,
            pos.z,
            seed,
            987234911L // magic number that is used for slime chunks
        ).nextInt(10) == 0;
    }

    private static CoreModels.BlockView getHighestBlock(MinecraftClient client) {
        BlockPos pos = client.world.getTopPosition(
                Heightmap.Type.WORLD_SURFACE,
                client.player.getBlockPos()
        ).down();

        return new CoreModels.BlockView(client.world, pos);
    }
}
