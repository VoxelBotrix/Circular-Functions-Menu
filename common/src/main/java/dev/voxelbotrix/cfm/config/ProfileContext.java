package dev.voxelbotrix.cfm.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;

public record ProfileContext(ProfileScope scope, String sanitizedId, String displayLabel) {
    private static final ProfileContext GLOBAL = new ProfileContext(ProfileScope.GLOBAL, "global", "Global");

    public ProfileContext {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(sanitizedId, "sanitizedId");
        Objects.requireNonNull(displayLabel, "displayLabel");
    }

    public static ProfileContext global() {
        return GLOBAL;
    }

    public static ProfileContext forServer(String serverName, String serverAddress) {
        String normalizedAddress = serverAddress == null ? "" : serverAddress.trim().toLowerCase(Locale.ROOT);
        String id = "srv-" + shortHash(normalizedAddress);
        String label = serverName == null || serverName.isBlank() ? "Server" : serverName.trim();
        return new ProfileContext(ProfileScope.SERVER, id, label);
    }

    public static ProfileContext forWorld(String worldName, String worldIdentifier) {
        String normalizedWorld = worldIdentifier == null ? "" : worldIdentifier.trim().toLowerCase(Locale.ROOT);
        String slug = sanitizeSlug(worldName);
        String id = (slug.isEmpty() ? "world" : slug) + "-" + shortHash(normalizedWorld);
        String label = worldName == null || worldName.isBlank() ? "World" : worldName.trim();
        return new ProfileContext(ProfileScope.WORLD, id, label);
    }

    private static String sanitizeSlug(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String cleaned = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_");
        cleaned = cleaned.replaceAll("^_+|_+$", "");
        return cleaned.length() > 24 ? cleaned.substring(0, 24) : cleaned;
    }

    private static String shortHash(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes, 0, 8);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }
}
