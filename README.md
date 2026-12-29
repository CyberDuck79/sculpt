# sculpt

A sculpting sampler for [norns](https://monome.org/docs/norns/): a sound source that runs through a chain of texture effects. It is inspired by the Torso S4, and played with the norns alone.

**Work in progress.** Today sculpt has a sample player and the four effects.

## Where it is going

```
source ─► MOSAIC ─► RING ─► DEFORM ─► VAST ─► output
```

The output goes through a limiter, so a hot sample or a dense effect cannot clip. It leaves anything below full scale untouched and adds 5 ms of latency.

| Stage | What it does | State |
|---|---|---|
| source | sample player and looper | done: region, speed, reverse, tempo sync, tape with overdub |
| MOSAIC | granular | 14 settings done |
| RING | bank of resonant filters | 13 settings done |
| DEFORM | drive, crush, compression, noise | all 8 settings done |
| VAST | delay and reverb | all 8 settings done |
| mod | four modulators: wave, random, follow | done |

Modulation comes from the `matrix` and `toolkit` mods, and presets from the norns PSET menu.

## Requirements

- norns (developed on a shield with a Raspberry Pi 4)

## Install

From maiden:

```
;install https://github.com/CyberDuck79/sculpt
```

Then restart the norns (**SYSTEM > RESTART**), so that SuperCollider finds the new engine.

## Controls

| Control | Action |
|---|---|
| E1 | change page within the stage |
| E2 / E3 | the two settings of the page |
| K2 / K3 | the two actions of the stage, named at the top of the screen |
| K1 held + E1 | change stage |
| K1 held + E2 / E3 | change the mode of that setting, when it has one |
| K1 held + K3, then E2 or E3 | modulate that setting (see Modulation) |

## Modulation

Modulation comes from two norns mods, which must be installed and enabled:
[matrix](https://github.com/sixolet/matrix), which connects a source to a setting
with an amount, and [toolkit](https://github.com/sixolet/toolkit), which provides
sources: LFOs, sequences, rhythms and macros. sculpt adds four sources of its own
(see Modulators); toolkit is optional.

sculpt opens matrix straight on the setting you want to modulate, instead of going
through **SYSTEM > MODS**:

1. hold **K1**: `MOD` shows at the top right, on K3;
2. press **K3**: `MOD` blinks;
3. turn **E2** or **E3**: matrix opens on the sources of that setting. Choose a
   source and its amount there;
4. **K2** comes back to sculpt.

Any other key, or E1, cancels the blinking. A setting that is a list cannot be
modulated: `N/A` shows for a moment.

A modulated setting has a dot after its name. Its bar still shows the value you set,
and a tick moves over it to show where the modulation takes it right now.

## Modulators

The last stage, **mod**, holds four modulators. Each one is a source in matrix, named
`mod 1` to `mod 4`, next to those of toolkit. The idea and the three types come
from the Torso S4.

| Control | Action |
|---|---|
| K2 / K3 | previous / next modulator |
| K1 held + K2 | open the list of matrix, reduced to the settings of sculpt. K2 at the top of the list comes back |
| K1 held + K3, then E2 or E3 | modulate a setting of the modulator, as anywhere else |

The first setting of a modulator is its **type**, and the pages that follow depend
on it.

**wave** is an LFO that can be bent out of shape.

| Page | E2 | E3 |
|---|---|---|
| 1 | **Type** | **Rate**: `free`, from 0.02 to 8 Hz, or a division of the tempo, `straight`, `triplet` or `dotted`, under K1 held + E3 |
| 2 | **Shape**: sine, triangle or square | **Phase** |
| 3 | **Skew**: moves the middle of the cycle to one side; at the end of its travel the wave becomes an envelope, a sharp rise and a slow fall or the reverse | **Fold**: amplifies the wave and folds back what goes over, which adds peaks |
| 4 | **Curve**: widens or pinches the peaks | **Offset**: moves the wave up or down |

**random** is a sequence of random steps.

| Page | E2 | E3 |
|---|---|---|
| 1 | **Type** | **Rate** of the steps, with the same modes |
| 2 | **Length**: the number of steps, from 1 to 16 | **Variation**: the chance that a step is drawn again when its turn comes. At 0% the sequence repeats as it is |
| 3 | **Smooth**: glides from one step to the next | **Phase** |
| 4 | **Offset** | |

**follow** follows the level of a sound.

| Page | E2 | E3 |
|---|---|---|
| 1 | **Type** | **Input**: `source` (the sample, before the effects), `output` (after the effects) or `input` (the audio input of the norns) |
| 2 | **Gain**: up to +36 dB, so that a quiet sound can use the whole range | **Tone**: filters what is listened to, low-pass going down, high-pass going up |
| 3 | **Rise**: how fast it goes up | **Fall**: how fast it comes down |
| 4 | **Hold**: reads the level only at regular intervals, `off` by default, with the modes of Rate | **Delay**: up to 2 seconds |
| 5 | **Offset** | |

On the screen, a wave shows one cycle and the point that travels along it, a random
shows its steps, and a follow shows the level of the last three seconds. The four
columns on the right are the outputs of the four modulators.

The values are computed 30 times a second, and the engine smooths the settings they
move. This suits slow and medium movements; a fast LFO turns into a staircase, which
is why the free rate stops at 8 Hz.

## Source

The source is a sample player. A sample is loaded into memory, up to 5 minutes, and
a mono file plays on both sides. It loops over a region of the sample, the whole of
it to begin with.

| Control | Action |
|---|---|
| K2 | play from the start of the region / stop |
| K3 | load a sample |
| K1 held + K2 | reverse: play backwards |

| Page | E2 | E3 |
|---|---|---|
| 1 | **Level** | **Speed**: how fast the sample plays, which is also its pitch, on the notes of a scale |
| 2 | **Start**: where the region begins | **Length**: how long it is |
| 3 | **Tempo**: the tempo of the norns clock | **Smp bpm**: the tempo of the sample |
| 4 | **Xfade**: the crossfade where the loop meets itself, from 5 ms to half a second | **Glide**: smooths the changes of speed, up to 2 seconds |

Modes, chosen with **K1 held** and the encoder of the setting:

| Setting | Modes |
|---|---|
| Speed | the scale, as for the pitch of MOSAIC, or `free` |
| Start, Length | the grid they move on, shared by both: `free`, or a division from 4 bars to 1/64. The grid is counted at the tempo of the sample, so it needs **Smp bpm** to be right |
| Smp bpm | `free`: the sample plays at its own speed. `sync`: it follows the clock, by playing faster or slower, which also shifts its pitch |

In `sync`:

- playback starts on the next bar;
- **Speed** moves by octaves only, so that the loop stays in step with the bar;
- **Glide** is switched off, since a glide would let the loop drift.

The crossfade does not shorten the loop: while the region starts again, what comes
just after its end fades out underneath. A loop of four beats stays four beats long.

### The tape

The source has two materials, chosen with **Material** on page 5: `file`, a sample
loaded from the card, or `tape`, a loop that you record. The tape is played by the
same player as a file, so everything above applies to it: region, speed on a scale,
reverse, sync, crossfade.

With the tape, the keys change:

| Control | Action |
|---|---|
| K3 | on an empty tape, **REC**: start recording. While recording (`REC` blinks): close the loop, which starts playing. Then **DUB**: start and stop overdubbing |
| K2 | play / stop. While recording: close the loop |
| K3 held | clear the tape |
| K2 held | save the tape to a file in `audio/sculpt/`, named with the date and time. `SAVED` shows at the top |

| Page | E2 | E3 |
|---|---|---|
| 5 | **Material**: `file` or `tape` | **Input**: what the tape records, the audio `input` of the norns or the `output` of the effect chain |
| 6 | **Sos**: while overdubbing, how much of what was there is kept at each pass. At 100% everything piles up; lower, the older layers fade away | **In level**: how much of the audio input of the norns goes into the effects, whether you record or not. At 0% by default |
| 7 | **Rec len**: `free`, or 1, 2, 4 or 8 bars, after which the loop closes by itself | **Rec start**: `now`, or `next bar` |

With **Rec start** on `next bar`, K3 arms the recording (`ARM` blinks) and it starts
on the bar. The loop is then a whole number of bars: closing it late rounds it to the
nearest bar, and the recording carries on to the end of the bar if it has to. The
tempo of the sample is set to the tempo of the clock, so `sync` works without
entering anything.

Recording the `output` of the chain takes the sound with its effects. The loop then
carries them already, so as long as **Input** stays on `output` it plays straight to
the output, around the effects: they are not applied a second time, and an overdub
does not pile them up. The effects keep working on what comes in, so each new layer
is recorded with them. Set **Input** back to `input` and the loop goes through the
effects again.

What was still ringing when the loop closes, a reverb or the repeats of a delay, is
not lost: it goes on being recorded onto the start of the loop until the effects have
fallen silent, 12 seconds at most. `TAIL` blinks on K3 meanwhile, and a tail longer
than the loop goes round it more than once. Anything you play during that time is
recorded with it. K3 during the tail carries on into an overdub.

**In level** is needed to record your instrument with `output`: at 0%, nothing of the
input reaches the effects. It is at 0% by default because the norns already lets you
hear the input as it is (**LEVELS > monitor**), and both together colour the sound
when the effects are off.

While the tape is empty, the player keeps reading the file. This is how a sample is
resampled with its effects: play the sample, set **Material** to `tape` and **Input**
to `output`, press K3 to record and K3 again to close. The tape now holds the
processed sample, and the player switches to it. Clearing the tape gives the sample
back.

On the screen, the tape keeps the scale of its first take: an overdub that erases
(**Sos** below 100%) makes the waveform shrink, pass after pass.

To know:

- the tape holds 2 minutes at most;
- a file and a recorded tape do not play together: the player reads one or the
  other. Loading a file while the tape holds something switches back to `file`. The
  tape keeps its content until it is cleared or the script is closed;
- overdubbing writes where the player reads, so it is meant for normal speed. At
  another speed the new layer is recorded with gaps or repeats;
- there is no undo of an overdub.

On the screen, the region is bright and the rest of the sample dark, with a line at
each end of the region.

### Mix and send

Every amount of effect has two modes, chosen with **K1 held** and its encoder:
**Wet** in MOSAIC, RING and DEFORM, **Delay** and **Reverb** in VAST.

- `mix`, the default, crossfades: at 100% only the effect is left.
- `send` leaves the dry sound untouched and adds the effect on top of it, like a
  send on a mixing desk. The level rises with it, up to twice the dry level at 100%.

## MOSAIC

MOSAIC records the last 4 seconds of what it receives, and plays short grains from that buffer. Effects start switched off: **K2** turns the stage on.

| Control | Action |
|---|---|
| K2 | stage on / off |
| K3 | lock the buffer: nothing new is recorded, the grains keep playing what is there |

| Page | E2 | E3 |
|---|---|---|
| 1 | **Pitch** of the grains, on the notes of a scale | **Rate**: grains per second, or a division of the tempo |
| 2 | **Size**: length of a grain, in time or as a division of the tempo | **Contour**: shape of a grain, from a sharp attack that fades (-100%), through a bell (0%), to a rise (+100%) |
| 3 | **Scan**: where the grains read | **Spray**: moves that position around, up to the whole buffer, and widens the stereo |
| 4 | **Feedback**: sends the grains back into the buffer | **Wet**: dry / effect balance |
| 5 | **Pattern**: a fixed melody of 8 notes, one per grain; the setting is how far it reaches (up to an octave each way) | **Rnd pitch**: a random pitch for each grain |
| 6 | **Rnd rate**: makes the grains irregular instead of a steady pulse | **Rnd size**: shortens some grains, down to an eighth |
| 7 | **Rnd amp**: lowers the level of some grains, down to silence | **Rnd rev**: the chance that a grain plays backwards |

Several settings have modes, chosen with **K1 held** and their encoder:

| Setting | Modes |
|---|---|
| Pitch | the scale: the 19 scales of the S4, from `chromatic` to `octaves`, or `free` for no scale at all. Each click of the encoder goes to the next note of the scale. The pattern and the random notes follow the same scale. |
| Rate | `free`, in grains per second, or `sync`, from 4 bars down to 1/64. In `sync` the grains restart on the next bar. |
| Size | `free`, in milliseconds, or `sync`, from 1/64 to a whole bar (2 seconds at most) |
| Scan | `delay`: the grains read behind the input, up to 3.5 s back. `sync`: the same, in divisions of the tempo. `position`: a fixed point of the buffer, most useful with the buffer locked. `stretch`: a read head that moves at its own speed, from standing still to twice the speed of the input (100% keeps pace with it) |
| Spray | `random`: a new position for each grain. `warp`: the position drifts smoothly |
| Pattern | which of the 32 patterns |
| Rnd pitch | `detune`: up to a semitone, to thicken. `random`: notes of the scale, up to an octave each way |

The scales are intervals from the sound that comes in, not absolute notes, so there
is no root note to choose.

On the screen, the line is the 4-second buffer and the bright bar is where the input is being written. The grey zone is where grains are born, and the short bars are grains. They are drawn from the settings, not read back from the engine.

## RING

RING is a bank of 48 resonant filters. Each band has its own frequency, level and
ringing time, and every setting shapes those three things. Short ringing times make
the bands overlap into a plain filter; longer ones make each band sing at its own
pitch.

| Control | Action |
|---|---|
| K2 | stage on / off |

| Page | E2 | E3 |
|---|---|---|
| 1 | **Cutoff**: where the response turns | **Reso**: a peak at the cutoff |
| 2 | **Decay**: how long each band keeps ringing | **Tilt**: leans that ringing towards the low or the high bands |
| 3 | **Slope**: -100% low-pass, 0% band-pass, +100% high-pass | **Tone**: overall lean of the response, lows against highs |
| 4 | **Pitch**: shifts the whole bank, in semitones | **Wet**: dry / effect balance |
| 5 | **Waves**: the level of the bands rises and falls in a wave that travels along the bank | **Rate**: its rate |
| 6 | **Noise**: the level of each band moves at random, on its own | **Rate**: its rate |
| 7 | **Detune**: the bands drift around their place, differently on each side, which widens the sound | **Root**: the root note of the scale |

Modes, chosen with **K1 held** and the encoder of the setting:

| Setting | Modes |
|---|---|
| Decay | `choke`: closing the cutoff silences the ringing bands at once. `sustain`: they ring out |
| Pitch | the scale of the bands. `free` (the default) spreads the 48 bands evenly from 40 Hz to 16 kHz. With a scale, each band moves to the nearest note, and bands that land on the same note become one: a sparse scale such as `fifths` or `octaves` leaves only a few bands, which ring like a chord. The root note is **Root**, on page 7 |
| Rate (of Waves and of Noise) | `free`, from 0.05 to 20 Hz, or a division of the tempo: `straight`, `triplet` or `dotted` |

On the screen, each bar is a band, from the lowest on the left to the highest on
the right. The grey bar is the level that band lets through, as the filter is set.
The bright bar over it is what it lets through right now: it moves with **Waves**
and **Noise**, and the longer the band rings, the whiter it is. A band that the
scale has removed leaves its place empty. The tick along the top marks the cutoff.

RING is taken apart when it is switched off, rather than just paused: a resonant
filter holds energy, and a paused one would let it out on the way back. Switched
off, it costs nothing at all.

## DEFORM

DEFORM is a two-band distortion with a noise generator that follows the signal.
The order inside is the S4's: noise, drive, crush, compress. The noise is added to
the whole signal; the rest works on each band apart, so that the lows do not
smear the whole spectrum when drive is pushed.

| Control | Action |
|---|---|
| K2 | stage on / off |

| Page | E2 | E3 |
|---|---|---|
| 1 | **Drive**: soft clipping, mixed in as it rises | **Crush**: `bits`, `redux` (sample rate) or `both`, chosen with **K1 held + E3** |
| 2 | **Compress**: one knob for threshold and ratio | **Tilt**: which band goes into the distortion first; **K1 held + E3** picks the crossover (80 Hz, 650 Hz, 2.5 kHz) |
| 3 | **Noise**: how much, with `white`, `pink` or `dust` under **K1 held + E2** | **Decay**: how fast the follower falls back |
| 4 | **Tone**: where the noise sits in the spectrum | **Wet**: dry / effect balance |

Inside the crush, levels are companded: squeezed before being quantised and
restored after, so that quiet sounds keep their resolution. The quantisation
error then fades with the signal instead of sitting under it as a fixed floor,
which is what gives old samplers their grain. It is not a setting, any more than
it is on the S4.

The screen draws the transfer curve: what each input level becomes. The clipping of
the drive, the stair steps of the crush and the knee of the compressor all read off
it, and the noise blurs it. Sample-rate reduction does not show there, since it
happens in time rather than in level. The two bars on either side are the bands,
low on the left and high on the right.

## VAST

VAST is a delay and a reverb, each with its own amount. The signal goes through
the delay, then the reverb, and both feedback paths pass through the same filter.

| Control | Action |
|---|---|
| K2 | stage on / off |
| K3 | freeze: both loops close on themselves and keep ringing |
| K1 held + K2 | clear: empties both |

| Page | E2 | E3 |
|---|---|---|
| 1 | **Delay**: how much of it | **Time**: `free`, or locked to the tempo in straight, triplet or dotted divisions, under **K1 held + E3** |
| 2 | **Feedback** of the delay | **Spread**: `phase` (offset between the sides), `ping pong`, or `diffuse` (the echoes turn reverb-like) |
| 3 | **Reverb**: how much of it | **Size**: the length of its delay lines |
| 4 | **Decay**: how long its tail holds | **Tone**: low-pass going down, high-pass going up, in both feedback paths |

The reverb is a network of eight delay lines of prime lengths, mixed at every turn
by a Hadamard matrix. Each line carries three allpass filters, and four more thicken
the input. The lengths are modulated to keep the tail from ringing on fixed notes,
less and less as the decay grows, so that a held note does not drift in pitch. It is
built here rather than taken off the shelf because freeze and clear need to reach
inside the loops, which a closed box cannot offer.

The screen is split in two. On the left, the delay: the large circle is the sound
coming in, and each echo is a smaller, darker circle. **Time** sets the gap between
circles, **Feedback** how fast they fade, **Delay** how bright they are, and
**Spread** pulls the left and right halves apart. On the right, the reverb: a room
seen from above. **Size** makes it larger, **Decay** raises the plate that fills it,
**Reverb** lights its edges and **Tone** shades the plate.

## The screen

- **Top line:** the icon of the stage and the dots of its pages, what **K2** and **K3** do right now, and the clock (a square that flashes on each beat).
- **Middle:** a view of the stage. For the source: the waveform of the sample, the playhead and the time.
- **Bottom:** the two settings of the page.

The left of the top line shows the current stage as an icon, white when the stage is on and grey when it is off, followed by the dots of its pages. While K1 is held, the name of the stage replaces the dots, and E1 scrolls through the chain. The right of the line then shows what **K2** and **K3** do while K1 is held, when they do something.

## License

GPL-3.0. See `LICENSE` in the repository.
