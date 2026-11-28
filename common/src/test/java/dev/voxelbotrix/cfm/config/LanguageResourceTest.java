package dev.voxelbotrix.cfm.config;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LanguageResourceTest {
    private static final Pattern TRANSLATION_KEY_PATTERN = Pattern.compile("\"(cfm\\.[a-z0-9_.]+|key\\.cfm\\.[a-z0-9_.]+|key\\.category\\.cfm(?:\\.[a-z0-9_.]+)?)\"");

    @Test
    void enUsJsonIsStrictValidJsonWithoutDuplicateKeysAndCoversAllSourceKeys() throws IOException {
        InputStream stream = getClass().getResourceAsStream("/assets/cfm/lang/en_us.json");
        assertNotNull(stream, "Missing /assets/cfm/lang/en_us.json resource");

        Set<String> seenKeys = new HashSet<>();
        try (JsonReader reader = new JsonReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            reader.setStrictness(Strictness.STRICT);
            reader.beginObject();
            while (reader.hasNext()) {
                String key = reader.nextName();
                assertTrue(seenKeys.add(key), "Duplicate translation key in en_us.json: " + key);
                String value = reader.nextString();
                assertFalse(value.isBlank(), "Blank translation value for key: " + key);
            }
            reader.endObject();
        }

        try (InputStream secondPass = getClass().getResourceAsStream("/assets/cfm/lang/en_us.json")) {
            assertNotNull(secondPass);
            JsonObject parsed = new Gson().fromJson(new InputStreamReader(secondPass, StandardCharsets.UTF_8), JsonObject.class);
            assertNotNull(parsed);
            for (String key : parsed.keySet()) {
                JsonElement element = parsed.get(key);
                assertTrue(element.isJsonPrimitive() && element.getAsJsonPrimitive().isString());
            }
        }

        Path mainJava = Path.of("src", "main", "java");
        if (Files.isDirectory(mainJava)) {
            try (Stream<Path> files = Files.walk(mainJava)) {
                for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                    String content = Files.readString(file, StandardCharsets.UTF_8);
                    Matcher matcher = TRANSLATION_KEY_PATTERN.matcher(content);
                    while (matcher.find()) {
                        String key = matcher.group(1);
                        assertTrue(seenKeys.contains(key), "Missing translation key in en_us.json: " + key + " (from " + file.getFileName() + ")");
                    }
                }
            }
        }
    }
}
