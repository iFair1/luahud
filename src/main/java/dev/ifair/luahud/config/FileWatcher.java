package dev.ifair.luahud.config;

import dev.ifair.luahud.error.ErrorManager;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class FileWatcher {
    private static final String LUA_EXTENSION = ".lua";
    private static final long SAVE_QUIET_PERIOD_MS = 150;

    private final Set<String> changedProfiles = new LinkedHashSet<>();
    private final AtomicBoolean reloadNeeded = new AtomicBoolean(false);
    private WatchService watchService;
    private Thread watchThread;
    private volatile boolean running = false;

    public void start() {
        stop(); // stop if already running

        try {
            if (Files.notExists(ConfigManager.PROFILES_DIR)) {
                Files.createDirectories(ConfigManager.PROFILES_DIR);
            }

            watchService = FileSystems.getDefault().newWatchService();
            Files.createDirectories(ConfigManager.SYSTEM_DIR);
            Map<WatchKey, Path> directories = new HashMap<>();
            registerTree(ConfigManager.PROFILES_DIR, watchService, directories);
            register(ConfigManager.SYSTEM_DIR, watchService, directories);

            syncExistingFiles();

            running = true;
            WatchService service = watchService;
            watchThread = new Thread(() -> runWatcher(service, directories), "LuaHUD-FileWatcher");
            watchThread.setDaemon(true);
            watchThread.start();

        } catch (IOException e) {
            stop();
            ErrorManager.reportSystem("file watcher", e);
        }
    }

    private static void register(Path directory, WatchService service, Map<WatchKey, Path> directories) throws IOException {
        WatchKey key = directory.register(service, StandardWatchEventKinds.ENTRY_CREATE,
                StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE);
        // Registering a renamed directory can return its existing watch key.
        directories.put(key, directory);
    }

    private static void registerTree(Path root, WatchService service, Map<WatchKey, Path> directories) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attrs) throws IOException {
                try {
                    register(directory, service, directories);
                } catch (NoSuchFileException ignored) {
                    return FileVisitResult.SKIP_SUBTREE;
                } catch (IOException error) {
                    if (directory.equals(ConfigManager.PROFILES_DIR)) throw error;
                    ErrorManager.reportSystem("file watcher", error);
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFileFailed(Path file, IOException error) {
                if (!(error instanceof NoSuchFileException)) ErrorManager.reportSystem("file watcher", error);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void syncExistingFiles() {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(ConfigManager.PROFILES_DIR)) {
            for (Path file : files) {
                reconcileFile(file);
            }
        } catch (IOException e) {
            ErrorManager.reportSystem("profile sync", e);
            return;
        }

        for (ConfigData.ProfileData profile : ConfigManager.getProfiles()) {
            String id = profile.getName();
            if (profileMissing(id, ConfigManager.getProfilePath(id))) {
                ConfigManager.removeProfile(id);
            }
        }
    }

    private void runWatcher(WatchService service, Map<WatchKey, Path> directories) {
        Set<Path> changedFiles = new LinkedHashSet<>();
        boolean overflow = false;
        try {
            WatchKey key;
            while (running) {
                key = changedFiles.isEmpty() && !overflow
                        ? service.take() : service.poll(SAVE_QUIET_PERIOD_MS, TimeUnit.MILLISECONDS);
                if (key == null) {
                    Set<String> changed = new LinkedHashSet<>();
                    synchronized (ConfigManager.class) {
                        if (overflow) {
                            registerTree(ConfigManager.PROFILES_DIR, service, directories);
                            syncExistingFiles();
                            ConfigManager.getProfiles().forEach(profile -> changed.add(profile.getName()));
                            changed.addAll(ConfigManager.getSystemScripts());
                        }
                        for (Path file : changedFiles) {
                            if (file.getParent().equals(ConfigManager.SYSTEM_DIR)) {
                                String name = file.getFileName().toString();
                                changed.add(new ProfileId(ProfileId.Kind.SYSTEM, name.substring(0, name.length() - LUA_EXTENSION.length())).key());
                            } else {
                                String id = reconcileFile(file);
                                if (id != null) changed.add(id);
                            }
                        }
                        for (ConfigData.ProfileData profile : ConfigManager.getProfiles()) {
                            String id = profile.getName();
                            Path file = ConfigManager.getProfilePath(id);
                            if (changedFiles.contains(file) && !changed.contains(id)) {
                                if (profileMissing(id, file)) ConfigManager.removeProfile(id);
                                changed.add(id);
                            }
                        }
                        if (overflow || changedFiles.stream().anyMatch(file -> !file.getParent().equals(ConfigManager.SYSTEM_DIR))) {
                            ConfigManager.markProfileFilesChanged();
                        }
                    }
                    if (!changed.isEmpty()) {
                        synchronized (changedProfiles) {
                            changedProfiles.addAll(changed);
                            reloadNeeded.set(true);
                        }
                    }
                    changedFiles.clear();
                    overflow = false;
                    continue;
                }
                Path directory = directories.get(key);
                if (directory == null) continue;
                for (WatchEvent<?> event : key.pollEvents()) {
                    if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                        overflow = true;
                        continue;
                    }

                    Path changedFile = directory.resolve((Path) event.context());
                    if (directory.equals(ConfigManager.SYSTEM_DIR)) {
                        if (changedFile.getFileName().toString().endsWith(LUA_EXTENSION)) changedFiles.add(changedFile);
                    } else {
                        if (event.kind() == StandardWatchEventKinds.ENTRY_CREATE
                                && Files.isDirectory(changedFile, LinkOption.NOFOLLOW_LINKS)) {
                            registerTree(changedFile, service, directories);
                        }
                        Path root = ConfigManager.PROFILES_DIR;
                        changedFiles.add(root.resolve(root.relativize(changedFile).getName(0)));
                    }
                }
                if (!key.reset()) directories.remove(key);
            }
        } catch (ClosedWatchServiceException e) {
            // Here will trigger when the watcher is closed. No problem, just skip
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            ErrorManager.reportSystem("file watcher", e);
        }
    }

    private static boolean profileMissing(String id, Path file) {
        // An incomplete pack or unreadable archive still owns its settings and storage ID.
        if (ConfigManager.isHudPack(id)) return Files.notExists(file, LinkOption.NOFOLLOW_LINKS);
        return !Files.isRegularFile(file);
    }

    private static String reconcileFile(Path file) {
        String id = ConfigManager.profileId(file);
        if (id != null) ConfigManager.addDiscoveredProfile(id);
        return id;
    }

    // This should be called by main thread to see if needsReload
    public boolean consumeReloadSignal() {
        return reloadNeeded.compareAndSet(true, false);
    }

    public Set<String> consumeChangedProfiles() {
        synchronized (changedProfiles) {
            Set<String> result = new LinkedHashSet<>(changedProfiles);
            changedProfiles.clear();
            return result;
        }
    }

    public void stop() {
        running = false;
        if (watchService != null) {
            try {
                watchService.close();
            } catch (IOException ignored) {}
        }
        if (watchThread != null && watchThread.isAlive()) {
            watchThread.interrupt();
        }
    }
}
