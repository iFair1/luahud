package dev.ifair.luahud.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.zip.ZipFile;

/** Reads the same pack layout from a directory or a ZIP without extracting it. */
public final class HudPack {
    public static final String ENTRYPOINT = "main.lua";
    public static final String MANIFEST = "pack.json";

    private final Path path;
    private final boolean directory;

    HudPack(Path path) throws IOException {
        if (Files.isSymbolicLink(path)) throw new IOException("Hudpack cannot be a symbolic link: " + path);
        this.path = path.toRealPath();
        directory = Files.isDirectory(this.path);
        try (InputStream stream = open(MANIFEST)) {
            if (stream == null) throw new IOException("Hudpack is missing " + MANIFEST);
            JsonElement document = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            JsonElement version = document.isJsonObject() ? document.getAsJsonObject().get("packVersion") : null;
            if (version == null || !version.isJsonPrimitive() || !version.getAsJsonPrimitive().isNumber()
                    || version.getAsBigDecimal().compareTo(BigDecimal.ONE) != 0) {
                throw new IOException("Expected packVersion 1 in " + MANIFEST);
            }
        } catch (JsonParseException | NumberFormatException error) {
            throw new IOException("Invalid hudpack " + MANIFEST, error);
        }
    }

    public InputStream openAsset(String requested) throws IOException {
        for (String component : requested.split("/", -1)) {
            if (component.isEmpty() || component.equals(".") || component.equals("..")) {
                throw new IOException("Invalid hudpack texture path: " + requested);
            }
        }
        return open("assets", requested);
    }

    InputStream open(String requested) throws IOException {
        return open("", requested);
    }

    private InputStream open(String subdirectory, String requested) throws IOException {
        if (requested.isEmpty() || requested.startsWith("/") || requested.indexOf('\\') >= 0
                || requested.indexOf(':') >= 0) return null;
        Path relative = Path.of(requested).normalize();
        if (relative.isAbsolute() || relative.startsWith("..") || relative.toString().isEmpty()) return null;
        if (!directory) {
            String entry = relative.toString().replace(File.separatorChar, '/');
            return openZip(subdirectory.isEmpty() ? entry : subdirectory + "/" + entry);
        }
        Path root = path.resolve(subdirectory);
        Path file = root.resolve(relative);
        if (!Files.isRegularFile(file)) return null;
        Path real = file.toRealPath();
        return real.startsWith(root) ? Files.newInputStream(real, LinkOption.NOFOLLOW_LINKS) : null;
    }

    private InputStream openZip(String name) throws IOException {
        ZipFile zip = new ZipFile(path.toFile());
        try {
            var entry = zip.getEntry(name);
            if (entry != null && !entry.isDirectory()) {
                return new FilterInputStream(zip.getInputStream(entry)) {
                    @Override public void close() throws IOException {
                        try {
                            super.close();
                        } finally {
                            zip.close();
                        }
                    }
                };
            }
        } catch (IOException | RuntimeException error) {
            try {
                zip.close();
            } catch (IOException closeError) {
                error.addSuppressed(closeError);
            }
            throw error;
        }
        zip.close();
        return null;
    }
}
