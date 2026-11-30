# EQ page

[Wiki home](README.md) · [Positional Sound](positional-sound.md) · [Settings](settings.md) ·
[Status and Diagnostics](status-and-diagnostics.md) · [Troubleshooting](troubleshooting.md)

The EQ applies to Android Auto, CarPlay and Bluetooth audio
([what does and does not go through it](../README.md#what-goes-through-it)). Every change is heard
at once and saved by itself.

## Easy

![The EQ page in Easy mode, with a letter on each control](images/eq-easy.png)

| | Control | What it does |
|---|---|---|
| A | **Easy / Expert** | Switches between the ten sliders and the [parametric EQ](#expert). Each mode keeps its own EQ. The preamp is shared by both |
| B | **Live** | Shows the music behind the curve (K). Off by default, and off again whenever you leave the app |
| C | **Clip guard** | A limiter that acts only on samples a boost would push past full scale. Leave it on. The same switch is in Settings |
| D | **EQ** | Everything on this page and on Positional Sound, on or off. Off passes the audio through bit for bit (1.3-1.4 ms later, the clip guard's look-ahead). 48 kHz output and the converter are separate and keep working |
| E | **Headline** | The name of the EQ in use: Flat, User 1-4, or Custom once a band was changed. "CarPlay" is added while CarPlay's music goes through EQ Engine; "CarPlay, no EQ" or "CarPlay, no EQ now" [when it does not](troubleshooting.md#carplay-has-no-eq) |
| F | **Preamp** | Turns the music down (or up) ahead of the EQ: -24 to +6 dB in 0.5 dB steps. Double-tap puts it back to 0 |
| G | **Auto** | Sets the preamp for the current EQ, once. [More below](#preamp-and-auto) |
| H | **Band sliders** | ±12 dB in 0.5 dB steps. Drag up or down anywhere in the column; a tap alone changes nothing; double-tap puts the band back to 0 |
| I | **Peak / Shelf** | Only on 31 Hz and 16 kHz. [More below](#peak-or-shelf) |
| J | **Orange line** | The filter's real response: what the sliders add up to |
| K | **Live view** | How loud each part of the range is, after the EQ, timed to match what you hear. Its own scale runs from -72 dBFS at the bottom to -6 at the top; the dB scale beside it belongs to the sliders |
| L | **Output** | The level after EQ Engine. The bar and the number are the average, the white line is the peak, and 0 is full scale. While the clip guard works, the line under it says by how much ("guard -2.1 dB"); for CarPlay, see Levels on [Status](status-and-diagnostics.md) |
| M | **Flat** | All sliders and the preamp to 0, and the EQ on. Peak/Shelf stays as it is |
| N | **User 1-4** | Tap to load, press and hold to save. [More below](#user-1-4-and-curves-on-usb) |
| O | **Curves on USB** | Copies User 1-4 to a USB stick, or loads them from it |
| P | **Undo** | Steps back through up to 30 changes of the EQ. The list is lost when the app's screen closes (Back, or Android closing it; Home keeps it) |

### Preamp and Auto

Boosting a band makes it louder than the recording. If the recording is already near full scale,
there is no room for that, and the clip guard has to turn the peaks down. A lower preamp makes the
room instead.

**Auto is a one-time button, not a mode.** Each press works out the largest boost of the EQ as it
is now and sets the preamp to minus that, in 0.5 dB steps, replacing whatever was there (up or down;
Undo takes it back). With no boost it sets 0 dB. It uses the whole combined response, not the
tallest slider: from 0 Hz up, so also what the graph does not show, and with stereo width and Mid or
Side bands counted in. If you change the EQ afterwards, press it again.

The button turns **amber** by itself while the EQ, after the preamp, still boosts some frequency by
more than 3 dB. That is a hint, not an error: the clip guard takes care of it, but a lot of limiting
can be heard.

After Auto the music is usually quieter. Turn the car's volume up a little.

### Peak or shelf

- **Peak:** the slider lifts or cuts the octave around its band.
- **Shelf:** it also lifts or cuts everything below 31 Hz (or above 16 kHz). The slider still sets
  the level at 31 Hz or 16 kHz.

This is one setting for each end. Flat and User 1-4 leave it alone.

### User 1-4 and Curves on USB

- **Save:** press and hold a slot. **Load:** tap it. A gray name is an empty slot.
- A slot holds the preamp and the EQ of the mode it was saved in. Easy and Expert share the four
  slots: loading one saved in the other mode switches the page to that mode.
- Loading a slot also turns the EQ on.
- Not in a slot: Peak/Shelf, Clip guard, and everything on the Positional Sound page.
- **Curves on USB > Save to stick** writes the slots to the stick's `EQENGINE_CURVES` folder, to
  keep them or to share them with other owners. **Load from stick** replaces the slots the stick has
  a curve for and leaves the others alone.

Updating EQ Engine keeps your settings and slots. Uninstalling it deletes them, so save the slots
to a stick first.

## Expert

A parametric EQ with up to 20 bands, for curves the ten sliders cannot follow, such as a measured
correction. The first time (and whenever Expert has no bands) it asks how to start:

- **Copy Easy EQ:** your Easy EQ as 10 bands, with the same sound (a band takes at most 15 dB; the app says
  so if one needed more).
- **Start flat:** no bands, and the preamp (shared with Easy) at 0.

![The EQ page in Expert mode, with a letter on each control](images/eq-expert.png)

The picture is drawn at the car's size. What has no letter works as in Easy. Expert has no output
meter.

| | Control | What it does |
|---|---|---|
| A | **Dots** | One per band, numbered by frequency from the left. Drag sideways for frequency, up or down for gain. The selected band is blue, with its own curve filled and, for a peak, lines at the edges of its width |
| B | **Preamp** | As in Easy, and the same setting |
| C | **Lines** | Orange: all bands added together, which is what you hear. With stereo width, mono bass, or a Mid or Side band, orange is the mid's response and a dashed green line the side's |
| D | **Auto** | As in Easy |
| E | **◀ ▶** | Select the band below or above |
| F | **L+R / Mid / Side** | What the band works on; tap to step through the three. [More below](#lr-mid-or-side) |
| G | **Type** | Peak, Low shelf, High shelf or Low cut. [More below](#types) |
| H | **Frequency** | 20 Hz to 20 kHz. − and + move it a 24th of an octave; tap the value to type one |
| I | **Gain** | ±15 dB. − and + move it 0.5 dB, dragging the dot 0.1 dB. A low cut has none |
| J | **Width** | Peak: from 4 octaves (left) to 0.1 octave (right), shown as Q and octaves. Low cut: Q 0.5 to 2, 0.71 being the flattest. Shelves have a fixed slope |
| K | **+ Add band** | Adds a 0 dB, one-octave peak in the widest gap between the bands |
| L | **Delete band** | Deletes the selected band |

**Each dot shows its own band; the orange line shows the total.** Bands may overlap, and where they
do their boosts and cuts add up, so several wide boosts side by side make a much bigger total than
any one dot. The graph's scale grows (±15, 27, 39 or 51 dB) so that the line fits. It changes when
you let go of a dot, never while you drag one.

**Flat** in Expert removes all bands and sets the preamp to 0.

### Types

| Type | What it does |
|---|---|
| **Peak** | Lifts or cuts around one frequency |
| **Low shelf** | Lifts or cuts everything below it |
| **High shelf** | Lifts or cuts everything above it |
| **Low cut** | Rolls off everything below it, 12 dB an octave |

Changing the type to Peak or Low cut sets that type's default width.

### L+R, Mid or Side

- **L+R:** both speakers, as on any EQ.
- **Mid:** only what the two speakers have in common: usually the voice, the bass and the kick drum.
- **Side:** only what differs between them: the stereo spread, reverb and the room.

For example, a +3 dB Mid peak near 3 kHz brings a centered voice forward and leaves what differs
between the speakers as it is. [How it works](how-the-eq-works.md#mid-and-side).
