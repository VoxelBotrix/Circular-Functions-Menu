package dev.voxelbotrix.cfm.fabric;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import dev.voxelbotrix.cfm.action.builtin.UseInventoryItemPayload;
import dev.voxelbotrix.cfm.fabric.compat.YaclCfmSettingsScreen;
import dev.voxelbotrix.cfm.fabric.platform.FabricPlatformServices;
import dev.voxelbotrix.cfm.platform.CfmPlatform;
import dev.voxelbotrix.cfm.platform.PlatformServices;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class CfmFabricRegistrationTest {
    private static final Pattern TRANSLATION_KEY_PATTERN = Pattern.compile("\"(cfm\\.[a-z0-9_.]+|key\\.cfm\\.[a-z0-9_.]+|key\\.category\\.cfm(?:\\.[a-z0-9_.]+)?)\"");

    @AfterEach
    void resetPlatform() {
        CfmPlatform.resetForTesting();
    }

    @SuppressWarnings("unchecked")
    @Test
    void commonEntrypointRegistersNativeFabricPayloadAndReceiverOnce() {
        Logger logger = (Logger) LogManager.getLogger("cfm");
        Level priorLevel = logger.getLevel();
        RecordingAppender appender = new RecordingAppender();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.ALL);
        PayloadTypeRegistry<RegistryFriendlyByteBuf> registry = mock(PayloadTypeRegistry.class);
        try (MockedStatic<PayloadTypeRegistry> payloadRegistry = mockStatic(PayloadTypeRegistry.class);
             MockedStatic<ServerPlayNetworking> serverNetworking = mockStatic(ServerPlayNetworking.class)) {
            payloadRegistry.when(PayloadTypeRegistry::playC2S).thenReturn(registry);

            new CfmFabricMod().onInitialize();

            verify(registry, times(1)).register(
                eq(UseInventoryItemPayload.TYPE),
                eq(UseInventoryItemPayload.STREAM_CODEC)
            );
            serverNetworking.verify(() -> ServerPlayNetworking.registerGlobalReceiver(
                eq(UseInventoryItemPayload.TYPE),
                any()
            ), times(1));
        } finally {
            logger.removeAppender(appender);
            logger.setLevel(priorLevel);
            appender.stop();
        }

        assertTrue(appender.messages.stream().anyMatch(message -> message.matches(
            "event=mod.initialize trace_id=cfm-[0-9a-f-]{12} module=fabric class=CfmFabricMod method=onInitialize status=success"
        )));
    }

    @Test
    void serviceLoaderDiscoversFabricPlatformServicesAndDelegatesNetworking() {
        CfmPlatform.resetForTesting();
        PlatformServices services = CfmPlatform.services();
        assertInstanceOf(FabricPlatformServices.class, services);
        assertEquals("fabric", services.loaderName());

        UseInventoryItemPayload payload = new UseInventoryItemPayload(3, "cfm-fabric-net");
        try (MockedStatic<ClientPlayNetworking> clientNet = mockStatic(ClientPlayNetworking.class)) {
            clientNet.when(() -> ClientPlayNetworking.canSend(UseInventoryItemPayload.TYPE)).thenReturn(true);

            assertTrue(services.canSendUseInventoryItem());
            services.sendUseInventoryItem(payload);

            clientNet.verify(() -> ClientPlayNetworking.send(payload), times(1));
        }
    }

    @Test
    void fabricMetadataUsesStandardizedNamespaceMixinsAndResources() throws IOException {
        assertEquals("yet_another_config_lib_v3", YaclCfmSettingsScreen.MOD_ID);

        try (InputStream resource = getClass().getResourceAsStream("/fabric.mod.json")) {
            assertNotNull(resource);
            String metadata = new String(resource.readAllBytes(), StandardCharsets.UTF_8);

            assertTrue(metadata.contains("\"id\": \"cfm\""));
            assertTrue(metadata.contains("\"name\": \"Circular Functions Menu\""));
            assertTrue(metadata.contains("\"license\": \"PolyForm-Noncommercial-1.0.0\""));
            assertTrue(metadata.contains("\"sources\": \"https://github.com/VoxelBotrix/Circular-Functions-Menu\""));
            assertTrue(metadata.contains("\"issues\": \"https://github.com/VoxelBotrix/Circular-Functions-Menu/issues\""));
            assertTrue(metadata.contains("\"icon\": \"assets/cfm/icon.png\""));
            assertTrue(metadata.contains("\"environment\": \"*\""));
            assertTrue(metadata.contains("dev.voxelbotrix.cfm.fabric.CfmFabricMod"));
            assertTrue(metadata.contains("dev.voxelbotrix.cfm.fabric.CfmFabricClient"));
            assertTrue(metadata.contains("dev.voxelbotrix.cfm.fabric.CfmModMenuIntegration"));
            assertTrue(metadata.contains("\"cfm.mixins.json\""));
            assertTrue(metadata.contains("\"cfm.fabric.mixins.json\""));
            assertFalse(metadata.contains("dev.voxelbotrix.utility"));
            assertFalse(metadata.contains("commonnetworking"));
        }

        try (InputStream commonMixins = getClass().getResourceAsStream("/cfm.mixins.json")) {
            assertNotNull(commonMixins, "Missing /cfm.mixins.json resource");
            String json = new String(commonMixins.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"package\": \"dev.voxelbotrix.cfm.mixin\""));
            assertTrue(json.contains("\"GuiGraphicsAccessor\""));
            assertTrue(json.contains("\"GuiMixin\""));
            assertTrue(json.contains("\"KeyMappingAccessor\""));
            assertTrue(json.contains("\"MouseHandlerMixin\""));
            assertFalse(json.contains("HudRootLayerMixin"));
        }

        try (InputStream fabricMixins = getClass().getResourceAsStream("/cfm.fabric.mixins.json")) {
            assertNotNull(fabricMixins, "Missing /cfm.fabric.mixins.json resource");
            String json = new String(fabricMixins.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"package\": \"dev.voxelbotrix.cfm.fabric.mixin\""));
            assertTrue(json.contains("\"HudRootLayerMixin\""));
        }

        try (InputStream icon = getClass().getResourceAsStream("/assets/cfm/icon.png")) {
            assertNotNull(icon, "Missing /assets/cfm/icon.png resource");
            byte[] header = icon.readNBytes(8);
            assertEquals(8, header.length);
            assertEquals((byte) 0x89, header[0]);
            assertEquals((byte) 0x50, header[1]);
            assertEquals((byte) 0x4E, header[2]);
            assertEquals((byte) 0x47, header[3]);
        }
    }

    @Test
    void fabricSourcesReferenceOnlyDeclaredEnUsTranslationKeys() throws IOException {
        InputStream stream = getClass().getResourceAsStream("/assets/cfm/lang/en_us.json");
        assertNotNull(stream, "Missing /assets/cfm/lang/en_us.json resource");

        Set<String> declaredKeys = new HashSet<>();
        try (JsonReader reader = new JsonReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            reader.setStrictness(Strictness.STRICT);
            reader.beginObject();
            while (reader.hasNext()) {
                declaredKeys.add(reader.nextName());
                reader.nextString();
            }
            reader.endObject();
        }

        Path mainJava = Path.of("src", "main", "java");
        assertTrue(Files.isDirectory(mainJava), "Expected src/main/java in Fabric module");
        int checkedKeys = 0;
        try (Stream<Path> files = Files.walk(mainJava)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String content = Files.readString(file, StandardCharsets.UTF_8);
                Matcher matcher = TRANSLATION_KEY_PATTERN.matcher(content);
                while (matcher.find()) {
                    String key = matcher.group(1);
                    checkedKeys++;
                    assertTrue(
                        declaredKeys.contains(key),
                        "Missing translation key in en_us.json: " + key + " (from " + file.getFileName() + ")"
                    );
                }
            }
        }
        assertTrue(checkedKeys > 0, "Expected translation keys in Fabric compat sources");
    }

    private static final class RecordingAppender extends AbstractAppender {
        private final List<String> messages = new CopyOnWriteArrayList<>();

        private RecordingAppender() {
            super("cfm-test", null, null, false, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            messages.add(event.getMessage().getFormattedMessage());
        }
    }
}
