# Changelog

All notable changes to this project are documented in this file.

## [Unreleased]

## [1.2.1] - 2026-12-09

### Fixed

- Load Eclipse project formatter preferences that specify the built-in Java formatter. (#1)
- Read import order from Eclipse project preferences and honor the configured group order. Preserve import comments and formatter-protected regions when organizing imports. (#2)

## [1.2.0] - 2026-12-09

### Added

- An editor action to format SQL in MyBatis Mapper XML with four-space indentation, including dynamic tags and nested conditions.

## [1.1.1] - 2026-08-19

### Fixed

- Keep Eclipse formatting disabled by default for unconfigured projects.

## [1.1.0] - 2026-08-15

### Added

- Project-level background formatting for Java files after each save.

## [1.0.1] - 2026-08-14

### Fixed

- Bundled Eclipse runtime discovery for plugins installed from disk or the JetBrains Marketplace.

## [1.0.0] - 2026-08-14

### Added

- Eclipse JDT 2026-03 formatting for complete Java files and selected Java code.
- Eclipse Default, Java Conventions, and custom formatter profile sources.
- Support for Eclipse `*.xml`, `*.prefs`, and `*.epf` formatter settings.
- Profile selection for Eclipse XML files containing multiple profiles.
- Unused import removal and configurable import ordering.
- Status bar and Quick Switch Scheme actions for switching between Eclipse and IntelliJ formatters.
- Project-level settings with English and Simplified Chinese interfaces.
- Automatic interface language selection based on the IDE language.

[Unreleased]: https://github.com/cnscottluo/eclipse-formatter-idea/compare/v1.2.1...HEAD
[1.2.1]: https://github.com/cnscottluo/eclipse-formatter-idea/compare/v1.2.0...v1.2.1
[1.2.0]: https://github.com/cnscottluo/eclipse-formatter-idea/compare/v1.1.1...v1.2.0
[1.1.1]: https://github.com/cnscottluo/eclipse-formatter-idea/compare/v1.1.0...v1.1.1
[1.1.0]: https://github.com/cnscottluo/eclipse-formatter-idea/compare/v1.0.1...v1.1.0
[1.0.1]: https://github.com/cnscottluo/eclipse-formatter-idea/compare/v1.0.0...v1.0.1
[1.0.0]: https://github.com/cnscottluo/eclipse-formatter-idea/releases/tag/v1.0.0
