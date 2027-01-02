# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Changed

- Raised the minimum OneConfig version to 1.12.1
- Raised the minimum Fabric Loader version to 0.19.5
- Added Fabric Language Kotlin as a dependency, which OneConfig already requires
- Roughly halved the video memory the blur uses
- The gradient options are grayed out while Gradient as Background is off, and Darken Title Screen Background while the title screen has no blur

## [6.3.8] - 2026-12-19

### Changed

- Shared the radius with newer versions' Menu Background Blurriness in options.txt (default 5, max 20), a custom radius from blur.json carries over
- Blurred in 3 rounds like newer versions, still at reduced resolution
- Matched Blur+'s option names and layout
- Reduced blur on the same screens as Blur+
- Stopped rebuilding the blur shader every time a screen opens (#7)
- Raised the minimum OneConfig version to 1.11.3

### Fixed

- Shared the on/off switch with Blur+ through OneConfig, so Blur+ rewriting blur.json no longer turns blur back on
- Kept reduced blur while a screen fades out
- Kept OneConfig's blur shader from replacing the mod's own

## [6.3.7] - 2026-12-03

### Changed

- Shared blur.json with Blur+ using its config format, so settings match modern Blur (#6)
- Migrated settings from legacyguiblur.json once

## [6.3.6] - 2026-12-03

### Changed

- Raised the minimum OneConfig version to 1.5.0

### Fixed

- Stored the config apart from Blur+, so the two no longer overwrite each other (#5)

## [6.3.5] - 2026-10-15

### Changed

- Significantly improved blur shader performance based on modern Minecraft versions

## [6.3.4] - 2026-10-02

### Changed

- Moved the settings to OneConfig's own config system

### Fixed

- Excluded OneConfig screens from blur
- Fixed flicker when opening a screen
- Stopped blurring outside worlds

## [6.3.3] - 2026-09-13

### Changed

- Made disabled GUI blur a near-zero-cost early exit in the render path

## [6.3.2] - 2026-09-13

### Added

- Master Enable GUI blur switch in OneConfig, which keeps the individual screen settings when it's off

## [6.3.1] - 2026-09-13

### Added

- Initial release for Fabric 1.8.9, ported from Blur+

### Fixed

- Fixed the legacy Fabric resource lookup so GUI blur loads correctly
