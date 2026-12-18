package dev.ifair.luahud.config;

import java.nio.file.Path;
import java.util.Objects;

/** The serialized identifier stays compatible with existing config files and error groups. */
public record ProfileId(Kind kind, String name) {
    public enum Kind {
        SCRIPT(""), SYSTEM("system/"), PACK("pack/");

        private final String prefix;

        Kind(String prefix) {
            this.prefix = prefix;
        }
    }

    public ProfileId {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(name);
    }

    public static ProfileId parse(String key) {
        Kind kind = key.startsWith(Kind.SYSTEM.prefix) ? Kind.SYSTEM
                : key.startsWith(Kind.PACK.prefix) ? Kind.PACK : Kind.SCRIPT;
        return new ProfileId(kind, key.substring(kind.prefix.length()));
    }

    public static ProfileId script(Path file) {
        String name = file.getFileName().toString();
        if (name.endsWith(".lua")) name = name.substring(0, name.length() - 4);
        return new ProfileId(Kind.SCRIPT, name);
    }

    public String key() {
        return kind.prefix + name;
    }

    Path resolve(Path profiles, Path system) {
        if (!ConfigData.isValidProfileName(name)) throw new IllegalArgumentException("Invalid profile: " + key());
        return switch (kind) {
            case SCRIPT -> profiles.resolve(name + ".lua");
            case SYSTEM -> system.resolve(name + ".lua");
            case PACK -> profiles.resolve(name);
        };
    }
}
