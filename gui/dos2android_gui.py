#!/usr/bin/env python3
"""Small Tk front end for the Windows PowerShell package command."""

from __future__ import annotations

import os
import queue
import re
import shutil
import subprocess
import sys
import threading
import tkinter as tk
from pathlib import Path
from tkinter import filedialog, messagebox, ttk

ROOT = Path(__file__).resolve().parents[1]
PACKAGER = ROOT / "packager" / "Package-DosGame.ps1"
PROFILES = ROOT / "control-profiles"


def game_id_from_title(title: str) -> str:
    value = re.sub(r"[^a-z0-9]+", "-", title.lower()).strip("-")
    value = value[:40].strip("-")
    return value or "dos-game"


class PackageWindow(tk.Tk):
    def __init__(self) -> None:
        super().__init__()
        self.title("DOS2Android APK Builder")
        self.minsize(680, 520)
        self.geometry("760x620")
        self.events: queue.Queue[tuple[str, object]] = queue.Queue()
        self.process: subprocess.Popen[str] | None = None

        self.input_value = tk.StringVar()
        self.title_value = tk.StringVar()
        self.game_id_value = tk.StringVar()
        self.profile_value = tk.StringVar(value="default.json")
        self.abi_values = {
            "arm64-v8a": tk.BooleanVar(value=True),
            "x86_64": tk.BooleanVar(value=False),
            "armeabi-v7a": tk.BooleanVar(value=False),
        }

        self._build_form()
        self.after(100, self._drain_events)

    def _build_form(self) -> None:
        outer = ttk.Frame(self, padding=16)
        outer.pack(fill=tk.BOTH, expand=True)
        outer.columnconfigure(1, weight=1)
        outer.rowconfigure(7, weight=1)

        ttk.Label(outer, text="Game folder or archive").grid(row=0, column=0, sticky="w", pady=5)
        ttk.Entry(outer, textvariable=self.input_value).grid(row=0, column=1, sticky="ew", padx=8)
        browse = ttk.Frame(outer)
        browse.grid(row=0, column=2, sticky="e")
        ttk.Button(browse, text="Folder…", command=self._choose_folder).pack(side=tk.LEFT, padx=2)
        ttk.Button(browse, text="Archive…", command=self._choose_archive).pack(side=tk.LEFT, padx=2)

        ttk.Label(outer, text="App name").grid(row=1, column=0, sticky="w", pady=5)
        ttk.Entry(outer, textvariable=self.title_value).grid(row=1, column=1, columnspan=2, sticky="ew", padx=8)

        ttk.Label(outer, text="Game ID").grid(row=2, column=0, sticky="w", pady=5)
        ttk.Entry(outer, textvariable=self.game_id_value).grid(row=2, column=1, columnspan=2, sticky="ew", padx=8)

        ttk.Label(outer, text="Control profile").grid(row=3, column=0, sticky="w", pady=5)
        profile_names = sorted(path.name for path in PROFILES.glob("*.json"))
        self.profile_box = ttk.Combobox(
            outer,
            textvariable=self.profile_value,
            values=profile_names,
            state="readonly",
        )
        self.profile_box.grid(row=3, column=1, sticky="w", padx=8)

        ttk.Label(outer, text="Android ABIs").grid(row=4, column=0, sticky="w", pady=5)
        abi_frame = ttk.Frame(outer)
        abi_frame.grid(row=4, column=1, columnspan=2, sticky="w", padx=8)
        for abi, variable in self.abi_values.items():
            ttk.Checkbutton(abi_frame, text=abi, variable=variable).pack(side=tk.LEFT, padx=(0, 12))

        self.build_button = ttk.Button(outer, text="Build APK", command=self._start_build)
        self.build_button.grid(row=5, column=1, sticky="w", padx=8, pady=10)
        ttk.Label(outer, text="Debug builds only; release signing stays in the CLI.").grid(
            row=5, column=2, sticky="e", pady=10
        )

        ttk.Label(outer, text="Build output").grid(row=6, column=0, columnspan=3, sticky="w", pady=(8, 4))
        self.log = tk.Text(outer, height=16, wrap=tk.WORD, state=tk.DISABLED)
        self.log.grid(row=7, column=0, columnspan=3, sticky="nsew")
        scroll = ttk.Scrollbar(outer, orient=tk.VERTICAL, command=self.log.yview)
        scroll.grid(row=7, column=3, sticky="ns")
        self.log.configure(yscrollcommand=scroll.set)

    def _choose_folder(self) -> None:
        path = filedialog.askdirectory(title="Choose a DOS game folder")
        if path:
            self._set_input(path)

    def _choose_archive(self) -> None:
        path = filedialog.askopenfilename(
            title="Choose a DOS game archive",
            filetypes=[("DOS bundles", "*.zip *.jsdos"), ("All files", "*.*")],
        )
        if path:
            self._set_input(path)

    def _set_input(self, value: str) -> None:
        self.input_value.set(value)
        path = Path(value)
        title = path.name if path.is_file() else path.name
        title = re.sub(r"\.(zip|jsdos)$", "", title, flags=re.IGNORECASE)
        self.title_value.set(title)
        self.game_id_value.set(game_id_from_title(title))

    def _append_log(self, text: str) -> None:
        self.log.configure(state=tk.NORMAL)
        self.log.insert(tk.END, text)
        self.log.see(tk.END)
        self.log.configure(state=tk.DISABLED)

    def _start_build(self) -> None:
        source = self.input_value.get().strip()
        title = self.title_value.get().strip()
        game_id = self.game_id_value.get().strip()
        profile = self.profile_value.get().strip()
        abis = [abi for abi, enabled in self.abi_values.items() if enabled.get()]
        if not source or not Path(source).exists():
            messagebox.showerror("Choose game input", "Select an existing game folder, .zip, or .jsdos file.")
            return
        if not title or len(title) > 80:
            messagebox.showerror("Invalid app name", "Enter an app name between 1 and 80 characters.")
            return
        if not re.fullmatch(r"[a-z][a-z0-9-]{0,39}", game_id):
            messagebox.showerror("Invalid game ID", "Use lowercase letters, digits, and hyphens; start with a letter.")
            return
        if not abis:
            messagebox.showerror("Choose an ABI", "Select at least one Android ABI.")
            return
        profile_path = PROFILES / profile
        if not profile_path.is_file():
            messagebox.showerror("Control profile missing", f"Could not find {profile_path}")
            return

        shell = shutil.which("powershell.exe") or shutil.which("pwsh")
        if not shell:
            messagebox.showerror("PowerShell missing", "Install Windows PowerShell or PowerShell 7.")
            return
        args = [
            shell,
            "-NoProfile",
            "-NonInteractive",
            "-File",
            str(PACKAGER),
            "-InputPath",
            source,
            "-GameId",
            game_id,
            "-Title",
            title,
            "-ControlProfile",
            str(profile_path),
            "-Abis",
            ",".join(abis),
        ]
        self.build_button.configure(state=tk.DISABLED)
        self._append_log(f"\n> Packaging {title} ({game_id}) for {', '.join(abis)}\n")
        thread = threading.Thread(target=self._run_process, args=(args,), daemon=True)
        thread.start()

    def _run_process(self, args: list[str]) -> None:
        try:
            self.process = subprocess.Popen(
                args,
                cwd=ROOT,
                env=os.environ.copy(),
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                encoding="utf-8",
                errors="replace",
                bufsize=1,
            )
            assert self.process.stdout is not None
            for line in self.process.stdout:
                self.events.put(("line", line))
            self.events.put(("exit", self.process.wait()))
        except OSError as error:
            self.events.put(("error", str(error)))

    def _drain_events(self) -> None:
        while True:
            try:
                event, value = self.events.get_nowait()
            except queue.Empty:
                break
            if event == "line":
                self._append_log(str(value))
            elif event == "exit":
                self.build_button.configure(state=tk.NORMAL)
                self._append_log(
                    "\nPackaging finished successfully.\n"
                    if value == 0
                    else f"\nPackaging failed with exit code {value}.\n"
                )
            elif event == "error":
                self.build_button.configure(state=tk.NORMAL)
                self._append_log(f"\nCould not start PowerShell: {value}\n")
        self.after(100, self._drain_events)


def main() -> int:
    if not PACKAGER.is_file():
        print(f"Packager not found: {PACKAGER}", file=sys.stderr)
        return 2
    PackageWindow().mainloop()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
