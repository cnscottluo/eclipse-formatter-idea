# Eclipse Code Formatter

**English** | [简体中文](README.zh-CN.md)

Eclipse Code Formatter brings Eclipse JDT formatting to IntelliJ IDEA. It formats Java files and selected Java code with Eclipse formatter profiles, and can organize imports with Eclipse-compatible group rules.

## Features

- Format complete Java files or selected Java code through IntelliJ IDEA's **Reformat Code** action.
- Use the bundled Eclipse default, Java Conventions, or a custom Eclipse profile.
- Load formatter settings from Eclipse `*.xml`, `*.prefs`, and `*.epf` files.
- Select a formatter profile when an Eclipse XML file contains multiple profiles.
- Remove unused imports and sort imports with manual groups or an Eclipse import-order file.
- Switch between the Eclipse and IntelliJ formatters from the status bar or **Quick Switch Scheme**.
- Format Java files automatically after each save with a project-level option.
- Use an English or Simplified Chinese interface, with an **Auto** option that follows the IDE language.
- Keep settings at the project level.

## Requirements

- IntelliJ IDEA 2025.3 or later (build 253+)
- Java support enabled in the IDE

The plugin bundles Eclipse JDT 2026-03 (`org.eclipse.jdt.core` 3.45.0), so a separate Eclipse installation is not required.

## Installation

### JetBrains Marketplace

1. Open **Settings/Preferences → Plugins → Marketplace**.
2. Search for **Eclipse Code Formatter**.
3. Select **Install**, then restart the IDE if prompted.

### Install from disk

1. Download the plugin ZIP from [GitHub Releases](https://github.com/cnscottluo/eclipse-formatter-idea/releases).
2. Open **Settings/Preferences → Plugins**.
3. Choose **Install Plugin from Disk** from the gear menu.
4. Select the downloaded ZIP.

## Quick start

1. Open **Settings/Preferences → Other Settings → Eclipse Code Formatter**.
2. Enable **Use Eclipse to format Java**. This option is off by default for new projects.
3. Choose a formatter profile source:
   - **Eclipse built-in default**
   - **Java Conventions**
   - **Custom preference file**
4. For a custom profile, select an Eclipse `*.xml`, `*.prefs`, or `*.epf` file. If an XML file contains multiple profiles, choose one from **Java formatter profile**.
5. Select **Apply** or **OK**.
6. Run **Code → Reformat Code** on a Java file or a selection.

When **Organize imports** is enabled, Java reformatting removes unused imports, sorts imports, applies Eclipse formatting, and trims trailing whitespace.

## Format on save

Enable **Format Java files on save** on the plugin settings page to run Eclipse formatting in the background after each save. This option is off by default and only applies while **Use Eclipse to format Java** is enabled.

Turn off IntelliJ IDEA's **Reformat code** option under **Tools → Actions on Save** when using the plugin option. Enabling both options causes duplicate formatting.

## Import organization

Import order can come from either of these sources:

- **Manual list**: each entry is one import group. Use `|` to place several package prefixes in the same group.
- **Preference file**: use an Eclipse `*.importorder` file or a `*.prefs` file containing `org.eclipse.jdt.ui.importorder`.

Static imports and unmatched imports can be placed in dedicated groups from the settings page.

## Switching formatters

For the current project, use either method:

- Click the formatter indicator in the status bar while a Java file is active.
- Open **View → Quick Switch Scheme** (`Ctrl+~` on Windows/Linux or `⌃~` on macOS) and select the Eclipse/IntelliJ formatter action.

When the Eclipse formatter is disabled, IntelliJ IDEA's formatter handles Java reformatting.

## Interface language

The settings page supports **Auto**, **English**, and **中文**. Language changes take effect after selecting **Apply** or **OK**. **Auto** uses Simplified Chinese when the IDE interface language is Chinese; otherwise, it uses English.

## Build from source

JDK 21 is required.

```bash
./gradlew test
./gradlew runIde
./gradlew buildPlugin
```

The distributable plugin ZIP is generated in `build/distributions/`.

## Support and privacy

- Report bugs and request features through [GitHub Issues](https://github.com/cnscottluo/eclipse-formatter-idea/issues).
- The plugin runs locally. It does not collect telemetry, upload source code, or transmit formatter configuration files.

## License

The plugin source is licensed under the [Apache License 2.0](LICENSE). Third-party software and license references are listed in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) and [NOTICE](NOTICE).
