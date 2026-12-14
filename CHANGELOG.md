# Changelog

## Unreleased

- Added a home-screen "Play online" launcher for RGB Classic Games with site
  screenshots, names, search, paging and random play; supported js-dos games
  launch in the local player, and Boxedwine or broken pages report unsupported.
- Added an Alien Carnage online test using the local player and supplied
  startup settings, plus configurable per-game Android gamepad mappings.
  Online-session saves and physical gamepad verification remain unavailable.
- Added an online RGB Classic Games catalog/player view and Internet Archive
  browsing for DOSBox-hosted records, separate from the offline player.
- Replaced the per-game APK generator product scope with Dos4All, one universal
  Android DOS game library and player.
- Researched documented provider APIs, `.jsdos` bundle/player integration,
  mobile controls, persistence hooks, and provider/content-rights boundaries.
- Removed the legacy per-game packager and Windows GUI from the active tree;
  their earlier commits remain in Git history.
- Added the initial Dos4All local-bundle importer, offline js-dos WebView
  runtime build, and synthetic emulator launch verification.
- Added an unmodified, versioned WhereQ-DOSBox 1.0.0.27 source baseline.
- Recorded GPL-2.0 provenance and reference-project licensing/capability
  research.
- Added Windows Android SDK bootstrap and pinned native build scripts.
- Verified ARM64 compilation, original unit tests, APK signing, and an
  x86_64 Android emulator launch at the DOS prompt.
- Added the requested project skeleton and baseline documentation.
