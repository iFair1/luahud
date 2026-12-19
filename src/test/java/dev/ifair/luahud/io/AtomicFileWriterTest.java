package dev.ifair.luahud.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AtomicFileWriterTest {
    @TempDir Path directory;

    @Test void createsParentDirectoriesAndReplacesExistingContent() throws IOException {
        Path target = directory.resolve("nested/data.json");
        AtomicFileWriter.write(target, new byte[]{1, 2}, AtomicFileWriter.Atomicity.PREFERRED);
        AtomicFileWriter.write(target, new byte[]{3}, AtomicFileWriter.Atomicity.REQUIRED);
        assertArrayEquals(new byte[]{3}, Files.readAllBytes(target));
    }

    @ParameterizedTest
    @EnumSource(AtomicFileWriter.Atomicity.class)
    void failedMoveLeavesOriginalAndRemovesTemporaryFile(AtomicFileWriter.Atomicity mode) throws IOException {
        Path target = Files.createDirectory(directory.resolve("occupied"));
        Path original = Files.writeString(target.resolve("keep"), "unchanged");
        assertThrows(IOException.class, () -> AtomicFileWriter.write(target, new byte[]{1}, mode));
        assertEquals("unchanged", Files.readString(original));
        try (var files = Files.list(directory)) {
            assertEquals(List.of(target), files.toList());
        }
    }
}
