package dev.voxelbotrix.cfm.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtomicFileStoreTest {
    @TempDir
    Path tempDir;

    @Test
    void writesAtomicallyAndBacksUpPriorValidCopy() throws IOException {
        Path target = tempDir.resolve("config/cfm/actions.json5");

        AtomicFileStore.writeAtomically(target, "{ actions: [] }\n", "cfm-test-1");
        assertEquals("{ actions: [] }\n", Files.readString(target));

        AtomicFileStore.writeAtomically(target, "{ schemaVersion: 1, actions: [] }\n", "cfm-test-2");
        assertEquals("{ schemaVersion: 1, actions: [] }\n", Files.readString(target));

        Path backup = target.resolveSibling("actions.json5.bak");
        assertTrue(Files.exists(backup));
        assertEquals("{ actions: [] }\n", Files.readString(backup));
    }

    @Test
    void refusesBlankContentWithoutCorruptingExistingFile() throws IOException {
        Path target = tempDir.resolve("actions.json5");
        Files.writeString(target, "{ actions: [] }\n");

        assertThrows(IllegalArgumentException.class, () -> AtomicFileStore.writeAtomically(target, "   ", "cfm-test-3"));
        assertEquals("{ actions: [] }\n", Files.readString(target));
    }
}
