<p align="center">
  <img src=".github/assets/branding/banner.png" alt="Circular Functions Menu - Your actions. One menu.">
</p>

<p align="center">
  <a href="https://github.com/VoxelBotrix/Circular-Functions-Menu/releases"><img src="https://img.shields.io/github/v/release/VoxelBotrix/Circular-Functions-Menu?style=plastic&amp;logo=github&amp;label=release&amp;color=8250DF" alt="GitHub release"></a>
  <img src="https://img.shields.io/badge/Modrinth-coming%20soon-00AF5C?style=plastic&amp;logo=modrinth" alt="Modrinth coming soon">
  <img src="https://img.shields.io/badge/CurseForge-coming%20soon-F16436?style=plastic&amp;logo=curseforge" alt="CurseForge coming soon">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-PolyForm%20Noncommercial-699C32?style=plastic" alt="PolyForm Noncommercial license"></a>
  <a href="https://github.com/VoxelBotrix/Circular-Functions-Menu/issues"><img src="https://img.shields.io/github/issues/VoxelBotrix/Circular-Functions-Menu?style=plastic&amp;logo=github&amp;label=issues&amp;color=D97736" alt="Open GitHub issues"></a>
</p>

---

## 🌟 About

Circular Functions Menu is a customizable in-game action menu for Minecraft, developed by VoxelBotrix. Keep your favorite commands, keybinds and inventory actions in one place, and access them directly while playing.

Choose a menu layout that suits your screen, organize shortcuts into categories and save reusable profiles for different worlds and servers.

![Circular Functions Menu in action](.github/assets/showcase/overview.gif)

## 📥 Downloads

| Platform | Availability |
| --- | --- |
| Modrinth | Coming soon |
| CurseForge | Coming soon |
| [GitHub Releases](https://github.com/VoxelBotrix/Circular-Functions-Menu/releases) | Release page |

<!-- Replace the pending entries with official project links or branded download buttons once the projects are published. -->

## ✨ Features

### 🎨 Flexible menu layouts

Place the menu in the center of your screen as a radial ring, or along the left or right edge as a curved overlay. Choose Hold or Toggle activation and assign a keyboard key or mouse button to open the menu.

![Center, left and right menu layouts](.github/assets/showcase/menu-layouts.gif)

### 💬 Command shortcuts

Save frequently used chat commands as menu actions and execute them without typing the same command every time. Server permissions and command availability still apply.

![Executing a command from the menu](.github/assets/showcase/command-actions.gif)

### ⌨️ Keybind shortcuts

Trigger registered Minecraft or mod keybinds from the menu. Keep frequently used shortcuts accessible without memorizing every key combination.

![Activating a keybind action](.github/assets/showcase/keybind-actions.gif)

### 🎒 Inventory actions

Access configured inventory items through the menu, with item-use behavior suited to supported items. A server-side installation is optional and provides a dedicated inventory-use packet; the client also supports a vanilla fallback.

![Using an inventory item](.github/assets/showcase/item-actions.gif)

### 🗂️ Categories and navigation

Group related actions into categories to keep the main menu organized. Navigate between categories and return to the previous menu when needed.

![Navigating action categories](.github/assets/showcase/categories.gif)

### 🛠️ In-game action editor

Create, edit and remove shortcuts and categories without manually editing configuration files. Use the Action Editor or the Quick Edit modifier to customize an existing shortcut directly from the menu.

![Creating and editing an action](.github/assets/screenshots/editor.png)

### 💾 Profiles and settings

Save reusable profiles and load them into different worlds or servers. Changes are stored separately for each world or server, so your shortcuts can match the environment you play in.

Adjust menu placement, activation mode, keybinds and HUD visibility in the settings screen. Yet Another Config Lib provides an optional settings interface; a built-in screen is available without it.

![Managing profiles and settings](.github/assets/screenshots/profiles.png)

<!-- Add screenshots here when ready.
![Radial menu](.github/assets/screenshots/radial-menu.png)
![Curved menu](.github/assets/screenshots/curved-menu.png)
![Action editor](.github/assets/screenshots/action-editor.png)
![Settings](.github/assets/screenshots/settings.png)
-->

## 🚀 Getting started

1. Install Fabric Loader for Minecraft 1.21.11.
2. Install Fabric API and the matching Circular Functions Menu release.
3. Place both mod JARs in your instance's `mods/` directory and launch Minecraft.
4. Find the Circular Functions Menu keybindings in Minecraft's Controls settings.
5. Open the Action Editor to create your shortcuts, then use the menu keybind to access them in-game.

Mod Menu and Yet Another Config Lib are optional.

## 🧩 Compatibility

| Requirement | Supported version |
| --- | --- |
| Minecraft Java Edition | 1.21.11 |
| Fabric Loader | 0.18.2 or newer |
| Java | 21 or newer, compatible with the game and loader |
| [Fabric API](https://modrinth.com/mod/fabric-api) | Required; matching Minecraft version |
| [Mod Menu](https://modrinth.com/mod/modmenu) | Optional |
| [Yet Another Config Lib](https://modrinth.com/mod/yacl) | Optional |

Fabric is the currently supported loader. Forge and NeoForge are not available in this release.

## ❓ Frequently asked questions

**Do I need to install the mod on my server?**

No. You can use the client menu on servers without the mod. Some inventory actions use a vanilla fallback when the server does not have Circular Functions Menu installed. Server rules and permissions still apply.

**Can I use the mod without Mod Menu or Yet Another Config Lib?**

Yes. Both are optional. The mod includes its own settings screen.

**Where are my shortcuts and profiles saved?**

Configuration files are stored in `config/cfm/` inside your Minecraft instance. Back up that directory before upgrading or moving to another instance.

**Can I request a feature or report a bug?**

Yes. Open an [issue](https://github.com/VoxelBotrix/Circular-Functions-Menu/issues) and include your Minecraft version, loader version, mod version and relevant logs when reporting a problem.

## 💻 Development

The project uses Gradle with shared code in `common/`, loader-specific code in `runtimes/` and build conventions in `build-logic/`. Minecraft versions are maintained in separate Git branches.

<details>
<summary>Build and test locally</summary>

Requires a Java 21 JDK. Use the included Gradle Wrapper.

```bash
./gradlew clean check build
./gradlew :runtimes:fabric:runClient
```

On Windows, use `gradlew.bat` instead of `./gradlew`.

The Fabric build artifacts are generated in `runtimes/fabric/build/libs/`.

</details>

<details>
<summary>Public API</summary>

Other mods can integrate custom action providers through the Java API in `dev.voxelbotrix.cfm.api`. See [the API source](common/src/main/java/dev/voxelbotrix/cfm/api/) for the current interfaces and contracts.

</details>

## 📄 License & credits

Developed by **[Onsra520](https://github.com/onsra520)**.

Circular Functions Menu is licensed under the [PolyForm Noncommercial License 1.0.0](LICENSE). Commercial use is subject to the terms of that license.

Third-party acknowledgments and applicable notices are listed in [NOTICE](NOTICE).

<p align="center">
  Made for the Minecraft community.
</p>
