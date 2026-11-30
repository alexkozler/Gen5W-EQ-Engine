# 48 kHz and the converter

[Wiki home](README.md) · [EQ page](eq-page.md) · [Positional Sound](positional-sound.md) · [Settings](settings.md) ·
[Status and Diagnostics](status-and-diagnostics.md) · [Troubleshooting](troubleshooting.md)

**On a stock car**, Android Auto sends its music at 48,000 samples a second and the factory
software runs Android's main output at 44,100, so Android converts every sample. The factory
software does not choose a converter, so Android 4.4 uses its simplest one, linear interpolation,
which has no low-pass filter. Measured with Android 4.4's own code on a PC:
- the treble drops: -1.3 dB at 10 kHz, -3.3 dB at 16 kHz, -5.3 dB at 20 kHz;
- every treble tone gets a false tone 3.9 kHz below it, unrelated to the music's harmonics: 23 dB
  below a 10 kHz tone (at 6.1 kHz), 12 dB below a 16 kHz tone (at 12.1 kHz) and 6 dB below a
  20 kHz tone (at 16.1 kHz).

Treble in music is usually much quieter than the midrange, so the false tones are too; how audible
they are has not been measured. [All the converters compared](#the-converters-compared).

**With EQ Engine**, the output and the hardware link behind it run at 48 kHz while the car runs,
so Android Auto's music is not converted at all:
- with Android's own run-time setting: nothing in `/system` changes and the audio server is not
  restarted for it;
- accepted only if Android, the audio driver and the rate the hardware really takes (counted by
  the kernel) all say 48,000, and checked again whenever music starts. Otherwise it goes back to
  44.1 kHz.

This is for what plays through Android (Android Auto, Bluetooth audio). CarPlay does not go
through Android's audio server: the CarPlay app opens the speaker link at the rate of the stream
it plays, 44.1 or 48 kHz, so its music is never converted and needs no switch.

On the Ioniq 5 the link ran at 47,995-48,004 frames a second, at the right pitch, with no
clicks.

## Using it for 48 kHz only

Switch the EQ off (EQ page, or Settings > Equalizer). The filter then passes the audio through
bit-exact, while the 48 kHz output and the converter work as before. Leave Settings > 48 kHz
output on and the converter on Very high (both defaults), and keep Settings > EQ Engine on (it is
the master switch). Status > Output should say "48 kHz, unconverted" while Android Auto plays.
With the EQ off, CarPlay's music is passed through untouched too.

## How the switch works

- The factory driver ignores the rate asked for when an output opens, but follows Android's
  run-time `sampling_rate` setting while its stream is active.
- **While nothing plays** (at a car start or after an audio restart), a small helper plays a few
  seconds of silence so the link runs. It asks for no audio focus, so nothing is paused or
  ducked. EQ Engine switches during it, and the music then starts at 48 kHz with no gap.
- **While music plays**, it switches at once, with one short gap.
- **Android 4.4 can leave audio tracks on a freed buffer** at a rate change, which can silence
  them. For every change EQ Engine holds each audio session of the main output with a disabled
  copy of its filter, so Android moves its tracks along, then checks every track's buffer.
  Without the hold, no change is made.
- **Fallbacks:**
  - a switch the link does not follow is put back within about 3 s, with the tracks held;
  - anything that disagrees goes back to 44.1 kHz;
  - an audio server crash within 20 s of a switch turns the setting off;
  - EQ Engine never restarts the audio server for this, and does not switch while CarPlay (or any
    other app) plays to the speaker link directly.

## The converters compared

The converter choice (Settings) applies to what Android converts between 44.1 and 48 kHz:
- Bluetooth audio while the output is at 48 kHz;
- Android Auto's music whenever the output is at 44.1 kHz (on a stock car, always).

In Android 4.4's code the choice applies only between those two rates. Everything else Android
converts, such as voice and navigation prompts at 16 or 22.05 kHz, always gets its linear
converter, as on a stock car. CarPlay is never converted.

Measured with Android 4.4's own converter code on a PC, relative to each converter's gain.
"False tones and noise" is everything in the output except the tone itself, relative to the tone.

48 → 44.1 kHz (Android Auto's music at a 44.1 kHz output):

| Converter | Level at 10 / 16 / 20 kHz | False tones and noise, 10 / 20 kHz tone |
|---|---|---|
| Stock (Android's default: linear interpolation) | -1.3 / -3.3 / -5.3 dB | -22 / -6 dB |
| High | 0.0 / -3.5 / -16.7 dB | -89 / -74 dB |
| **Very high** (EQ Engine's default) | 0.0 / 0.0 / 0.0 dB | -91 / -92 dB |

44.1 → 48 kHz (Bluetooth audio at EQ Engine's 48 kHz output; a stock car never does this):

| Converter | Level at 10 / 16 / 20 kHz | False tones and noise, 10 / 20 kHz tone |
|---|---|---|
| Stock | -1.5 / -3.9 / -6.3 dB | -20 / -3 dB |
| High | 0.0 / -1.2 / -10.0 dB | -87 / -30 dB |
| **Very high** | 0.0 / 0.0 / -3.2 dB | -91 / -87 dB |

- **Stock** has no low-pass filter: each tone also comes out 3.9 kHz away (lower at 48 → 44.1,
  higher at 44.1 → 48). **High** has one but rolls off above about 12 kHz. **Very high** is
  Android's very-high-quality converter with EQ Engine's own filter tables (a Kaiser-windowed
  sinc, 40 taps a side, 512 phases).
- **Prompts** (linear, whatever the choice): a 16 kHz voice comes out 2.9 dB down at 5 kHz, with a
  false tone at 11 kHz 14 dB below it.
- **Headroom:** the tables have -1.6 dB of gain, so the conversion cannot overflow. In the car's
  logs, High let 588-1664 clipped samples through per 30 s of music; Very high let none. Stock
  cannot overshoot (linear interpolation stays between neighbouring samples).
- **Cost:** about 1.6% more of one core than High, on the car.
- **Fallbacks:** if the tables fail their checksum, Android uses High, bit for bit. Each
  unexpected audio server restart steps the choice down one level and keeps it.
