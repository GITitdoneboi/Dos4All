# Windows GUI

Run the Tkinter desktop front end with Python 3 and Windows PowerShell:

```powershell
python .\gui\dos2android_gui.py
```

The GUI selects a folder, ZIP, or `.jsdos` bundle, app title, game ID, control
profile, and Android ABIs, then invokes `packager\Package-DosGame.ps1` without
shell interpolation. It builds debug APKs only. For release signing, use the
PowerShell CLI with the required signing environment variables.

The GUI does not bundle DOS game files itself; it passes the selected path to
the validator and packager. Unsupported settings are reported by the CLI in
the build output and JSON report.
