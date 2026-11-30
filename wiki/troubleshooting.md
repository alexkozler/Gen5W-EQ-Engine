# Troubleshooting

[Wiki home](README.md) · [EQ page](eq-page.md) · [Positional Sound](positional-sound.md) ·
[Settings](settings.md) · [Status and Diagnostics](status-and-diagnostics.md)

**First:** restart the head unit (turn the car off and on again) if you have just installed or
updated EQ Engine, and look at the **Status** page. The Boot Step and EQ Filter tiles say what is
wrong in most cases.

> [!IMPORTANT]
> Do anything that restarts Android's audio **parked, never while reversing**: the rear camera's
> service runs in the same process and restarts with it.

- [The EQ is not active at all](#the-eq-is-not-active-at-all)
- [The EQ is on, but I hear no difference](#the-eq-is-on-but-i-hear-no-difference)
- [CarPlay has no EQ](#carplay-has-no-eq)
- [CarPlay itself misbehaves](#carplay-itself-misbehaves)
- [It is not at 48 kHz](#it-is-not-at-48-khz)
- [How it sounds](#how-it-sounds)
- [After an audio restart](#after-an-audio-restart)
- [USB, logs and other messages](#usb-logs-and-other-messages)
- [Getting back to stock](#getting-back-to-stock)
- [Asking for help](#asking-for-help)
- [Common questions](#common-questions)

## The EQ is not active at all

| Message | What to do |
|---|---|
| "EQ Engine was just installed. Restart the car ..." or the EQ Filter tile says "Restart the car" | Restart the head unit. Android's audio loads EQ Engine when it starts |
| "EQ Engine is not active this start" | Android's audio started a moment before EQ Engine in this start. Tap **Restart audio** (parked), or leave it: the next car start normally loads it. CarPlay is not affected. If it happens at most starts, please [report it](#asking-for-help) |
| "Android doesn't list the EQ Engine filter ..." | Read the Boot Step tile on Status. If it says "Applied", restart the car, or use **Restart Android audio** (parked; the button is in Settings). If car restarts do not cure it, check that NEMESIS is still installed |
| "attaching failed: ..." | Restart the car. If it happens again, please [report it](#asking-for-help) |
| "No status yet", "waiting for the boot step" | NEMESIS has not run EQ Engine's start-up step in this start. Wait a minute, then restart the car. If it stays, check that NEMESIS is still installed |
| "That didn't work: boot step state: ..." (after turning EQ Engine on) | Read the Boot Step tile: it says why |
| "EQ Engine is on from the next car start" | You turned it on while Android's audio was already running without it. Restart the car, or tap **Restart audio** (parked) |
| "an earlier EQ Engine filter is still loaded", or a message that something "needs EQ Engine ...'s filter" or plays "from the next car start" | Usual right after an update: the old filter runs until the head unit restarts. Restart the car |
| "EQ Engine turned itself off", or Boot Step "Crashed" | Android's audio server kept restarting, so EQ Engine took itself out. The sound is stock. Please save All logs and [report it](#asking-for-help) before turning it back on in Settings |

**Boot Step says "Off":**

| Reason | What to do |
|---|---|
| "turned off in the app", "... rescue stick" | Turn it back on: Settings > EQ Engine |
| "two starts in a row ended before EQ Engine was confirmed good" | Two starts in a row ended within about 45 s (two very short drives, or the unit restarted), or Android's audio restarted unexpectedly during them. If there was an innocent reason, turn EQ Engine back on. If not, [report it](#asking-for-help) first |
| "Android's audio server kept restarting" | As for "EQ Engine turned itself off" above |

**Boot Step says "Error":** EQ Engine was turned off, but its in-memory change could not be removed. It
is gone at the next start: restart the head unit.

**Boot Step says "Refused":** EQ Engine changed nothing, and the sound is stock.

| Reason | What it means |
|---|---|
| "Android's effects list is not the one this package was built for" | Your head unit's software has a different list, or another package changed it. Please send a [car report](#asking-for-help) |
| "another package's file is laid over Android's effects list" | Another audio add-on uses the same list. EQ Engine does not undo it. Remove the other one to use EQ Engine |
| "this unit has /vendor/etc/audio_effects.conf ..." | An add-on put a list there, and Android reads that one instead |
| "the filter library is missing", "EQ Engine's effects list is missing", "... is damaged" | [Install](../README.md#install) EQ Engine again, then restart the head unit |
| "the in-memory overlay could not be mounted", "... did not check out" | Restart the head unit. If it happens again, please [report it](#asking-for-help) |

## The EQ is on, but I hear no difference

1. **Is the EQ switch on?** The headline says "EQ off" when it is not.
2. **What is playing?** EQ Engine processes Android Auto, CarPlay and Bluetooth audio. FM and SiriusXM
   radio, navigation prompts, Siri and calls do not go through it
   ([the list](../README.md#what-goes-through-it)).
3. **Is the EQ flat?** The headline shows its name. In Expert, "0 bands" is flat.
4. **Try something obvious:** in Easy, 1 kHz to -12 dB, with the preamp at 0. The
   difference is easy to hear.
5. **Does the Output meter move** (Easy)**?** If music plays and it does not, look at the EQ Filter tile on
   Status, and for CarPlay at the next section.

## CarPlay has no EQ

Look at Settings > EQ on CarPlay, then at the CarPlay card in Diagnostics.

| It says | What to do |
|---|---|
| "On from the next car start (restart the car, parked)" | Restart the car |
| "On: waiting for the CarPlay app to start" | Normal shortly after a car start. Open CarPlay |
| "CarPlay, no EQ" (EQ page) | CarPlay plays without EQ Engine: EQ on CarPlay is off, or not in the CarPlay app until the next car start. Settings > EQ on CarPlay says which. Also seen during Siri or a call |
| "CarPlay, no EQ now" (EQ page) | EQ Engine is in the CarPlay app but leaves the music alone for now: Siri or a call (normal), or EQ on CarPlay or EQ Engine was just switched off |
| "Dry for now: Siri or a call has the microphone" | Normal. The music gets the EQ again when the microphone closes |
| "Untouched now: not the music stream (Siri, a call)" | Normal. If music is playing, please [report it](#asking-for-help) |
| "Untouched now: no settings sent yet" | Open EQ Engine once. If it stays, please [report it](#asking-for-help) |
| "Untouched now: gets the EQ from the next track or resume" | EQ on CarPlay was turned on while the music was playing. Pause and play |
| "Off: CarPlay plays without EQ Engine" | Turn it on |
| "Off: CarPlay is flat now; EQ Engine leaves the CarPlay app at the next car start" | Normal after switching it off |
| "Turned itself off at this start ..." | See the notice it showed, and the table below |
| "Loaded at the car start, but it found no audio to work on" | Your car's CarPlay app differs from the tested ones. CarPlay plays untouched. Please [report it](#asking-for-help) |
| "This unit has no factory CarPlay app" | Nothing to do: there is nothing to process |
| "EQ Engine is off" | Turn on Settings > EQ Engine. If it goes off again, read the Boot Step tile on Status |

**"EQ on CarPlay turned itself off"** and **"EQ on CarPlay could not be turned on"** come with a reason. CarPlay
then plays as it does without EQ Engine, and nothing else changes. You can turn it on again in
Settings; it starts at the next car start.

| Reason | What it means |
|---|---|
| "another package has a file laid over /system/lib/libCarPlayAndroid.so" | With **Enhanced Phone Projection 3.x on NEMESIS 1.17 or later** and EQ Engine 0.7.8 or older, this message is wrong: update to 0.8.0 ([why](carplay.md#with-other-add-ons)). Otherwise another package really uses that file, and EQ Engine leaves it alone |
| "the CarPlay app started again twice within 2 minutes with it" | The factory app kept restarting. Please [report it](#asking-for-help) |
| "it could not load the factory CarPlay library" | Restart the car, then please [report it](#asking-for-help) |
| "its files failed their check", "... not installed or failed its check" | [Install](../README.md#install) EQ Engine again, then restart the head unit |
| "it could not be prepared: ...", "... could not be laid over ...", "the copy of the factory CarPlay library could not be made", "... did not pass its check before use" | Restart the car and turn it on again. If it happens again, please [report it](#asking-for-help) |
| "the factory CarPlay library changed ... and the new one did not pass the check" | A head unit software update brought a CarPlay app that EQ Engine does not know. Please send a [car report](#asking-for-help) |

## CarPlay itself misbehaves

If CarPlay does not connect, drops out or has no sound, find out whether EQ Engine is involved:

1. Settings > **EQ on CarPlay** off.
2. **Restart the car.** CarPlay is now completely without EQ Engine.
3. If the problem is still there, it is not EQ Engine's. If it is gone, turn EQ on CarPlay on, restart
   the car, and see whether it comes back. If it does, please save All logs and
   [report it](#asking-for-help).

## It is not at 48 kHz

48 kHz output is for Android Auto and Bluetooth audio. Status > Output says what it is doing; the line
under Settings > 48 kHz output says what was measured, or what went wrong.

| It says | What to do |
|---|---|
| "CarPlay has the speaker link at its own rate; the switch waits" | Normal while CarPlay plays. CarPlay is not resampled either |
| "48 kHz: On: switches within a few seconds", "48 kHz: 44.1 kHz for now ..." (Status) | Wait. At a car start it usually switches about 25 s after power-on, if nothing plays yet |
| "48 kHz, checking" (Status), "48 kHz; measured when music plays" (Settings) | It has switched. Play music |
| "Turned off: the audio server restarted right after a switch to 48 kHz" | It turned itself off to be safe. You can turn it on again; if it happens twice, please [report it](#asking-for-help) |
| "48 kHz not used: EQ Engine's filter is not loaded ..." | The filter is missing in this start: see [The EQ is not active at all](#the-eq-is-not-active-at-all) |
| "48 kHz did not take ...", "48 kHz not used ..." and other reasons | It stays at 44.1 kHz for now, which sounds as it did before 48 kHz. Try a car restart; if it happens every time, please [report it](#asking-for-help) |
| "... wrong speed. Restart Android audio (parked)" | Music may play too slow or too fast. Park, then Settings > Restart Android audio |
| "After a rate change some tracks play into a freed buffer ..." | Some sound may be silent. Park, then Settings > Restart Android audio |

A **short gap** in the music a few seconds after it starts is the switch, when it could not be made
before the music began.

**About 1.6 dB louder at 48 kHz:** nothing is converted any more, so loud music reaches full scale.
With EQ boosts, press Auto.

## How it sounds

| What you hear | Try |
|---|---|
| **Too quiet** | A low preamp (Auto sets one) makes everything quieter on purpose: turn the car's volume up. Audio converted with Very high is 1.6 dB quieter too |
| **Pumping, dull or squashed when loud** | The boosts ask for more than full scale, and the clip guard is working hard (Status > Levels > guard). Press **Auto**, or use smaller boosts |
| **Distorted** | Clip guard on, then Auto. If it is distorted with the EQ off too, it is not the EQ: "Arrived clipped" on Status counts clipping that is already there. For Bluetooth audio, set Settings > Audio converter to Very high: High can clip loud music |
| **The voice is off to one side** | Positional Sound > Center, to compare. If it is centered for you only with a delay, [tune the seat offset](positional-sound.md#listening-position). Check the car's own balance too |
| **Hollow, or the voice sounds distant** | Positional Sound > Stereo width > Off |
| **No stereo** | Stereo width may be at 0 % |
| **Boomy, or too much treble, with a flat EQ** | Settings > Factory sound settings: set Bass, Midrange and Treble to Center. The car's own controls still work after EQ Engine |

To be sure it is the EQ: switch **EQ** off on the EQ page. That is bit-exact, so what you hear then is
the music without the EQ (48 kHz output and the converter keep working).

## After an audio restart

| Message | What to do |
|---|---|
| "... did not resume after the audio restart (an Android 4.4 issue)" | Pause and play. Or switch to Radio and back. If it stays silent, reconnect the phone |
| "Android's audio was restarted moments ago. Wait ..." | Wait a few seconds; EQ Engine keeps 10 s between restarts |
| "Android set up its converter before EQ Engine's tables loaded ..." | High is in use for now. Another restart (parked) may catch it, or wait for the next car start |
| "EQ Engine's tables did not load ..." | High is in use for now. If it repeats, please [report it](#asking-for-help) |
| "This audio server started without EQ Engine's tables ..." | High is in use until the next car start or audio restart |
| "... tables failed their check" | High is used instead. [Install](../README.md#install) EQ Engine again |
| "Stepped down to ..." (Settings > Audio converter) | Android's audio restarted unexpectedly, so the converter was set one level lower to be safe. Choose the old one again; if it happens again, please [report it](#asking-for-help) |

## USB, logs and other messages

| Message | What to do |
|---|---|
| "No USB stick is mounted ..." | Plug in an exFAT or FAT32 stick, wait a few seconds and tap again. Not the rescue stick |
| "... may be full" | Free some space, or use another stick |
| "the stick has no EQENGINE_CURVES folder" | Curves on USB > Save to stick makes one. The folder must be at the stick's top level |
| "The stick's EQENGINE_CURVES folder has no user1..user4.txt" | The files in it must have exactly those names |
| "Left alone, not a curve file: User ..." | That file is not one of EQ Engine's curves, or was changed. The slot keeps what it had |
| "Still working on the last action." | Wait for it to finish |
| "EQ Engine could not reach NEMESIS's root access ..." | [Install](../README.md#install) EQ Engine again (or update NEMESIS), then restart the head unit |
| "Couldn't open sound settings: ..." | Open the car's own sound page instead. Some cars may have it elsewhere |
| A screenshot shows the Android Auto or CarPlay picture black | Their picture may not be part of what Android can capture |
| "The live view needs the EQ connected to the music" | See [The EQ is not active at all](#the-eq-is-not-active-at-all) |
| NEMESIS Manager: "Warning: Activity not started, its current task has been brought to the front" | Harmless. EQ Engine was already running, and opens |

**EQ Engine is gone after a head unit software update:** the update removed NEMESIS. See
[Updating](../README.md#updating).

## Getting back to stock

From the mildest:

1. **EQ** off on the EQ page: untouched sound, at once.
2. Settings > **EQ on CarPlay** off, then restart the car: CarPlay is stock.
3. Settings > **EQ Engine** off, then restart the car: everything is stock.
4. [Uninstall](../README.md#turning-it-off-and-uninstalling), then restart the head unit.
5. The [rescue stick](../README.md#rescue-stick), when you cannot reach the app or NEMESIS Manager,
   or Android does not come up.

## Asking for help

Open an [issue](https://github.com/alexkozler/Gen5W-EQ-Engine/issues) with:
- your car (model, year, trim, region, audio system) and the head unit's software number;
- what you did, what you expected and what happened, and the exact message;
- whether it happens with Android Auto, CarPlay (wired or wireless) or Bluetooth;
- other add-ons you have installed (NEMESIS packages, HMG-API and its mods);
- a **car report**: play music, then Status > Diagnostics > Report. Read it before posting it.

**Never post All logs in public:** they hold your phone's name, Bluetooth addresses, song titles and
possibly navigation details. Send them privately, only when asked. If EQ Engine or EQ on CarPlay
turned itself off, save them soon: Android's own log goes back only about a minute (on the test
car).

## Common questions

**Does Auto keep adjusting the preamp?** No. It sets it once, for the EQ as it is when you press it.
[More](eq-page.md#preamp-and-auto).

**Do Easy and Expert add up?** No. Only the mode you are in plays.

**Why does moving one slider move the orange line elsewhere too?** A band is an octave wide, so its
edges reach its neighbors. EQ Engine corrects for that at the band centers.

**Why is the 20 kHz end of the line lower than the 16 kHz slider?** A peak falls off on both sides.
Use Shelf on 16 kHz to keep the level above it.

**Do I need the EQ on to get 48 kHz?** No.
[Using it for 48 kHz only](48khz-and-converter.md#using-it-for-48-khz-only).

**Does it change the radio, navigation or calls?** No.
[What goes through it](../README.md#what-goes-through-it).

**Does it need HMG-API?** No, and it works alongside it. [More](carplay.md#with-other-add-ons).

**Does it change the amplifier or the speakers' tuning?** No. It sends nothing to the car's audio
controller or amplifier; it changes only the sound that Android and CarPlay send to them.

**Does it work without the app open?** Yes. It loads at every car start and the settings apply by
themselves.

**Can I use someone else's curve?** Yes: put their `EQENGINE_CURVES` folder on a stick and use
Curves on USB > Load from stick. A curve made for another car's speakers may not suit yours.

**Will it work on my car?** The cars it has been tested on are in
[Verified vehicles](../README.md#verified-vehicles). On a head unit whose Android effects list differs
from the one it was built for, it does not apply itself and the sound stays stock.
