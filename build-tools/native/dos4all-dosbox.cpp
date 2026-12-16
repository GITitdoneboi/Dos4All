// SPDX-License-Identifier: GPL-2.0-or-later
#define DOSBOX_Init DOSBOX_Init_original
#include "../../dosbox/src/dosbox.cpp"
#undef DOSBOX_Init
#include "dos_system.h"

static void DOS4All_Programs(Section *) {
    // Original DOS4All probe: INT 21h/35h guards INT 33h/0000h, then exits
    // with 0 for an installed mouse driver or 1 for an absent/IRET vector.
    // Interface reference: https://www.ctyme.com/intr/rb-5956.htm
    static Bit8u mouse_check[] = {
        0xb8,0x33,0x35,           // mov ax,3533h
        0xcd,0x21,                // int 21h: ES:BX = INT 33h vector
        0x8c,0xc0,0x09,0xd8,     // mov ax,es; or ax,bx
        0x74,0x14,                // jz absent
        0x26,0x80,0x3f,0xcf,     // cmp byte [es:bx],0cfh
        0x74,0x0e,                // je absent
        0x31,0xc0,0xcd,0x33,     // xor ax,ax; int 33h
        0x3d,0xff,0xff,0x75,0x05,// cmp ax,0ffffh; jne absent
        0xb8,0x00,0x4c,0xcd,0x21,// mov ax,4c00h; int 21h
        0xb8,0x01,0x4c,0xcd,0x21 // absent: mov ax,4c01h; int 21h
    };
    VFILE_Register("MOUSECHK.COM", mouse_check, sizeof(mouse_check));
}

void DOSBOX_Init(void) {
    DOSBOX_Init_original();
    control->GetSection("dosbox")->AddInitFunction(&DOS4All_Programs);
    Section_prop *section = static_cast<Section_prop *>(control->GetSection("midi"));
    const char *devices[] = {"default", "win32", "alsa", "oss", "coreaudio",
                            "coremidi", "none", "fluidsynth", "mt32", 0};
    for (int i = 0; section->Get_prop(i); ++i) {
        if (section->Get_prop(i)->propname == "mididevice") {
            section->Get_prop(i)->Set_values(devices);
            return;
        }
    }
    E_Exit("FluidSynth: MIDI device property is unavailable");
}
