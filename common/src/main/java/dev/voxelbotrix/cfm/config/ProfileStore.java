package dev.voxelbotrix.cfm.config;

import de.marhali.json5.Json5;
import de.marhali.json5.Json5Element;
import de.marhali.json5.Json5Object;
import de.marhali.json5.Json5Primitive;
import dev.voxelbotrix.cfm.logging.CfmLog;
import dev.voxelbotrix.cfm.logging.TraceIds;
import dev.voxelbotrix.cfm.menu.MenuActivationState;
import dev.voxelbotrix.cfm.menu.MenuLayout;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class ProfileStore {
    public static final String DEFAULT_PROFILE_ID = "default";
    public static final String DEFAULT_PROFILE_NAME = "Default";
    public static final String LOCAL_CUSTOM_PROFILE_NAME = "Custom";

    private static final String PROFILE_LABEL_KEY = "profileLabel";
    private static final String SOURCE_PROFILE_KEY = "sourceProfile";
    private static final String JSON5_SUFFIX = ".json5";
    private static final Pattern SAFE_PROFILE_ID = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    private static final Json5 SETTINGS_JSON5 = Json5.builder(builder -> builder
        .quoteless()
        .quoteSingle()
        .parseComments()
        .prettyPrinting()
        .indentFactor(2)
        .trailingComma()
        .insertFinalNewline()
        .build()
    );

    private final Path cfmConfigDir;
    private final ActionCatalogLoader loader;

    public ProfileStore(Path cfmConfigDir, ActionCatalogLoader loader) {
        this.cfmConfigDir = Objects.requireNonNull(cfmConfigDir, "cfmConfigDir").toAbsolutePath().normalize();
        this.loader = Objects.requireNonNull(loader, "loader");
    }

    public static boolean isLocalCustomProfile(String profileName) {
        return profileName != null && LOCAL_CUSTOM_PROFILE_NAME.equalsIgnoreCase(profileName.trim());
    }

    public Path globalCatalogPath() {
        return cfmConfigDir.resolve("actions.json5");
    }

    public Path settingsPath() {
        return cfmConfigDir.resolve("settings.json5");
    }

    public Path namedProfilesDir() {
        return cfmConfigDir.resolve("profiles");
    }

    public Path profilePath(ProfileContext context) {
        Objects.requireNonNull(context, "context");
        return switch (context.scope()) {
            case GLOBAL -> globalCatalogPath();
            case SERVER -> scopeDirectory(ProfileScope.SERVER).resolve(context.sanitizedId() + JSON5_SUFFIX);
            case WORLD -> scopeDirectory(ProfileScope.WORLD).resolve(context.sanitizedId() + JSON5_SUFFIX);
        };
    }

    public boolean hasContextOverride(ProfileContext context) {
        return context != null && context.scope() != ProfileScope.GLOBAL && Files.exists(profilePath(context));
    }

    public LoadedProfile loadEffectiveCatalog(ProfileContext context) throws IOException {
        if (context != null && context.scope() != ProfileScope.GLOBAL) {
            Path scopedPath = profilePath(context);
            if (Files.exists(scopedPath)) {
                CategoryCatalog catalog = ActionCatalogCodec.parse(Files.readString(scopedPath, StandardCharsets.UTF_8));
                return new LoadedProfile(context.scope(), context.displayLabel(), catalog, true);
            }
        }
        CategoryCatalog globalCatalog = loader.loadCatalog(globalCatalogPath());
        return new LoadedProfile(ProfileScope.GLOBAL, "Global", globalCatalog, false);
    }

    public CategoryCatalog loadScopeCatalog(ProfileScope scope, ProfileContext context) throws IOException {
        if (scope == ProfileScope.GLOBAL) {
            return loader.loadCatalog(globalCatalogPath());
        }
        if (context == null || context.scope() != scope) {
            throw new IllegalArgumentException("Active context does not match requested scope " + scope);
        }
        Path scopedPath = profilePath(context);
        if (Files.exists(scopedPath)) {
            return ActionCatalogCodec.parse(Files.readString(scopedPath, StandardCharsets.UTF_8));
        }
        return loader.loadCatalog(globalCatalogPath());
    }

    public void saveProfile(ProfileScope scope, ProfileContext context, CategoryCatalog catalog, String traceId) throws IOException {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(catalog, "catalog");
        Path target = scope == ProfileScope.GLOBAL
            ? globalCatalogPath()
            : profilePath(requireMatchingContext(scope, context));
        CategoryCatalog prepared = withProfileLabelMetadata(catalog, scope == ProfileScope.GLOBAL ? null : context.displayLabel());
        String serialized = ActionCatalogCodec.serialize(prepared);
        AtomicFileStore.writeAtomically(target, serialized, traceId);
        CfmLog.LOGGER.info(
            "event=config.profile.saved trace_id={} module=config class=ProfileStore method=saveProfile scope={} entry_count={} status=success",
            traceId,
            scope.name().toLowerCase(Locale.ROOT),
            prepared.totalEntryCount()
        );
    }

    public List<NamedProfile> listNamedProfiles() {
        List<NamedProfile> results = new ArrayList<>();
        int defaultCount = 0;
        try {
            defaultCount = loader.loadCatalog(globalCatalogPath()).totalEntryCount();
        } catch (IOException | RuntimeException exception) {
            CfmLog.LOGGER.warn(
                "event=config.profile.list_default_failed trace_id={} module=config class=ProfileStore method=listNamedProfiles outcome=fallback",
                TraceIds.newTraceId(),
                exception
            );
        }
        results.add(new NamedProfile(DEFAULT_PROFILE_ID, DEFAULT_PROFILE_NAME, defaultCount, true));

        List<NamedProfile> custom = new ArrayList<>();
        Path dir = namedProfilesDir();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> files = Files.list(dir)) {
                List<Path> candidates = files
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(JSON5_SUFFIX))
                    .toList();
                for (Path file : candidates) {
                    String fileName = file.getFileName().toString();
                    String profileId = fileName.substring(0, fileName.length() - JSON5_SUFFIX.length());
                    if (!isSafeProfileId(profileId) || DEFAULT_PROFILE_ID.equalsIgnoreCase(profileId)) {
                        continue;
                    }
                    try {
                        CategoryCatalog catalog = ActionCatalogCodec.parse(Files.readString(file, StandardCharsets.UTF_8));
                        String displayName = extractProfileLabel(catalog, profileId);
                        custom.add(new NamedProfile(profileId, displayName, catalog.totalEntryCount(), false));
                    } catch (IOException | RuntimeException exception) {
                        CfmLog.LOGGER.warn(
                            "event=config.profile.list_entry_skipped trace_id={} module=config class=ProfileStore method=listNamedProfiles profile_id={} outcome=skipped",
                            TraceIds.newTraceId(),
                            profileId,
                            exception
                        );
                    }
                }
            } catch (IOException exception) {
                CfmLog.LOGGER.warn(
                    "event=config.profile.list_failed trace_id={} module=config class=ProfileStore method=listNamedProfiles outcome=failure",
                    TraceIds.newTraceId(),
                    exception
                );
            }
        }
        custom.sort(Comparator.comparing(NamedProfile::displayName, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(NamedProfile::id));
        results.addAll(custom);
        return List.copyOf(results);
    }

    public NamedProfile saveNamedProfile(String profileName, CategoryCatalog catalog, String traceId) throws IOException {
        Objects.requireNonNull(catalog, "catalog");
        String trimmed = profileName == null ? "" : profileName.trim();
        if (trimmed.isBlank() || DEFAULT_PROFILE_NAME.equalsIgnoreCase(trimmed)) {
            CategoryCatalog prepared = withProfileLabelMetadata(catalog, null);
            AtomicFileStore.writeAtomically(globalCatalogPath(), ActionCatalogCodec.serialize(prepared), traceId);
            CfmLog.LOGGER.info(
                "event=config.profile.named_saved trace_id={} module=config class=ProfileStore method=saveNamedProfile profile_id=default entry_count={} status=success",
                traceId,
                prepared.totalEntryCount()
            );
            return new NamedProfile(DEFAULT_PROFILE_ID, DEFAULT_PROFILE_NAME, prepared.totalEntryCount(), true);
        }

        Optional<NamedProfile> existing = findNamedProfile(trimmed);
        String profileId = existing.map(NamedProfile::id).orElseGet(() -> allocateProfileId(trimmed));
        Path target = resolveNamedProfilePath(profileId);
        CategoryCatalog prepared = withProfileLabelMetadata(catalog, trimmed);
        AtomicFileStore.writeAtomically(target, ActionCatalogCodec.serialize(prepared), traceId);
        CfmLog.LOGGER.info(
            "event=config.profile.named_saved trace_id={} module=config class=ProfileStore method=saveNamedProfile profile_id={} entry_count={} status=success",
            traceId,
            profileId,
            prepared.totalEntryCount()
        );
        return new NamedProfile(profileId, trimmed, prepared.totalEntryCount(), false);
    }

    public LoadedNamedProfile loadActiveNamedProfile(String activeProfileName) throws IOException {
        String trimmed = activeProfileName == null ? "" : activeProfileName.trim();
        if (trimmed.isBlank() || DEFAULT_PROFILE_NAME.equalsIgnoreCase(trimmed)) {
            CategoryCatalog catalog = loader.loadCatalog(globalCatalogPath());
            return new LoadedNamedProfile(DEFAULT_PROFILE_ID, DEFAULT_PROFILE_NAME, catalog, true);
        }
        Optional<NamedProfile> found = findNamedProfile(trimmed);
        if (found.isPresent()) {
            NamedProfile profile = found.get();
            if (profile.isDefault()) {
                CategoryCatalog catalog = loader.loadCatalog(globalCatalogPath());
                return new LoadedNamedProfile(DEFAULT_PROFILE_ID, DEFAULT_PROFILE_NAME, catalog, true);
            }
            Path path = resolveNamedProfilePath(profile.id());
            if (Files.exists(path)) {
                CategoryCatalog catalog = ActionCatalogCodec.parse(Files.readString(path, StandardCharsets.UTF_8));
                return new LoadedNamedProfile(profile.id(), profile.displayName(), catalog, false);
            }
        }
        CfmLog.LOGGER.warn(
            "event=config.profile.active_missing_fallback trace_id={} module=config class=ProfileStore method=loadActiveNamedProfile outcome=fallback",
            TraceIds.newTraceId()
        );
        CategoryCatalog fallback = loader.loadCatalog(globalCatalogPath());
        return new LoadedNamedProfile(DEFAULT_PROFILE_ID, DEFAULT_PROFILE_NAME, fallback, true);
    }

    public CategoryCatalog loadNamedProfile(String nameOrId) throws IOException {
        String trimmed = nameOrId == null ? "" : nameOrId.trim();
        if (trimmed.isBlank() || DEFAULT_PROFILE_NAME.equalsIgnoreCase(trimmed)) {
            return loader.loadCatalog(globalCatalogPath());
        }
        Optional<NamedProfile> found = findNamedProfile(trimmed);
        if (found.isEmpty()) {
            throw new IOException("Profile not found: " + trimmed);
        }
        NamedProfile profile = found.get();
        if (profile.isDefault()) {
            return loader.loadCatalog(globalCatalogPath());
        }
        Path path = resolveNamedProfilePath(profile.id());
        return ActionCatalogCodec.parse(Files.readString(path, StandardCharsets.UTF_8));
    }

    public LoadedContextProfile loadContextCatalog(ProfileContext context, String globalActiveProfile) throws IOException {
        ProfileContext effectiveContext = context == null ? ProfileContext.global() : context;
        if (effectiveContext.scope() != ProfileScope.GLOBAL) {
            Path scopedPath = profilePath(effectiveContext);
            if (Files.exists(scopedPath)) {
                CategoryCatalog catalog = ActionCatalogCodec.parse(Files.readString(scopedPath, StandardCharsets.UTF_8));
                String sourceName = extractSourceProfile(catalog);
                return new LoadedContextProfile(effectiveContext, sourceName, catalog, true);
            }
            CategoryCatalog defaultCatalog = loader.loadCatalog(globalCatalogPath());
            return new LoadedContextProfile(effectiveContext, DEFAULT_PROFILE_NAME, defaultCatalog, false);
        }
        LoadedNamedProfile globalLoaded = loadActiveNamedProfile(globalActiveProfile);
        return new LoadedContextProfile(ProfileContext.global(), globalLoaded.displayName(), globalLoaded.catalog(), false);
    }

    public LoadedContextProfile saveContextCatalog(
        ProfileContext context,
        String sourceProfileName,
        CategoryCatalog catalog,
        String traceId
    ) throws IOException {
        Objects.requireNonNull(catalog, "catalog");
        ProfileContext effectiveContext = context == null ? ProfileContext.global() : context;
        if (effectiveContext.scope() != ProfileScope.GLOBAL) {
            String scopedSource = normalizeScopedSourceLabel(sourceProfileName);
            Path target = profilePath(effectiveContext);
            CategoryCatalog prepared = withContextMetadata(catalog, effectiveContext.displayLabel(), scopedSource);
            AtomicFileStore.writeAtomically(target, ActionCatalogCodec.serialize(prepared), traceId);
            CfmLog.LOGGER.info(
                "event=config.context.saved trace_id={} module=config class=ProfileStore method=saveContextCatalog scope={} source_profile={} entry_count={} status=success",
                traceId,
                effectiveContext.scope().name().toLowerCase(Locale.ROOT),
                scopedSource,
                prepared.totalEntryCount()
            );
            return new LoadedContextProfile(effectiveContext, scopedSource, prepared, true);
        }
        String normalizedGlobal = normalizeProfileLabel(sourceProfileName);
        NamedProfile saved = saveNamedProfile(normalizedGlobal, catalog, traceId);
        return new LoadedContextProfile(ProfileContext.global(), saved.displayName(), catalog, false);
    }

    public LoadedContextProfile resetContextToDefault(ProfileContext context, String traceId) throws IOException {
        ProfileContext effectiveContext = context == null ? ProfileContext.global() : context;
        if (effectiveContext.scope() != ProfileScope.GLOBAL) {
            deleteContextOverride(effectiveContext, traceId);
        }
        CategoryCatalog defaultCatalog = loader.loadCatalog(globalCatalogPath());
        return new LoadedContextProfile(effectiveContext, DEFAULT_PROFILE_NAME, defaultCatalog, false);
    }

    public LoadedContextProfile applyNamedProfileToContext(
        ProfileContext context,
        String profileName,
        String traceId
    ) throws IOException {
        ProfileContext effectiveContext = context == null ? ProfileContext.global() : context;
        LoadedNamedProfile loaded = loadActiveNamedProfile(profileName);
        if (effectiveContext.scope() != ProfileScope.GLOBAL) {
            if (loaded.isDefault()) {
                return resetContextToDefault(effectiveContext, traceId);
            }
            return saveContextCatalog(effectiveContext, loaded.displayName(), loaded.catalog(), traceId);
        }
        return new LoadedContextProfile(ProfileContext.global(), loaded.displayName(), loaded.catalog(), false);
    }

    public boolean deleteNamedProfile(String nameOrId, String traceId) throws IOException {
        String trimmed = nameOrId == null ? "" : nameOrId.trim();
        if (trimmed.isBlank() || DEFAULT_PROFILE_NAME.equalsIgnoreCase(trimmed)) {
            return false;
        }
        Optional<NamedProfile> found = findNamedProfile(trimmed);
        if (found.isEmpty() || found.get().isDefault()) {
            return false;
        }
        String profileId = found.get().id();
        Path target = resolveNamedProfilePath(profileId);
        boolean deleted = Files.deleteIfExists(target);
        if (deleted) {
            CfmLog.LOGGER.info(
                "event=config.profile.named_deleted trace_id={} module=config class=ProfileStore method=deleteNamedProfile profile_id={} status=success",
                traceId,
                profileId
            );
        }
        return deleted;
    }

    public List<SavedProfileSummary> listSavedProfiles(ProfileScope scope) {
        Objects.requireNonNull(scope, "scope");
        if (scope == ProfileScope.GLOBAL) {
            try {
                CategoryCatalog globalCatalog = loader.loadCatalog(globalCatalogPath());
                return List.of(new SavedProfileSummary(
                    ProfileScope.GLOBAL,
                    ProfileContext.global().sanitizedId(),
                    "Global",
                    globalCatalog.totalEntryCount()
                ));
            } catch (IOException | RuntimeException exception) {
                CfmLog.LOGGER.warn(
                    "event=config.profile.list_failed trace_id={} module=config class=ProfileStore method=listSavedProfiles scope=global outcome=fallback",
                    TraceIds.newTraceId(),
                    exception
                );
                return List.of(new SavedProfileSummary(ProfileScope.GLOBAL, ProfileContext.global().sanitizedId(), "Global", 0));
            }
        }

        Path dir = scopeDirectory(scope);
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<SavedProfileSummary> results = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            List<Path> candidates = files
                .filter(Files::isRegularFile)
                .filter(path -> path.getFileName().toString().endsWith(JSON5_SUFFIX))
                .toList();
            for (Path file : candidates) {
                String fileName = file.getFileName().toString();
                String profileId = fileName.substring(0, fileName.length() - JSON5_SUFFIX.length());
                if (!isSafeProfileId(profileId)) {
                    continue;
                }
                try {
                    CategoryCatalog catalog = ActionCatalogCodec.parse(Files.readString(file, StandardCharsets.UTF_8));
                    String label = extractProfileLabel(catalog, profileId);
                    results.add(new SavedProfileSummary(scope, profileId, label, catalog.totalEntryCount()));
                } catch (IOException | RuntimeException exception) {
                    CfmLog.LOGGER.warn(
                        "event=config.profile.list_entry_skipped trace_id={} module=config class=ProfileStore method=listSavedProfiles scope={} profile_id={} outcome=skipped",
                        TraceIds.newTraceId(),
                        scope.name().toLowerCase(Locale.ROOT),
                        profileId,
                        exception
                    );
                }
            }
        } catch (IOException exception) {
            CfmLog.LOGGER.warn(
                "event=config.profile.list_failed trace_id={} module=config class=ProfileStore method=listSavedProfiles scope={} outcome=failure",
                TraceIds.newTraceId(),
                scope.name().toLowerCase(Locale.ROOT),
                exception
            );
            return List.of();
        }
        results.sort(Comparator.comparing(SavedProfileSummary::displayLabel, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(SavedProfileSummary::profileId));
        return List.copyOf(results);
    }

    public CategoryCatalog loadSavedProfileById(ProfileScope scope, String profileId) throws IOException {
        Objects.requireNonNull(scope, "scope");
        if (scope == ProfileScope.GLOBAL) {
            return loader.loadCatalog(globalCatalogPath());
        }
        Path target = resolveSavedProfilePath(scope, profileId);
        if (!Files.exists(target)) {
            throw new IOException("Saved profile not found for scope " + scope + ": " + profileId);
        }
        return ActionCatalogCodec.parse(Files.readString(target, StandardCharsets.UTF_8));
    }

    public boolean deleteSavedProfileById(ProfileScope scope, String profileId, String traceId) throws IOException {
        Objects.requireNonNull(scope, "scope");
        if (scope == ProfileScope.GLOBAL) {
            return false;
        }
        Path target = resolveSavedProfilePath(scope, profileId);
        boolean deleted = Files.deleteIfExists(target);
        if (deleted) {
            CfmLog.LOGGER.info(
                "event=config.profile.saved_deleted trace_id={} module=config class=ProfileStore method=deleteSavedProfileById scope={} profile_id={} status=success",
                traceId,
                scope.name().toLowerCase(Locale.ROOT),
                profileId
            );
        }
        return deleted;
    }

    public boolean deleteContextOverride(ProfileContext context, String traceId) throws IOException {
        if (context == null || context.scope() == ProfileScope.GLOBAL) {
            return false;
        }
        boolean deleted = Files.deleteIfExists(profilePath(context));
        if (deleted) {
            CfmLog.LOGGER.info(
                "event=config.profile.override_deleted trace_id={} module=config class=ProfileStore method=deleteContextOverride scope={} status=success",
                traceId,
                context.scope().name().toLowerCase(Locale.ROOT)
            );
        }
        return deleted;
    }

    public CfmSettings loadSettings() {
        Path path = settingsPath();
        if (!Files.exists(path)) {
            return CfmSettings.DEFAULT;
        }
        try {
            Json5Element root = SETTINGS_JSON5.parse(Files.readString(path, StandardCharsets.UTF_8));
            if (root == null || !root.isJson5Object()) {
                return CfmSettings.DEFAULT;
            }
            Json5Object object = root.getAsJson5Object();
            MenuLayout.Side side = MenuLayout.Side.LEFT;
            Json5Element sideElement = object.get("side");
            if (sideElement != null && sideElement.isJson5Primitive() && sideElement.getAsJson5Primitive().isString()) {
                String rawSide = sideElement.getAsJson5Primitive().getAsString().trim().toUpperCase(Locale.ROOT);
                if ("RIGHT".equals(rawSide)) {
                    side = MenuLayout.Side.RIGHT;
                } else if ("CENTER".equals(rawSide)) {
                    side = MenuLayout.Side.CENTER;
                }
            }
            boolean showFeedback = true;
            Json5Element feedbackElement = object.get("showActionFeedback");
            if (feedbackElement != null && feedbackElement.isJson5Primitive() && feedbackElement.getAsJson5Primitive().isBoolean()) {
                showFeedback = feedbackElement.getAsJson5Primitive().getAsBoolean();
            }
            MenuActivationState.Mode activationMode = MenuActivationState.Mode.TOGGLE;
            Json5Element modeElement = object.get("activationMode");
            if (modeElement != null && modeElement.isJson5Primitive() && modeElement.getAsJson5Primitive().isString()) {
                String rawMode = modeElement.getAsJson5Primitive().getAsString().trim().toUpperCase(Locale.ROOT);
                if ("HOLD".equals(rawMode)) {
                    activationMode = MenuActivationState.Mode.HOLD;
                }
            }
            boolean hideModHuds = true;
            Json5Element hideModHudsElement = object.get("hideModHuds");
            if (hideModHudsElement != null && hideModHudsElement.isJson5Primitive() && hideModHudsElement.getAsJson5Primitive().isBoolean()) {
                hideModHuds = hideModHudsElement.getAsJson5Primitive().getAsBoolean();
            }
            String activeProfile = DEFAULT_PROFILE_NAME;
            Json5Element activeProfileElement = object.get("activeProfile");
            if (activeProfileElement != null && activeProfileElement.isJson5Primitive() && activeProfileElement.getAsJson5Primitive().isString()) {
                String parsed = activeProfileElement.getAsJson5Primitive().getAsString().trim();
                if (!parsed.isBlank() && !isLocalCustomProfile(parsed)) {
                    activeProfile = parsed;
                }
            }
            return new CfmSettings(side, showFeedback, activationMode, hideModHuds, activeProfile);
        } catch (IOException | RuntimeException exception) {
            String traceId = TraceIds.newTraceId();
            CfmLog.LOGGER.warn(
                "event=config.settings.load_fallback trace_id={} module=config class=ProfileStore method=loadSettings error_code=CFM_SETTINGS_INVALID outcome=fallback",
                traceId,
                exception
            );
            return CfmSettings.DEFAULT;
        }
    }

    public void saveSettings(CfmSettings settings, String traceId) throws IOException {
        Objects.requireNonNull(settings, "settings");
        Json5Object object = new Json5Object();
        object.addProperty("side", settings.side().name().toLowerCase(Locale.ROOT));
        object.addProperty("showActionFeedback", settings.showActionFeedback());
        object.addProperty("activationMode", settings.activationMode().name().toLowerCase(Locale.ROOT));
        object.addProperty("hideModHuds", settings.hideModHuds());
        object.addProperty("activeProfile", settings.activeProfile());
        AtomicFileStore.writeAtomically(settingsPath(), SETTINGS_JSON5.serialize(object), traceId);
    }

    private Optional<NamedProfile> findNamedProfile(String nameOrId) {
        String trimmed = nameOrId == null ? "" : nameOrId.trim();
        if (trimmed.isBlank()) {
            return Optional.empty();
        }
        for (NamedProfile profile : listNamedProfiles()) {
            if (profile.displayName().equalsIgnoreCase(trimmed) || profile.id().equalsIgnoreCase(trimmed)) {
                return Optional.of(profile);
            }
        }
        return Optional.empty();
    }

    private String allocateProfileId(String displayName) {
        String slug = displayName.toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9_-]+", "_")
            .replaceAll("^_+|_+$", "");
        if (slug.length() > 36) {
            slug = slug.substring(0, 36);
        }
        String baseId = slug.isBlank() || DEFAULT_PROFILE_ID.equals(slug)
            ? "profile-" + shortHash(displayName.toLowerCase(Locale.ROOT))
            : slug;
        if (!Files.exists(resolveNamedProfilePath(baseId))) {
            return baseId;
        }
        return baseId + "-" + shortHash(displayName);
    }

    private Path resolveNamedProfilePath(String profileId) {
        if (!isSafeProfileId(profileId)) {
            throw new IllegalArgumentException("Invalid profile identifier");
        }
        Path dir = namedProfilesDir().toAbsolutePath().normalize();
        Path resolved = dir.resolve(profileId + JSON5_SUFFIX).normalize();
        if (!resolved.startsWith(dir)) {
            throw new IllegalArgumentException("Profile path escapes profiles directory");
        }
        return resolved;
    }

    private Path scopeDirectory(ProfileScope scope) {
        return switch (scope) {
            case GLOBAL -> cfmConfigDir;
            case SERVER -> cfmConfigDir.resolve("profiles").resolve("servers");
            case WORLD -> cfmConfigDir.resolve("profiles").resolve("worlds");
        };
    }

    private Path resolveSavedProfilePath(ProfileScope scope, String profileId) {
        if (!isSafeProfileId(profileId)) {
            throw new IllegalArgumentException("Invalid profile identifier");
        }
        Path dir = scopeDirectory(scope).toAbsolutePath().normalize();
        Path resolved = dir.resolve(profileId + JSON5_SUFFIX).normalize();
        if (!resolved.startsWith(dir)) {
            throw new IllegalArgumentException("Profile path escapes scope directory");
        }
        return resolved;
    }

    private static boolean isSafeProfileId(String profileId) {
        return profileId != null && SAFE_PROFILE_ID.matcher(profileId).matches();
    }

    private static String shortHash(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes, 0, 4);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private static CategoryCatalog withProfileLabelMetadata(CategoryCatalog catalog, String label) {
        Map<String, Json5Element> unknown = new LinkedHashMap<>(catalog.unknownTopLevel());
        if (label == null || label.isBlank()) {
            unknown.remove(PROFILE_LABEL_KEY);
        } else {
            unknown.put(PROFILE_LABEL_KEY, Json5Primitive.fromString(label.trim()));
        }
        unknown.remove(SOURCE_PROFILE_KEY);
        return new CategoryCatalog(catalog.schemaVersion(), catalog.categories(), unknown);
    }

    private static CategoryCatalog withContextMetadata(CategoryCatalog catalog, String contextLabel, String sourceProfile) {
        Map<String, Json5Element> unknown = new LinkedHashMap<>(catalog.unknownTopLevel());
        if (contextLabel == null || contextLabel.isBlank()) {
            unknown.remove(PROFILE_LABEL_KEY);
        } else {
            unknown.put(PROFILE_LABEL_KEY, Json5Primitive.fromString(contextLabel.trim()));
        }
        unknown.put(SOURCE_PROFILE_KEY, Json5Primitive.fromString(normalizeScopedSourceLabel(sourceProfile)));
        return new CategoryCatalog(catalog.schemaVersion(), catalog.categories(), unknown);
    }

    private static String extractSourceProfile(CategoryCatalog catalog) {
        Json5Element element = catalog.unknownTopLevel().get(SOURCE_PROFILE_KEY);
        if (element != null && element.isJson5Primitive() && element.getAsJson5Primitive().isString()) {
            String value = element.getAsJson5Primitive().getAsString().trim();
            if (!value.isBlank() && !DEFAULT_PROFILE_NAME.equalsIgnoreCase(value)) {
                return isLocalCustomProfile(value) ? LOCAL_CUSTOM_PROFILE_NAME : value;
            }
        }
        return LOCAL_CUSTOM_PROFILE_NAME;
    }

    private static String normalizeScopedSourceLabel(String raw) {
        if (raw == null || raw.isBlank()
            || DEFAULT_PROFILE_NAME.equalsIgnoreCase(raw.trim())
            || isLocalCustomProfile(raw)) {
            return LOCAL_CUSTOM_PROFILE_NAME;
        }
        return raw.trim();
    }

    private static String normalizeProfileLabel(String raw) {
        if (raw == null || raw.isBlank() || DEFAULT_PROFILE_NAME.equalsIgnoreCase(raw.trim())) {
            return DEFAULT_PROFILE_NAME;
        }
        return raw.trim();
    }

    private static String extractProfileLabel(CategoryCatalog catalog, String fallbackId) {
        Json5Element element = catalog.unknownTopLevel().get(PROFILE_LABEL_KEY);
        if (element != null && element.isJson5Primitive() && element.getAsJson5Primitive().isString()) {
            String label = element.getAsJson5Primitive().getAsString().trim();
            if (!label.isBlank()) {
                return label;
            }
        }
        return fallbackId;
    }

    private static ProfileContext requireMatchingContext(ProfileScope scope, ProfileContext context) {
        if (context == null || context.scope() != scope) {
            throw new IllegalArgumentException("Context scope does not match target scope " + scope);
        }
        return context;
    }

    public record LoadedProfile(
        ProfileScope effectiveScope,
        String effectiveLabel,
        CategoryCatalog catalog,
        boolean usingContextOverride
    ) {
    }

    public record SavedProfileSummary(
        ProfileScope scope,
        String profileId,
        String displayLabel,
        int entryCount
    ) {
    }

    public record NamedProfile(
        String id,
        String displayName,
        int entryCount,
        boolean isDefault
    ) {
    }

    public record LoadedNamedProfile(
        String id,
        String displayName,
        CategoryCatalog catalog,
        boolean isDefault
    ) {
    }

    public record LoadedContextProfile(
        ProfileContext context,
        String sourceProfileName,
        CategoryCatalog catalog,
        boolean hasContextOverride
    ) {
    }
}
