# Status and Diagnostics

[Wiki home](README.md) · [EQ page](eq-page.md) · [Positional Sound](positional-sound.md) ·
[Settings](settings.md) · [Troubleshooting](troubleshooting.md)

## Status

![The Status page](../images/status.png)

A **red dot** on Status in the rail means that the boot step refused, crashed or failed, or that Android
does not have EQ Engine's filter. [What to do](troubleshooting.md#the-eq-is-not-active-at-all).

| Tile | What it says |
|---|---|
| **Boot Step** | Whether EQ Engine's start-up step is in place. "Applied, confirmed" is normal; "confirmed" comes about 45 s after the start-up step. "Refused", "Off", "Crashed" and "Error" come with the reason. **Strikes** counts starts in a row that were never confirmed good; two turn EQ Engine off. **Unexpected restarts** counts the audio server's in this start |
| **EQ Filter** | "On all music", "On CarPlay's music", "Connected, EQ off", "CarPlay, EQ off for now" (Siri, a call, or a switch is off), "Restart the car" (just installed), or "Not connected" with the reason. Below it: since when, and the EQ in use |
| **Output** | The rate the music leaves at (next table) |
| **Processing** | What the filter costs, as a share of one processor core's real time, with the average and longest time per buffer. Seen on the tested cars: 0.4 % (flat) to about 4.4 % (many bands, the live view and a lot of limiting) |
| **Levels** | The average and the peaks. **Arrived clipped** counts flat-topped samples that were already in the music. **Guard** is what the clip guard does: "idle", or how far it turns peaks down |
| **App** | The app's version and the filter's. "Bit-exact path" means Android's audio is passed through unchanged (or that the filter is not connected) |

| Output says | Meaning |
|---|---|
| **48 kHz, unconverted** | Android Auto's music is not resampled. The frames a second are counted at the hardware |
| **48 kHz, checking** | Switched; the speed is measured when music plays |
| **44.1 kHz, very high** (or high, stock) | Android converts, with that converter. The line below says what 48 kHz output is doing |
| **CarPlay, 44.1 kHz** (or 48 kHz) | CarPlay plays at that rate, unconverted. The line below says whether it goes through EQ Engine, and if not, why |

The **Log** has the newest line at the top.

## Diagnostics

Opened with the button on Status. Nothing here is needed for normal use.

![The Diagnostics page](../images/diagnostics.png)

| Control | What it does |
|---|---|
| **Detailed logging** | Writes down every change, and a summary of the audio every 30 s. For chasing a problem; every update turns it off |
| **Report** | Makes a **car report**: one text file meant for sharing. Play music first; it takes about 50 s |
| **All logs** | Saves everything, including Android's system log. **Private:** it holds your phone's name, Bluetooth addresses, song titles and possibly navigation details |
| **Screenshot to USB** | Takes a picture of whatever is on screen 5 s after the tap, straight to the stick |
| **Record 120 s** | Records two minutes of Android's log, with snapshots of the audio system before and after. All logs copies it to the stick. Only if someone asks for it |
| **CarPlay** (nothing to tap) | Whether EQ Engine is in the CarPlay app, the music stream it sees, and what the EQ does. The switch is in Settings |

Report, All logs and Screenshot need a USB stick plugged in, formatted exFAT or FAT32 (not the rescue
stick). They write to its `EQENGINE` folder. What is in the report, and which of the two to send:
[Reporting a problem](../README.md#reporting-a-problem).
