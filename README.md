# Resona for Android

The [Resona](https://github.com/noble6/resona) sound engine as an open
Android audio effect, with its own app. No proprietary blobs, no extra
services: the same DSP as Resona for Linux, running on the output mix.

| Directory | What |
| --- | --- |
| `audio/` | `libresonafx`: the Resona engine (`audio/resona/`, synced unmodified from noble6/resona) as an audio effect library |
| `audio/tools/` | `dax2resona.py`: turns a stock speaker tuning into a Resona speaker calibration |
| `audio/tests/` | host tests for the effect core and the HAL glue |
| `app/` | Resona app: on/off, profiles, 10 band EQ, effects, hardware info, Quick Settings tile |

## Using it in a ROM

Sync this repo to `vendor/resona`, then in the device:

    RESONA_SPEAKER_TUNING := $(LOCAL_PATH)/configs/resona/speaker.json
    $(call inherit-product-if-exists, vendor/resona/resona.mk)

and register the effect in the device's `audio_effects.xml`:

    <library name="resona" path="libresonafx.so"/>
    <effect name="resona" library="resona" uuid="2f3c6d81-5b0e-4c7a-9e14-5245534f4e41"/>

The app is a platform signed system app. It keeps Resona on the output mix
from boot and replaces AudioFX and MusicFX. A device can ship a calibration
per hardware SKU as `speaker_<ro.boot.product.hardware.sku>.json`.

Resona does not need Strand; the two are separate.

## How it works

The Resona sound engine (github.com/noble6/resona), the same DSP as Resona
for Linux, as an open audio effect on the output mix: spatial HRTF, DeepBass,
Intelligent EQ, Clarity, Voice Focus, 3D Stage, Ambience, Tube Warmth, Smart
Leveler, Adaptive Loudness, 10-band EQ, correction EQ and a lookahead limiter.

- `audio/resona/` is the engine, copied unmodified (`audio/sync-resona.sh`).
  `audio/effect/` wraps it as an effect library: parameters go through the
  engine's lock-free control block, so the audio thread never waits, and a
  rebuild (sample rate change) passes audio through instead of blocking.
- No proprietary blobs and no extra HAL service: one library loaded by the
  audio effect HAL. Turning Resona off releases the effect, so offloaded
  playback comes back.
- The app keeps the effect on the output mix from boot, follows the output
  (speaker, headphones, external), sends the stream volume for the
  level-aware stages, and recreates the effect if audioserver restarts.
  Profiles and per-device memory match Resona on Linux; Auto picks Music,
  Movie, Gaming or Voice from what is playing.
- Built-in speakers get the small-driver tuning (psychoacoustic bass, gentle
  low shelf, 1 dB more limiter headroom).
- Factory speaker calibration: phone and tablet makers calibrate their
  speakers in the stock Dolby tuning file. `audio/tools/dax2resona.py` reads
  only that calibration curve (per orientation) from `dax-default.xml` and
  fits Resona correction filters to it; the device installs the result as
  `/system_ext/etc/resona/speaker.json` (a variant with different
  speakers ships `speaker_<sku>.json`, picked by
  `ro.boot.product.hardware.sku`). Resona applies it on the
  built-in speakers, switching with orientation, and runs DeepBass in the band
  the calibration hands to virtual bass. No Dolby code or library is used.
- Hardware: the screen shows the output, its formats, rates and channels, the
  mixer rate, the Bluetooth codec, and for USB DACs a Hi-Res switch that runs
  the mixer at the DAC's highest rate (Resona keeps working).
- Clear speaker: a 165 Hz tone at full volume for 30 seconds on the built-in
  speakers pushes dust and water out of the grille; the media volume goes
  back afterwards, and it stops if headphones or Bluetooth take over.

Tests: `make -C audio/tests` (limiter ceiling, garbage input, threads, CPU),
`make -C audio/tests tsan`, `asan`, and `glue` (loads the library like the
audio HAL; needs AOSP headers), `audio/tests/check_params.py`.
Measured on the host: all effects on, 48 kHz stereo, about 1% of one core.

## License

GPL-3.0-or-later (engine and effect). The app's UI helpers are Apache-2.0;
the app as a whole is distributed under the GPL-3.0.

- Resona: noble6 and rajdeep-3305, https://github.com/noble6/resona
- Lunaris Dolby (hardware/dolby, nekoshirro and contributors): reference for
  how a ROM ships a system sound app on the output mix. No code is used.
