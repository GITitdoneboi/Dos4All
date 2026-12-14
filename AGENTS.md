# DOS2Android agent instructions

- Do not modify files below `upstream/whereq-dosbox/` for project features.
  Put integration changes in `android-runtime/`, `packager/`, importers, or
  small reviewable patch files and document every divergence.
- Treat `upstream/UPSTREAMS.json`, source licenses, notices, and checksums as
  immutable provenance for a pinned milestone.
- Do not add game binaries, BIOS files, proprietary ROMs, saves, or unlicensed
  sample assets. Tests must use synthetic or explicitly redistributable inputs.
- Distinguish ARM64 native compilation, x86_64 emulator execution, and physical
  hardware results in code, documentation, reports, and user-facing claims.
- Keep package metadata unique and generated; never edit one APK's identity
  globally for a different game.
- Keep the Windows command-line path PowerShell-compatible and non-interactive
  after explicitly supplied credentials and signing inputs.
- Add focused automated tests for every importer, control mapping, package
  validation, or persistence behavior introduced.
- Record measured benchmarks with tool versions, host details, ABI, and device
  type. Never infer performance from compile success.
- Commit only verified milestones. Include the `Co-authored-by: Copilot App
  <223556219+Copilot@users.noreply.github.com>` trailer unless the user asks
  otherwise.
