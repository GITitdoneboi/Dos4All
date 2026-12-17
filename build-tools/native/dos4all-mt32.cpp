// SPDX-License-Identifier: GPL-2.0-or-later
#include <mt32emu/c_interface/c_interface.h>

static mt32emu_context mt32_synth = 0;
static MixerChannel *mt32_channel = 0;

static bool MT32_Fail(const char *message) {
    client_error("panic", message);
    E_Exit("%s", message);
    return false;
}

static void MT32_Render(Bitu frames) {
    Bit16s samples[2048];
    while (frames) {
        const Bitu count = frames > 1024 ? 1024 : frames;
        mt32emu_render_bit16s(mt32_synth, samples, count);
        mt32_channel->AddSamples_s16(count, samples);
        frames -= count;
    }
}

class MidiHandler_mt32 : public MidiHandler {
public:
    const char *GetName(void) { return "mt32"; }
    bool Open(const char *configuration) {
        Section_prop *section = static_cast<Section_prop *>(control->GetSection("midi"));
        if (strcasecmp(section->Get_string("mididevice"), "mt32")) return false;
        // CONFIG changes the device without clearing FluidSynth's app-managed bank setting.
        if (configuration && *configuration && strcmp(configuration, ".jsdos/dos4all-selected.sf2"))
            return MT32_Fail("MT-32: unsupported MIDI configuration; ROMs must be selected in Dos4All");
        if (configuration && *configuration)
            LOG_MSG("MT-32: using selected ROMs; the inactive General MIDI SoundFont setting is not used");
        mt32emu_report_handler_i handler = {};
        mt32_synth = mt32emu_create_context(handler, 0);
        if (!mt32_synth) return MT32_Fail("MT-32: cannot allocate synthesizer");
        const mt32emu_return_code control_result =
            mt32emu_add_rom_file(mt32_synth, ".jsdos/dos4all-mt32-control.rom");
        if (control_result != MT32EMU_RC_ADDED_CONTROL_ROM) {
            Close();
            return MT32_Fail(control_result == MT32EMU_RC_FILE_NOT_FOUND || control_result == MT32EMU_RC_FILE_NOT_LOADED
                ? "MT-32: control ROM is missing or unreadable"
                : "MT-32: invalid or unsupported control ROM");
        }
        const mt32emu_return_code pcm_result =
            mt32emu_add_rom_file(mt32_synth, ".jsdos/dos4all-mt32-pcm.rom");
        if (pcm_result != MT32EMU_RC_ADDED_PCM_ROM) {
            Close();
            return MT32_Fail(pcm_result == MT32EMU_RC_FILE_NOT_FOUND || pcm_result == MT32EMU_RC_FILE_NOT_LOADED
                ? "MT-32: PCM ROM is missing or unreadable"
                : "MT-32: invalid or unsupported PCM ROM");
        }
        const int rate = static_cast<Section_prop *>(control->GetSection("mixer"))->Get_int("rate");
        mt32emu_set_stereo_output_samplerate(mt32_synth, rate);
        if (mt32emu_open_synth(mt32_synth) != MT32EMU_RC_OK) {
            Close();
            return MT32_Fail("MT-32: cannot initialize the selected ROM pair");
        }
        mt32_channel = MIXER_AddChannel(MT32_Render, rate, "MT32");
        mt32_channel->Enable(true);
        return true;
    }
    void Close(void) {
        if (mt32_channel) {
            mt32_channel->Enable(false);
            MIXER_DelChannel(mt32_channel);
            mt32_channel = 0;
        }
        if (mt32_synth) {
            mt32emu_free_context(mt32_synth);
            mt32_synth = 0;
        }
    }
    void PlayMsg(Bit8u *message) {
        mt32_channel->FillUp();
        const Bit8u length = MIDI_evt_len[message[0]];
        if (message[0] >= 0xf8) {
            mt32emu_parse_stream(mt32_synth, message, 1);
            return;
        }
        const Bit32u data = message[0] | (length > 1 ? message[1] << 8 : 0) |
                            (length > 2 ? message[2] << 16 : 0);
        if (mt32emu_play_msg(mt32_synth, data) != MT32EMU_RC_OK)
            MT32_Fail("MT-32: MIDI message queue failed");
    }
    void PlaySysex(Bit8u *message, Bitu length) {
        mt32_channel->FillUp();
        if (mt32emu_play_sysex(mt32_synth, message, length) != MT32EMU_RC_OK)
            MT32_Fail("MT-32: MIDI system-exclusive message queue failed");
    }
};

static MidiHandler_mt32 mt32_handler;
