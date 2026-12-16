// SPDX-License-Identifier: GPL-2.0-or-later
#include "../../dosbox/src/gui/midi.cpp"
#include "control.h"
#include "mixer.h"
#include <protocol.h>
#include <fluidsynth.h>

static fluid_synth_t *soundfont_synth = 0;
static MixerChannel *soundfont_channel = 0;

static void SoundFont_Log(int level, const char *message, void *) {
    if (level == FLUID_WARN) client_warn("fluidsynth", message);
    else client_error("fluidsynth", message);
}

static bool SoundFont_Fail(const char *message) {
    client_error("panic", message);
    E_Exit("%s", message);
    return false;
}

static void SoundFont_Render(Bitu frames) {
    Bit16s samples[2048];
    while (frames) {
        const Bitu count = frames > 1024 ? 1024 : frames;
        if (fluid_synth_write_s16(soundfont_synth, count, samples, 0, 2, samples, 1, 2) != FLUID_OK) {
            SoundFont_Fail("FluidSynth: sound rendering failed");
            return;
        }
        soundfont_channel->AddSamples_s16(count, samples);
        frames -= count;
    }
}

class MidiHandler_soundfont : public MidiHandler {
    fluid_settings_t *settings;
public:
    MidiHandler_soundfont() : settings(0) {}
    const char *GetName(void) { return "fluidsynth"; }
    bool Open(const char *configuration) {
        Section_prop *section = static_cast<Section_prop *>(control->GetSection("midi"));
        // Never become the default device through DOSBox's fallback handler walk.
        if (strcasecmp(section->Get_string("mididevice"), "fluidsynth")) return false;
        if (!configuration || !*configuration)
            return SoundFont_Fail("FluidSynth: select a local SF2 sound bank in game settings");
        fluid_set_log_function(FLUID_PANIC, SoundFont_Log, 0);
        fluid_set_log_function(FLUID_ERR, SoundFont_Log, 0);
        fluid_set_log_function(FLUID_WARN, SoundFont_Log, 0);
        settings = new_fluid_settings();
        if (!settings) return SoundFont_Fail("FluidSynth: cannot allocate sound bank settings");
        const int rate = static_cast<Section_prop *>(control->GetSection("mixer"))->Get_int("rate");
        if (fluid_settings_setnum(settings, "synth.sample-rate", rate) != FLUID_OK ||
            fluid_settings_setint(settings, "synth.polyphony", 128) != FLUID_OK) {
            Close();
            return SoundFont_Fail("FluidSynth: cannot configure sound bank renderer");
        }
        soundfont_synth = new_fluid_synth(settings);
        if (!soundfont_synth || fluid_synth_sfload(soundfont_synth, configuration, 1) < 0) {
            Close();
            return SoundFont_Fail("FluidSynth: cannot load selected SF2 sound bank; choose a valid local bank in game settings");
        }
        soundfont_channel = MIXER_AddChannel(SoundFont_Render, rate, "SOUNDFONT");
        soundfont_channel->Enable(true);
        return true;
    }
    void Close(void) {
        if (soundfont_channel) {
            soundfont_channel->Enable(false);
            MIXER_DelChannel(soundfont_channel);
            soundfont_channel = 0;
        }
        if (soundfont_synth) {
            delete_fluid_synth(soundfont_synth);
            soundfont_synth = 0;
        }
        if (settings) {
            delete_fluid_settings(settings);
            settings = 0;
        }
    }
    void PlayMsg(Bit8u *message) {
        if (message[0] == 0xff) {
            fluid_synth_system_reset(soundfont_synth);
            return;
        }
        const int channel = message[0] & 15;
        switch (message[0] & 0xf0) {
        case 0x80: fluid_synth_noteoff(soundfont_synth, channel, message[1]); break;
        case 0x90: fluid_synth_noteon(soundfont_synth, channel, message[1], message[2]); break;
        case 0xa0: fluid_synth_key_pressure(soundfont_synth, channel, message[1], message[2]); break;
        case 0xb0: fluid_synth_cc(soundfont_synth, channel, message[1], message[2]); break;
        case 0xc0:
            if (fluid_synth_program_change(soundfont_synth, channel, message[1]) != FLUID_OK)
                SoundFont_Fail("FluidSynth: selected bank does not provide the requested MIDI program");
            break;
        case 0xd0: fluid_synth_channel_pressure(soundfont_synth, channel, message[1]); break;
        case 0xe0: fluid_synth_pitch_bend(soundfont_synth, channel, message[1] | (message[2] << 7)); break;
        }
    }
    void PlaySysex(Bit8u *message, Bitu length) {
        if (length >= 2 && message[0] == 0xf0 && message[length - 1] == 0xf7 &&
            fluid_synth_sysex(soundfont_synth, reinterpret_cast<char *>(message + 1),
                              length - 2, 0, 0, 0, 0) != FLUID_OK)
            SoundFont_Fail("FluidSynth: MIDI system-exclusive message failed");
    }
};

static MidiHandler_soundfont soundfont_handler;

#include "dos4all-mt32.cpp"
