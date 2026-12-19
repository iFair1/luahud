package dev.ifair.luahud.profile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ProfileStorageTest {
    @TempDir Path directory;

    @Test
    void failedWriteLeavesCachedValueUnchangedAndCanBeRetried() throws Exception {
        Path parent = directory.resolve("storage");
        Path file = parent.resolve("profile.json");
        ProfileStorage storage = new ProfileStorage(file);
        assertNull(storage.get("key", null));
        Files.writeString(parent, "blocks directory creation");
        assertThrows(java.io.IOException.class, () -> storage.set("key", "value"));
        assertNull(storage.get("key", null));

        Files.delete(parent);
        storage.set("key", "value");
        assertEquals("value", new ProfileStorage(file).get("key", null));
    }
}
