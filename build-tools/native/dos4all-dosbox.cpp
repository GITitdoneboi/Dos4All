// SPDX-License-Identifier: GPL-2.0-or-later
#define DOSBOX_Init DOSBOX_Init_original
#include "../../dosbox/src/dosbox.cpp"
#undef DOSBOX_Init

void DOSBOX_Init(void) {
    DOSBOX_Init_original();
    Section_prop *section = static_cast<Section_prop *>(control->GetSection("midi"));
    const char *devices[] = {"default", "win32", "alsa", "oss", "coreaudio",
                            "coremidi", "none", "fluidsynth", 0};
    for (int i = 0; section->Get_prop(i); ++i) {
        if (section->Get_prop(i)->propname == "mididevice") {
            section->Get_prop(i)->Set_values(devices);
            return;
        }
    }
    E_Exit("FluidSynth: MIDI device property is unavailable");
}
