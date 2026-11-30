# How the EQ works

[Wiki home](README.md) · [EQ page](eq-page.md) · [Positional Sound](positional-sound.md) · [Settings](settings.md) ·
[Status and Diagnostics](status-and-diagnostics.md) · [Troubleshooting](troubleshooting.md)

What the controls do is on the [EQ page](eq-page.md) page.

## Accurate sliders (Easy)

A plain graphic EQ puts one filter on each slider, and neighbouring
bands overlap, so raising several sliders overshoots: with all ten at +6 dB a plain octave EQ is
off by up to 2.8 dB at the band centres. EQ Engine solves for the filter gains that make the
response at each band's centre match its slider (an interaction matrix, then three refinement
passes). For random settings within ±12 dB the centres are within 0.04 dB (PC tests). Sliders far
apart on neighbouring bands (25 dB or more) cannot all be matched; the curve then shows what you
get.

## Expert bands are what they say

In Expert mode there is no solver: each band is its own
filter with the frequency, gain and width you set, and the bands add up, as on any parametric EQ.
The dots show each band's own setting; the orange line shows the sum.

## Mid and side

While stereo width or mono bass is set, or an Expert band is on Mid or Side, the
filter turns left and right into mid ((L+R)/2) and side ((L-R)/2), runs each band on each with its
own settings (an L+R band the same on both), scales the side by the width, cuts the side below the
mono bass frequency, and turns the two back into left and right. Moving into and out of this mode
carries the filters' state over, and the width glides over 1024 samples, so nothing clicks; a
centred signal comes back within 2 LSB of the original across the switch (PC tests). Without any
of these settings the bands run on left and right exactly as in 0.7.7, bit for bit. Auto preamp
then takes the largest level any input within full scale can reach at either speaker.

## Bands one octave wide, all the way up

The common filter formula makes bands narrower near
the top of the range, so the 8 kHz and 16 kHz bands were narrower than the rest and left a dip of
about 2 dB around 11-12 kHz when both were raised. The width is corrected (Expert's peaks too),
and Easy's shelves turn over at 50 Hz and 11.3 kHz.

All ten Easy sliders at +4 dB, at 48 kHz (calculated with the filter's own code):

| | 15 Hz | 20 Hz | 12.5 kHz | 18 kHz | 20 kHz |
|---|---|---|---|---|---|
| Earlier bands | 0.7 dB | 1.5 dB | 2.1 dB | 2.1 dB | 0.6 dB |
| Peaks now | 0.7 dB | 1.5 dB | 3.7 dB | 3.4 dB | 2.1 dB |
| Shelves | 4.1 dB | 4.1 dB | 3.6 dB | 4.0 dB | 4.0 dB |

## Clean processing

- Double-precision arithmetic.
- Your boosts are handled in three stages: the preamp makes room, the clip guard catches what
  still goes over full scale, and TPDF dither is added only to samples that were changed.
- Changes are click-free: filter settings glide over 1024 samples, and EQ on/off crossfades.
- EQ off switches to a bit-exact path.
- Clipping already in the music cannot be undone: those samples arrive flat-topped, and Status
  counts them as "Arrived clipped".

## Light on the head unit

Measured on the Ioniq 5, as a share of one of its four cores:
- 0.4-0.5% with a flat EQ.
- Each band in use costs about 35 ns per stereo sample, the same in Android's audio server and in
  the CarPlay app: 20 Expert bands came to about 3-4% with 0.7.3. 0.7.5 runs each band over a block
  of samples, with 8-12% fewer instructions (counted in an ARM emulator) and the same output bit
  for bit.
- In mid/side mode (above) each band runs on two signals with two sets of settings; what that
  costs on the car has not been measured yet.
- The live view, a 4096-point FFT of the output in 48 bands about 22 times a second, adds about
  1.5% while the EQ page shows it. It is shown when that audio reaches the speakers, about 0.15 s
  after the filter sees it.
