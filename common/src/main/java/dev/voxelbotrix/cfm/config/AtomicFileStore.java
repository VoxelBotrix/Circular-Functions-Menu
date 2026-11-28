package dev.voxelbotrix.cfm.config;

import dev.voxelbotrix.cfm.logging.CfmLog;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.UUID;

public final class AtomicFileStore {
    private AtomicFileStore() {
    }

    public static void writeAtomically(Path targetFile, String content, String traceId) throws IOException {
        Objects.requireNonNull(targetFile, "targetFile");
        Objects.requireNonNull(content, "content");
        if (content.isBlank()) {
            throw new IllegalArgumentException("Refusing to write empty configuration content");
        }

        Path normalizedTarget = targetFile.toAbsolutePath().normalize();
        Path parent = normalizedTarget.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Path tempFile = normalizedTarget.resolveSibling(
            normalizedTarget.getFileName() + "." + UUID.randomUUID().toString().substring(0, 8) + ".tmp"
        );
        Path backupFile = normalizedTarget.resolveSibling(normalizedTarget.getFileName() + ".bak");

        try {
            Files.writeString(
                tempFile,
                content,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
            );
            if (Files.exists(normalizedTarget)) {
                Files.copy(normalizedTarget, backupFile, StandardCopyOption.REPLACE_EXISTING);
            }
            try {
                Files.move(tempFile, normalizedTarget, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(tempFile, normalizedTarget, StandardCopyOption.REPLACE_EXISTING);
            }
            CfmLog.LOGGER.debug(
                "event=config.file.saved trace_id={} module=config class=AtomicFileStore method=writeAtomically file={} status=success",
                traceId,
                normalizedTarget.getFileName()
            );
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(tempFile);
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }
}
