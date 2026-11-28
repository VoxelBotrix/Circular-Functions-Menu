package dev.voxelbotrix.cfm.config;

import dev.voxelbotrix.cfm.action.ActionOutcome;
import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.action.MenuAction;
import dev.voxelbotrix.cfm.action.builtin.BuiltinActionProviders;
import dev.voxelbotrix.cfm.action.builtin.ItemUseAction;
import dev.voxelbotrix.cfm.action.builtin.ItemUseMode;
import dev.voxelbotrix.cfm.action.builtin.KeybindDriver;
import dev.voxelbotrix.cfm.api.ActionAvailability;
import dev.voxelbotrix.cfm.api.ActionExecutionContext;
import dev.voxelbotrix.cfm.api.CfmActionProvider;
import dev.voxelbotrix.cfm.api.CfmActionRegistry;
import dev.voxelbotrix.cfm.api.CfmActionResult;
import dev.voxelbotrix.cfm.menu.MenuEntry;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class ActionCatalogLoader {
    public static final String ACTION_TYPE_ITEM_USE = BuiltinActionIds.ITEM_USE;
    private static final String EMPTY_CATALOG = "{\n  // Add CFM actions here, or press E in the CFM menu to open the in-game editor.\n  schemaVersion: 1,\n  actions: [],\n}\n";

    private final CfmActionRegistry registry;

    public ActionCatalogLoader() {
        this(defaultRegistry());
    }

    public ActionCatalogLoader(CfmActionRegistry registry) {
        this.registry = registry;
    }

    public CategoryCatalog loadCatalog(Path configFile) throws IOException {
        createEmptyCatalogIfMissing(configFile);
        String content = Files.readString(configFile, StandardCharsets.UTF_8);
        return ActionCatalogCodec.parse(content);
    }

    public List<MenuEntry> load(Path configFile) throws IOException {
        CategoryCatalog catalog = loadCatalog(configFile);
        return resolveCategory(catalog, CategoryCatalog.ROOT_CATEGORY);
    }

    public List<MenuEntry> resolveCategory(CategoryCatalog catalog, String categoryName) {
        List<MenuItemRecord> records = catalog.entriesIn(categoryName);
        List<MenuEntry> resolved = new ArrayList<>(records.size());
        for (MenuItemRecord record : records) {
            resolved.add(resolveRecord(catalog, record));
        }
        return List.copyOf(resolved);
    }

    private MenuEntry resolveRecord(CategoryCatalog catalog, MenuItemRecord record) {
        String type = record.actionType();
        String explicitIconData = record.payload().getString("iconData").orElse("");
        if (BuiltinActionIds.CATEGORY.equals(type)) {
            String target = record.payload().getString("category").orElse("").trim();
            ActionAvailability availability = catalog.hasCategory(target)
                ? ActionAvailability.availableNow()
                : ActionAvailability.unavailable("CFM_CATEGORY_MISSING", "Category not found: " + target);
            return new MenuEntry(
                record.label(),
                type,
                traceId -> ActionOutcome.UNAVAILABLE,
                record.icon(),
                explicitIconData,
                availability,
                false,
                target
            );
        }

        if (BuiltinActionIds.ITEM_USE.equals(type)) {
            String itemName = record.payload().getString("item").orElse("");
            String itemData = record.payload().getString("itemData").orElse("");
            ItemUseMode mode = ItemUseMode.fromId(record.payload().getString("itemMode").orElse(""));
            Item item = BuiltinActionProviders.resolveItem(itemName);
            String effectiveIcon = record.icon().isBlank() ? itemName : record.icon();
            String effectiveIconData = !explicitIconData.isBlank()
                ? explicitIconData
                : (effectiveIcon.equals(itemName) ? itemData : "");
            if (item == Items.AIR) {
                return new MenuEntry(
                    record.label(),
                    type,
                    traceId -> ActionOutcome.UNAVAILABLE,
                    effectiveIcon,
                    effectiveIconData,
                    ActionAvailability.unavailable("CFM_ITEM_UNREGISTERED", "Item is not registered"),
                    true,
                    ""
                );
            }
            return new MenuEntry(
                record.label(),
                type,
                new ItemUseAction(new ItemStack(item), itemData, mode),
                effectiveIcon,
                effectiveIconData,
                ActionAvailability.availableNow(),
                true,
                ""
            );
        }

        Optional<CfmActionProvider> providerOpt = registry.find(type);
        if (providerOpt.isEmpty()) {
            return new MenuEntry(
                record.label(),
                type,
                traceId -> ActionOutcome.UNAVAILABLE,
                record.icon(),
                explicitIconData,
                ActionAvailability.unavailable("CFM_PROVIDER_UNAVAILABLE", "Missing provider: " + type),
                false,
                ""
            );
        }

        CfmActionProvider provider = providerOpt.get();
        ActionAvailability availability = safeCheckAvailability(provider, record);
        MenuAction action = traceId -> {
            CfmActionResult result = provider.execute(record.payload(), new ActionExecutionContext(traceId));
            return switch (result.status()) {
                case SUCCESS -> ActionOutcome.SUCCESS;
                case UNAVAILABLE -> ActionOutcome.UNAVAILABLE;
                case FAILURE -> ActionOutcome.FAILURE;
            };
        };
        return new MenuEntry(
            record.label(),
            type,
            action,
            record.icon(),
            explicitIconData,
            availability,
            provider.isSensitive(),
            ""
        );
    }

    private static ActionAvailability safeCheckAvailability(CfmActionProvider provider, MenuItemRecord record) {
        try {
            ActionAvailability availability = provider.checkAvailability(record.payload());
            return availability == null ? ActionAvailability.availableNow() : availability;
        } catch (RuntimeException exception) {
            return ActionAvailability.unavailable("CFM_PROVIDER_ERROR", "Provider availability check failed");
        }
    }

    private static CfmActionRegistry defaultRegistry() {
        CfmActionRegistry localRegistry = new CfmActionRegistry();
        BuiltinActionProviders.registerAll(localRegistry, new KeybindDriver());
        return localRegistry;
    }

    private static void createEmptyCatalogIfMissing(Path configFile) throws IOException {
        Path parent = configFile.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try {
            Files.writeString(
                configFile,
                EMPTY_CATALOG,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
            );
        } catch (FileAlreadyExistsException ignored) {
            // Preserve an existing user-owned catalog.
        }
    }
}
