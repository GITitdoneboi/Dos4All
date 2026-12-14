# js-dos runtime pin and integration notes

Dos4All's first backend is js-dos in a locally packaged Android WebView.

## Inspected source versions

- js-dos package: `8.5.4`, license declared `GPL-2.0`
- js-dos branch inspected: `8.xx`
- inspected js-dos source commit: `f9ab5b3afc2f8bb748a8cd688d8d3603df270351`
- js-dos `emulators` dependency: `8.5.3`, upstream repository declares `GPL-2.0`

The source checkout used for inspection and the generated runtime are ignored
build outputs, not committed runtime blobs or game bundles. Reproduce the local
runtime with:

```powershell
.\build-tools\Build-JsDosRuntime.ps1
```

The script checks the exact source commit and dependency versions, builds
js-dos, and stages its player, emulator JavaScript/WebAssembly, and license
notices under `build\dos4all-runtime`. It requires Git, Node.js, and Corepack.
The Android app consumes these generated assets; do not commit them. Keep
complete corresponding source and license notices available for distributed
binaries.

## Integration facts

- A `.jsdos` bundle is a ZIP containing required `.jsdos/dosbox.conf`; optional
  `.jsdos/jsdos.json` can contain mobile control layer definitions.
- In js-dos 8.5.4, `DosProps.editor.open(Uint8Array)` accepts the complete bundle
  in memory and `editor.start()` launches it. No game-specific startup
  translation is needed for a supported bundle.
- `pathPrefix` controls where emulator worker/WASM files load from. Its
  documented default is remote; Dos4All must point it at packaged local assets
  and verify with network disabled.
- `fsChanges` supports application-provided pull/push/delete callbacks for
  filesystem saves. Emulator state saves are backend-specific; DOSBox-X quick
  states are not a universal save-state guarantee.
- v8 supports v7 mobile control configurations, while js-dos describes v8
  mobile support as work in progress. Retroid Pocket 6 testing is required
  before claiming support.

No third-party game content belongs in this directory.
