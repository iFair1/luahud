package dev.ifair.luahud.config;

import dev.ifair.luahud.profile.HudPack;
import dev.ifair.luahud.error.ErrorManager;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Stages profile file changes and rolls them back when the config commit fails. */
final class ProfileFiles {
    private ProfileFiles() {}

    static List<String> systemScripts(Path directory) {
        try (var files = Files.list(directory)) {
            return files.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".lua"))
                    .sorted()
                    .map(name -> name.substring(0, name.length() - 4))
                    .filter(ConfigData::isValidProfileName)
                    .map(name -> new ProfileId(ProfileId.Kind.SYSTEM, name).key())
                    .toList();
        } catch (IOException error) {
            ErrorManager.reportSystem("system scripts", error);
            return List.of();
        }
    }

    static String profileId(Path path) {
        String filename = path.getFileName().toString();
        if (HudPack.hasRequiredFiles(path)) {
            return ConfigData.isValidProfileName(filename) ? new ProfileId(ProfileId.Kind.PACK, filename).key() : null;
        }
        if (!filename.endsWith(".lua") || !Files.isRegularFile(path)) return null;
        String name = filename.substring(0, filename.length() - 4);
        return ConfigData.isValidProfileName(name) ? name : null;
    }

    private static boolean isPackDirectory(Path path) {
        return Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) && Files.isRegularFile(path.resolve(HudPack.MANIFEST));
    }

    static boolean isArchive(Path pack) {
        return !Files.isDirectory(pack, LinkOption.NOFOLLOW_LINKS);
    }

    static void create(Path profileFile, BooleanSupplier commit) {
        try {
            Files.createFile(profileFile);
            if (!commit.getAsBoolean()) {
                Files.deleteIfExists(profileFile);
            }
        } catch (IOException e) {
            ErrorManager.reportSystem("profile create", e);
        }
    }

    static void rename(Path oldFile, Path newFile, BooleanSupplier commit) {
        try {
            Files.move(oldFile, newFile);
            if (!commit.getAsBoolean()) {
                restoreFile(newFile, oldFile, "profile rename");
            }
        } catch (IOException e) {
            ErrorManager.reportSystem("profile rename", e);
        }
    }

    static void delete(Path profileFile, boolean pack, BooleanSupplier commit) {
        Path stagingDirectory = null;
        Path stagedFile = null;
        try {
            if (Files.exists(profileFile, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isRegularFile(profileFile) && !(pack && isPackDirectory(profileFile))) {
                    throw new IOException("Invalid profile file: " + profileFile);
                }
                stagingDirectory = Files.createTempDirectory(profileFile.getParent(), ".luahud-delete-");
                stagedFile = stagingDirectory.resolve("profile");
                Files.move(profileFile, stagedFile);
            }
            if (!commit.getAsBoolean()) {
                if (stagedFile != null) restoreFile(stagedFile, profileFile, "profile delete");
                return;
            }
            if (stagedFile != null) deleteTree(stagedFile);
        } catch (IOException e) {
            ErrorManager.reportSystem("profile delete", e);
        } finally {
            // A failed rollback must retain the staged file for recovery.
            if (stagingDirectory != null && Files.notExists(stagedFile, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Files.deleteIfExists(stagingDirectory);
                } catch (IOException e) {
                    ErrorManager.reportSystem("profile delete cleanup", e);
                }
            }
        }
    }

    private static void deleteTree(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult postVisitDirectory(Path directory, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void restoreFile(Path source, Path target, String component) {
        try {
            Files.move(source, target);
        } catch (IOException e) {
            ErrorManager.reportSystem(component + " rollback", e);
        }
    }
}
