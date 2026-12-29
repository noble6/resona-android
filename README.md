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

## License

GPL-3.0-or-later (engine and effect). The app's UI helpers are Apache-2.0.
