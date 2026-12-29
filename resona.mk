# Resona sound engine and app. Inherit from the device:
#   $(call inherit-product, vendor/resona/resona.mk)
# register the effect in the device's audio_effects.xml (see
# audio/audio_effects.xml.example), and optionally install a speaker
# calibration made by audio/tools/dax2resona.py:
#   RESONA_SPEAKER_TUNING := path/to/speaker.json

PRODUCT_PACKAGES += \
    Resona \
    libresonafx

ifneq ($(RESONA_SPEAKER_TUNING),)
PRODUCT_COPY_FILES += \
    $(RESONA_SPEAKER_TUNING):$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/resona/speaker.json
endif
