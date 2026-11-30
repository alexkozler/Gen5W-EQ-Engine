# Settings

[Wiki home](README.md) · [EQ page](eq-page.md) · [Positional Sound](positional-sound.md) ·
[Status and Diagnostics](status-and-diagnostics.md) · [Troubleshooting](troubleshooting.md)

![The Settings page](../images/settings.png)

## Sound

| Setting | What it does |
|---|---|
| **Equalizer** | The same switch as EQ on the EQ page. Off passes the audio through untouched |
| **Clip guard** | The same switch as on the EQ page |
| **48 kHz output** | On by default. Runs Android's main output at 48 kHz, so that Android Auto's music is not resampled. The line under it says what was measured, that CarPlay has the link, or what went wrong. [How it works](48khz-and-converter.md) |
| **Audio converter** | Stock, High or Very high (the default). Used for Bluetooth audio, and for Android Auto's music only while the output is at 44.1 kHz. [Compared](48khz-and-converter.md#the-converters-compared) |

**48 kHz output** switches within a few seconds and restarts nothing. If music is playing, there is
one short gap. CarPlay does not use it: CarPlay plays at the rate the phone sends.

**The converter** asks "Restart audio now" or "Later" (from the next audio restart or car start). A
restart is a few seconds of silence: parked only. Audio converted with Very high plays 1.6 dB
quieter, so that the conversion cannot overflow.

## EQ Engine

| Setting | What it does |
|---|---|
| **EQ Engine** | The master switch. Off stops the EQ and 48 kHz output, and from the next start the sound is completely stock until you turn it back on |
| **EQ on CarPlay** | On by default. Off: CarPlay is flat at once, and EQ Engine leaves the CarPlay app at the next car start. On: from the next car start, or at once when it was on at this car start. [How it works](carplay.md) |
| **Restart Android audio** | Restarts Android's audio server: a few seconds of silence. Needed only when a message asks for it. **Parked only, never while reversing** |
| **Factory sound settings** | Opens the car's own tone, fader and balance page. Set Bass, Midrange and Treble to Center so that EQ Engine is the only tone control |

### Which switch turns what off

| You want | Use |
|---|---|
| To compare with and without the EQ | **EQ** on the EQ page (instant) |
| 48 kHz and the better converter, but no EQ | **Equalizer** off, everything else on ([details](48khz-and-converter.md#using-it-for-48-khz-only)) |
| CarPlay left alone | **EQ on CarPlay** off, then restart the car |
| Completely stock sound, EQ Engine still installed | **EQ Engine** off, then restart the car |
| EQ Engine gone | [Uninstall it](../README.md#turning-it-off-and-uninstalling) |

### Turning EQ Engine back on

Off and on within one car start: Android's audio still has EQ Engine, and the EQ is back within
seconds. If Android's audio was started while EQ Engine was off, EQ Engine loads at the next car
start; the app offers to restart Android's audio now instead ("EQ Engine is on from the next car
start"). It never does that by itself.
