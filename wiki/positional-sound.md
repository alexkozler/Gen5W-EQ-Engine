# Positional Sound

[Wiki home](README.md) · [EQ page](eq-page.md) · [Settings](settings.md) ·
[Status and Diagnostics](status-and-diagnostics.md) · [Troubleshooting](troubleshooting.md)

The Position page on the rail. Everything here works on Android Auto, CarPlay and Bluetooth audio,
and only while the EQ switch is on. These are settings of their own: not part of User 1-4, Flat or
Undo.

![The Positional Sound page, with a letter on each control](images/position.png)

(Drawn at the car's size.)

| | Control | What it does |
|---|---|---|
| A | **Position slider** | Driver, Center, Passenger, or anything between, in 5 % steps. Double-tap for Center |
| B | **Car picture** | The same: touch or drag the listener. The line under the title says which side is delayed and by how much |
| C | **Width line** | The stereo width, drawn across the windshield. Drag it to change it; a tap does nothing |
| D | **Driver / Center / Passenger** | Jump to that position. Driver is the **left** seat and Passenger the **right** one, in any car |
| E | **Seat offset** | The delay at a full seat position: 0.5 to 3.0 ms in 0.1 ms steps, 1.7 ms by default |
| F | **Stereo width** | 0 % (mono) to 150 % in 10 % steps. Off is 100 %, as recorded |
| G | **Mono bass** | Off, or below 80, 120 or 150 Hz |

## Listening position

In a front seat, one side's speakers are closer, so their sound arrives first and the voice is
pulled toward that side. EQ Engine delays the nearer side so that both arrive together. Center means
no delay. It changes no volumes: balance and fader stay with the car's own sound page.

**Tuning the seat offset:** sit in that seat, play something with a clear centered voice, and change
the offset until the voice sits in the middle.
- The voice is still on your side: more.
- The voice is pulled to the far side: less.

The centimeters beside it are the same delay as a distance (sound travels about 34 cm in a
millisecond).

A delay tuned for one seat is wrong for the other one. With passengers, use Center.

## Stereo width

Turns only what **differs** between the two speakers (the side) up or down. What they have in common
(the mid: usually the voice and the bass) stays as it is.

- **Below 100 %:** narrower. 0 % is mono.
- **Above 100 %:** wider. A sound panned to one side also gets louder there: at 150 %, a sound only
  in the left speaker comes out 1.9 dB louder. The clip guard allows for it by itself; Auto does
  when you press it.

Off is the recording as it was made. If a wide setting makes the music sound hollow or the voice
distant, turn it down.

## Mono bass

Below the chosen frequency both speakers play the same bass: the side is cut there, 12 dB an octave.
Most music's deep bass is mono already, so on most songs it changes little. It matters for
recordings whose bass differs between the two sides.
