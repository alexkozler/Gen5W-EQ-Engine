#!/usr/bin/env python3
"""
Where the Loudness presets' numbers come from (app/src/com/eqengine/app/Loudness.java).

They are calculated, not measured in any car: ISO 226 (normal
equal-loudness-level contours) says how loud each frequency must be to sound as loud as a 1 kHz
tone, so it also says how much bass and treble go missing when the same music plays quieter. For
music 5, 10 and 15 dB quieter than a reference of 80 phon this works out the missing part, and
fits the filter's two shelves to it.

- The low shelf is fitted from 40 Hz to 1 kHz (its gain and midpoint).
- The high shelf is fitted from 1 to 12.5 kHz, the highest frequency in the standard. Its gain is
  the standard's own figure at 12.5 kHz, so nothing is guessed above it; only its midpoint is fitted.
- Gains in the app's 0.5 dB steps; one midpoint for the three presets, from the app's choices.

What is NOT known is how many dB one step of the car's volume is (the steps are not equal). The
presets' two volumes, LOW and NORMAL below, only place them on the volume scale: they are about what
suited one car, the same for the three presets.

    python3 tools/loudness/iso226_presets.py            # the calculation
    python3 tools/loudness/iso226_presets.py --check app/src/com/eqengine/app/Loudness.java

Constants: the parameter tables of ISO 226:2003 and ISO 226:2023 as published; the calculation
uses 2023 and prints what 2003 gives.
"""
import math
import re
import sys

F = [20, 25, 31.5, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1000, 1250, 1600, 2000, 2500, 3150,
     4000, 5000, 6300, 8000, 10000, 12500]
TF = [78.5, 68.7, 59.5, 51.1, 44.0, 37.5, 31.5, 26.5, 22.1, 17.9, 14.4, 11.4, 8.6, 6.2, 4.4, 3.0, 2.2, 2.4, 3.5, 1.7,
      -1.3, -4.2, -6.0, -5.4, -1.5, 6.0, 12.6, 13.9, 12.3]
# ISO 226:2003: the exponent, the transfer function's level, the threshold of hearing
A03 = [0.532, 0.506, 0.480, 0.455, 0.432, 0.409, 0.387, 0.367, 0.349, 0.330, 0.315, 0.301, 0.288, 0.276, 0.267, 0.259,
       0.253, 0.250, 0.246, 0.244, 0.243, 0.243, 0.243, 0.242, 0.242, 0.245, 0.254, 0.271, 0.301]
U03 = [-31.6, -27.2, -23.0, -19.1, -15.9, -13.0, -10.3, -8.1, -6.2, -4.5, -3.1, -2.0, -1.1, -0.4, 0.0, 0.3, 0.5, 0.0,
       -2.7, -4.1, -1.0, 1.7, 2.5, 1.2, -2.1, -7.1, -11.2, -10.7, -3.1]
# ISO 226:2023 (its threshold at 20 Hz is 0.4 dB lower)
A23 = [0.635, 0.602, 0.569, 0.537, 0.509, 0.482, 0.456, 0.433, 0.412, 0.391, 0.373, 0.357, 0.343, 0.330, 0.320, 0.311,
       0.303, 0.300, 0.295, 0.292, 0.290, 0.290, 0.289, 0.289, 0.289, 0.293, 0.303, 0.323, 0.354]
U23 = [-31.5, -27.2, -23.1, -19.3, -16.1, -13.1, -10.4, -8.2, -6.3, -4.6, -3.2, -2.1, -1.2, -0.5, 0.0, 0.4, 0.5, 0.0,
       -2.7, -4.2, -1.2, 1.4, 2.3, 1.0, -2.3, -7.2, -11.2, -10.9, -3.5]
T23 = [78.1] + TF[1:]

REF = 80.0                       # phon: the normal volume's loudness
PRESETS = [("Gentle", 5), ("Moderate", 10), ("Strong", 15)]    # dB quieter than that
LOW_HZ, HIGH_HZ = [60, 80, 100, 120, 150, 200], [6000, 8000, 10000, 12000]   # the app's choices
LOW, NORMAL = 3, 12              # the presets' car volumes, about what suited one car (see above)
RATE = 48000.0


def level03(i, phon):
    a, u, t = A03[i], U03[i], TF[i]
    af = 4.47e-3 * (10 ** (0.025 * phon) - 1.15) + (0.4 * 10 ** ((t + u) / 10 - 9)) ** a
    return 10 / a * math.log10(af) - u + 94


def level23(i, phon):
    a, u, t = A23[i], U23[i], T23[i]
    return 10 / a * math.log10(4e-10 ** (0.3 - a) * (10 ** (0.03 * phon) - 10 ** 0.072) + 10 ** (a * (t + u) / 10)) - u


def missing(level, drop, ref=REF):
    """dB to add at each frequency so that music drop dB quieter keeps the balance it has at ref."""
    return [level(i, ref - drop) - level(i, ref) + drop for i in range(len(F))]


def shelf_db(high, f0, gain, f):
    """The filter's own shelf (native/eqengine.c shelf(): slope S = 1) at f, dB."""
    a = 10 ** (gain / 40)
    w0 = 2 * math.pi * f0 / RATE
    cw, sa = math.cos(w0), 2 * math.sqrt(a) * math.sin(w0) / 2 * math.sqrt(2)
    s = -1 if high else 1
    b = (a * ((a + 1) - s * (a - 1) * cw + sa), s * 2 * a * ((a - 1) - s * (a + 1) * cw), a * ((a + 1) - s * (a - 1) * cw - sa))
    d = ((a + 1) + s * (a - 1) * cw + sa, -s * 2 * ((a - 1) + s * (a + 1) * cw), (a + 1) + s * (a - 1) * cw - sa)
    z = complex(math.cos(2 * math.pi * f / RATE), -math.sin(2 * math.pi * f / RATE))
    return 20 * math.log10(abs((b[0] + b[1] * z + b[2] * z * z) / (d[0] + d[1] * z + d[2] * z * z)))


LO = [i for i in range(len(F)) if 40 <= F[i] <= 1000]
HI = [i for i in range(len(F)) if F[i] >= 1000]


def rms(high, f0, gain, want, idx):
    return math.sqrt(sum((shelf_db(high, f0, gain, F[i]) - want[i]) ** 2 for i in idx) / len(idx))


def fit(level):
    wants = [missing(level, d) for _, d in PRESETS]
    tops = [round(w[-1] * 2) / 2 for w in wants]
    best = None
    for hz in LOW_HZ:
        g = [min((k * 0.5 for k in range(1, 31)), key=lambda x: rms(0, hz, x, w, LO)) for w in wants]
        e = sum(rms(0, hz, g[n], w, LO) ** 2 for n, w in enumerate(wants))
        if best is None or e < best[0]:
            best = (e, hz, g)
    high = min(HIGH_HZ, key=lambda hz: sum(rms(1, hz, tops[n], w, HI) ** 2 for n, w in enumerate(wants)))
    rows = []
    for n, (name, drop) in enumerate(PRESETS):
        rows.append((name, drop, best[2][n], tops[n], rms(0, best[1], best[2][n], wants[n], LO), rms(1, high, tops[n], wants[n], HI)))
    return best[1], high, rows


def volumes(drop):
    """The preset's two volumes: low (all of it at or below) and normal (nothing from there up)."""
    return LOW, NORMAL


def main():
    if len(sys.argv) == 3 and sys.argv[1] == "--check":
        low, high, rows = fit(level23)
        t = open(sys.argv[2], encoding="utf-8").read()
        want = ", ".join("{%d, %d, %d, %d}" % ((round(r[2] * 100), round(r[3] * 100)) + volumes(r[1])) for r in rows)
        got = re.search(r"PRESETS = \{(.*?)\};", t)
        hz = [int(re.search(r"PRESET_%s_HZ = (\d+)" % n, t).group(1)) for n in ("BASS", "TREBLE")]
        ok = got and got.group(1) == want and hz == [low, high]
        print("Loudness presets match the ISO 226 calculation" if ok else
              "Loudness presets differ: calculated %s at %d and %d Hz, in the app %s at %s" % (want, low, high, got and got.group(1), hz))
        return 0 if ok else 1
    diff = [level23(i, p) - level03(i, p) for i in range(len(F)) for p in range(20, 91, 5) if F[i] <= 4000 or p <= 80]
    print("1 kHz at 40, 60, 80 phon: %s dB; 2023 minus 2003: %.2f to %+.2f dB" % (
        ", ".join("%.1f" % level23(17, p) for p in (40, 60, 80)), min(diff), max(diff)))
    for nm, lv in (("ISO 226:2023", level23), ("ISO 226:2003", level03)):
        low, high, rows = fit(lv)
        print("%s: low shelf %d Hz, high shelf %d Hz" % (nm, low, high))
        for name, drop, gl, gh, el, eh in rows:
            print("  %-8s %d dB quieter: bass +%.1f dB (rms error %.2f, 40 Hz-1 kHz), treble +%.1f dB (%.2f, 1-12.5 kHz); volumes %d and %d"
                  % ((name, drop, gl, el, gh, eh) + volumes(drop)))
    low, high, rows = fit(level23)
    print("dB wanted / given, ISO 226:2023:")
    show = [F.index(x) for x in (31.5, 63, 100, 200, 400, 1000, 4000, 8000, 10000, 12500)]
    print("           " + "".join("%12s" % ("%g Hz" % F[i]) for i in show))
    for name, drop, gl, gh, _, _ in rows:
        w = missing(level23, drop)
        print("  %-9s" % name + "".join("%12s" % ("%.1f / %.1f" % (w[i], shelf_db(0, low, gl, F[i]) + shelf_db(1, high, gh, F[i]))) for i in show))
    return 0


if __name__ == "__main__":
    sys.exit(main())
