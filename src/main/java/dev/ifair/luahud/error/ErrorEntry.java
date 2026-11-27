package dev.ifair.luahud.error;

import dev.ifair.luahud.config.ConfigData;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record ErrorEntry(
        long id,
        String group,
        boolean system,
        String phase,
        String message,
        int count,
        long firstSeen,
        long lastSeen
) {
    /** Whether this immutable snapshot represents the first occurrence of the active error. */
    public boolean isNew() {
        return count == 1;
    }

    private static final Pattern LUA_LOCATION = Pattern.compile("^(?:@)?((?:.*[/\\\\])?[^/\\\\:]+\\.lua):(\\d+):\\s?(.*)$");
    private static final Pattern MODULE_LOAD_ERROR = Pattern.compile("^(?:LuaHUD package:\\d+: )?error loading module '");

    public String displayGroup() {
        return system ? group : ConfigData.profileDisplayName(group);
    }

    public String source() {
        if (system) return ErrorManager.SYSTEM_GROUP;
        if (ConfigData.isHudPack(group)) {
            Matcher location = location();
            return location.matches() ? displayGroup() + "/" + location.group(1) : displayGroup();
        }
        return group.toLowerCase(java.util.Locale.ROOT).endsWith(".lua") ? group : group + ".lua";
    }

    public String line() {
        Matcher matcher = location();
        return matcher.matches() ? matcher.group(2) : "—";
    }

    public String displayMessage() {
        int newline = message.indexOf('\n');
        String first = newline < 0 ? message : message.substring(0, newline);
        Matcher matcher = LUA_LOCATION.matcher(first);
        if (!matcher.matches()) return message;

        String rest = newline < 0 ? "" : message.substring(newline);
        return matcher.group(3) + rest;
    }

    public String summary() {
        return displayMessage().replace('\n', ' ').replaceAll("\\s+", " ").trim();
    }

    private Matcher location() {
        Matcher location = LUA_LOCATION.matcher(firstLine());
        if (system || !ConfigData.isHudPack(group)) return location;
        String description = location.matches() ? location.group(3) : firstLine();
        if (MODULE_LOAD_ERROR.matcher(description).find()) {
            int start = message.indexOf('\n') + 1;
            if (start > 0) {
                int end = message.indexOf('\n', start);
                String detail = message.substring(start, end < 0 ? message.length() : end).stripLeading();
                Matcher module = LUA_LOCATION.matcher(detail);
                if (module.matches()) return module;
            }
        }
        return location;
    }

    private String firstLine() {
        int newline = message.indexOf('\n');
        return newline < 0 ? message : message.substring(0, newline);
    }
}
