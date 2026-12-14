# Dos4All agent instructions

- The product is one universal Android game-library application, not a
  per-game APK generator. Keep one stable app identity and store game metadata,
  versions, saves, and downloaded bundles as per-game library data.
- Keep provider/catalogue logic separate from the emulator backend. Providers
  must declare search, metadata, art, launch, download/cache, and rights
  capabilities explicitly.
- Use documented public APIs, supported integrations, user-selected local
  files, or explicit permission. Do not scrape around blocked paths or missing
  APIs. Preserve provider/source attribution and per-release rights evidence.
- Do not bundle/commit commercial game binaries, BIOS files, game saves, or
  unlicensed sample assets. Tests use synthetic or explicitly redistributable
  fixtures. Unknown content rights disable that item's acquisition, not
  unrelated app work.
- Do not modify files below `upstream/whereq-dosbox/` for project features.
  Keep the verified source/provenance unchanged; consider WhereQ only as an
  optional native backend after an evidence-based comparison with js-dos.
- Package js-dos and all required worker/WebAssembly assets locally. Runtime
  launch must work offline without silently reaching a CDN. Follow GPL-2.0
  source, notice, and corresponding-source obligations for distributed builds.
- Preserve full `.jsdos` startup configuration and embedded touch definitions.
  Report unsupported bundles/settings clearly; do not perform silent
  per-game conversion or invent metadata/popularity.
- Keep downloaded bundle cache and per-game save data separate. Deleting cache
  must not delete user saves unless explicitly requested.
- Add focused tests for provider parsing, bundle validation, controls,
  persistence, and storage policies. Verify physical-device behavior only when
  actually tested; distinguish it from emulator results.
- Record real benchmark evidence with tool versions, host, ABI, and device
  type. Never infer performance from compilation.
- The legacy `packager/` and `gui/` work is historical context; do not extend
  per-game APK packaging or the standalone Windows GUI under the current scope.
- Commit only verified milestones. Include the
  `Co-authored-by: Copilot App <223556219+Copilot@users.noreply.github.com>`
  trailer unless the user asks otherwise.
