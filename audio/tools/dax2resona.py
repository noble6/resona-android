#!/usr/bin/env python3
"""Turn a device's stock Dolby speaker calibration into Resona correction EQ.

    audio/tools/dax2resona.py vendor/etc/dolby/dax-default.xml > resona_speaker.json

Phone and tablet makers calibrate their speakers in Dolby's DAX tuning file.
This reads three things from it, all numbers about the speakers themselves:

- the "audio optimizer" curve per orientation, fitted with peaking filters
  whose summed response matches it (the factory calibration);
- the "regulator" limits: per band, the level where the speakers start to
  distort or buzz, and how far the regulator may pull a band down. Resona's
  speaker guard uses them. The speakers are the same in any orientation, so
  the tightest limit per band over all speaker tunings is kept;
- the "volume max" boost per profile: how much louder the maker plays the
  speakers at the top of the volume range, made safe by those limits.

Gains and levels in the file are 1/16 dB.

Output: {"tunings": {"speaker_landscape": {"orientation": "landscape",
          "preamp": dB, "sections": [[type, freq, gain, q], ...]}, ...},
         "guard": [[freq, limit dB, range dB], ...],
         "volmax_db": {"Music": dB, ...},
         "bass_src_high": Hz}
type 1 is a peaking filter (resona_shm.h CORR_PK).
"""
import json
import math
import sys
import xml.etree.ElementTree as ET

FS = 48000.0
ORIENT = {"0": "portrait", "1": "landscape", "2": "any"}


def peak_db(f, fc, gain, q):
    """Magnitude in dB at f of the RBJ peaking filter the engine designs."""
    a = 10 ** (gain / 40)
    w0 = 2 * math.pi * fc / FS
    al = math.sin(w0) / (2 * q)
    b = [1 + al * a, -2 * math.cos(w0), 1 - al * a]
    d = [1 + al / a, -2 * math.cos(w0), 1 - al / a]
    w = 2 * math.pi * f / FS
    z = complex(math.cos(w), -math.sin(w))
    num = b[0] + b[1] * z + b[2] * z * z
    den = d[0] + d[1] * z + d[2] * z * z
    return 20 * math.log10(abs(num / den))


def fit(freqs, target):
    n = len(freqs)
    qs = []
    for i, f in enumerate(freqs):
        lo = freqs[i - 1] if i else f / (freqs[1] / freqs[0])
        hi = freqs[i + 1] if i + 1 < n else f * (f / freqs[i - 1])
        bw = math.log2(hi / lo) / 2  # octaves to the neighbours, on average
        bw = min(max(bw, 0.3), 2.5)
        qs.append(math.sqrt(2 ** bw) / (2 ** bw - 1))
    gains = list(target)
    for _ in range(60):
        resp = [sum(peak_db(f, freqs[k], gains[k], qs[k]) for k in range(n)) for f in freqs]
        gains = [max(-12.0, min(12.0, g + 0.6 * (t - r))) for g, t, r in zip(gains, target, resp)]
    resp = [sum(peak_db(f, freqs[k], gains[k], qs[k]) for k in range(n)) for f in freqs]
    err = max(abs(t - r) for t, r in zip(target, resp))
    sections = [[1, f, round(g, 2), round(q, 3)] for f, g, q in zip(freqs, gains, qs) if abs(g) >= 0.1]
    return sections, err


def main():
    root = ET.parse(sys.argv[1]).getroot()
    out = {"tunings": {}, "guard": [], "volmax_db": {}, "bass_src_high": None}
    guard = {}
    for tu in root.iter("tuning"):
        if tu.get("endpoint_type") != "speaker":
            continue
        if [e.get("value") for e in tu.iter("regulator-enable")][:1] == ["true"]:
            for b in tu.iter("band_regulator"):
                hi, lo = int(b.get("threshold_high")), int(b.get("threshold_low"))
                if hi >= 0:
                    continue  # no limit below full scale in this band
                f = float(b.get("frequency"))
                lim, rng = hi / 16.0, (hi - lo) / 16.0
                if f not in guard or lim < guard[f][0]:
                    guard[f] = (lim, rng)
        enabled = [e.get("value") for e in tu.iter("audio-optimizer-enable")]
        bands = [(float(b.get("frequency")),
                  (int(b.get("gain_left")) + int(b.get("gain_right"))) / 32.0)
                 for b in tu.iter("band_optimizer")]
        if not bands or enabled[:1] != ["true"]:
            continue
        freqs = [f for f, _ in bands]
        target = [g for _, g in bands]
        sections, err = fit(freqs, target) if any(abs(t) >= 0.1 for t in target) else ([], 0.0)
        out["tunings"][tu.get("name")] = {
            "orientation": ORIENT.get(tu.get("orientation"), "any"),
            # The curve only cuts on ruan; leave headroom for any boost.
            "preamp": round(-max(0.0, max(target)), 2) + 0.0,
            "sections": sections,
            "fit_error_db": round(err, 2),
        }
        for vb in tu.iter("virtual-bass-src-freqs"):
            out["bass_src_high"] = float(vb.get("frequency_high"))
    out["guard"] = [[f, round(l, 2), round(r, 2)] for f, (l, r) in sorted(guard.items())]
    for prof in root.iter("profile"):
        for ep in prof.iter("endpoint_type"):
            if ep.get("id") != "speaker":
                continue
            for v in ep.iter("volmax-boost"):
                out["volmax_db"][prof.get("name")] = round(int(v.get("value")) / 16.0, 2)
    json.dump(out, sys.stdout, indent=1)
    sys.stdout.write("\n")


if __name__ == "__main__":
    main()
