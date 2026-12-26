# EQ Engine as an HMG-API 2.0 mod (no NEMESIS)

EQ Engine 0.8.8 by alexkozler, ported to an [HMG-API](https://github.com/Open-HMG/HMG-API) 2.0
mod for head units that run HMG-API without NEMESIS. The package builder checks each target against its SDK map and stock audio files.
The mod template carries the original Creta example for SDK development.
Use the package builder below to select and verify the actual target.

## What changes on the head unit

This draft shares the 0.8.8 DSP and app with NEMESIS. The [manifest](mod/patches.json)
asks HMG-API to register the effect in `/system/etc/audio_effects.conf` before
the audio server starts and add `/system/lib/soundfx/libeqengine.so`. HMG-API
reverses both changes on removal. The converter tables and CarPlay hook live
in `/data/hmgapi/mods/eq-engine/lib/`. The hook loads inside the CarPlay app
only on a recognized pair of factory libraries.

A [separate Creta runtime](https://github.com/sirishant/HMG-API/blob/2d54bacd/docs/mod-reference.md)
checks the package signature and library digests and puts read-only copies
under `/data/hmgapi/effects/eq-engine/`. That leaves only the configuration
edit on the system partition. The upstream beta candidate at `750ab00`
rejected that library location in an off-car plan, so this package retains
the soundfx path. Check the SDK contract again before release.

The host integration adds no audio forwarding service. The root channel
handles control requests. No end-to-end latency comparison with NEMESIS
has been measured.

> **Licence.** EQ Engine is AGPL-3.0-or-later (`LICENSE`); parts from AOSP are Apache-2.0
> (`third_party/`). This port is a modified version. **Anyone who distributes the mod package
> must make the complete corresponding source available with it** (AGPL-3.0 sections 4-6 and
> 13). The package carries it: `source/eq-engine-src.tar.gz`, made by the build from this tree,
> and `SOURCE.txt` says so.

## Vehicle observations

These observations come from a development fork on a Creta Electric India 260902.

- On December 17, the Hold helper failed to find `audioeffect_jni` three times.
  On December 18, with explicit library paths for that helper, the mixer and link
  reported 48,000 Hz and the output measurement was 47,996 frames/s during Android Auto.
  The HMG-API build also changed, so these runs do not isolate either path setting.
- An earlier wireless CarPlay test on December 17 showed the watcher loaded in the
  factory app with four of four imports and zero music buffers at export. The
  resampler reported quality 4. CarPlay audio processing and the wired format
  still need verification. Use the start and end samples in the 0.8.8 report
  to check that the same watcher and music stream processed more buffers
  during playback. Repeat after a cold boot and check bypass separately.

## What is where

| Path | What |
|---|---|
| `hmgapi/mod/` | the mod folder: `mod.json`, `patches.json`, `conf/carplay.md5`, `src/` (hooks.jar), `build.sh` (the build step HMG-API's `build-mod.sh` runs) |
| `hmgapi/rootd/` | the root channel (`RootChannel`, `ChannelCore`), built into `bin/rootd.jar` |
| `app/src/.../Host.java`, `ActCommand.java` | the app's paths per host (`Host.HMGAPI`, set to true by the mod build) and the channel's request format and allowlist |
| `pkg/bin/act.sh`, `boot.sh` | shared actions and boot sequence |
| `pkg/bin/host.sh` | HMG-API paths and operations sourced by both scripts when hmgapid supplies `HMGAPI_MOD_DIR` |
| `native/` | unchanged but for build options (`EQE_OUT`, `EQE_FX_DEFS`, `EQE_CPW_DEFS`, `EQE_NO_DRV`) and the layer's `CPW_HOOK` mode; unset, the build is byte for byte the upstream release's |
| `hmgapi/test/` | the port's own tests (`run.sh`) |
| `hmgapi/package.sh` | signed build with plan tests on the selected SDK map |

## How each part works under HMG-API

- **The EQ.** `libeqengine.so` goes to `/system/lib/soundfx` (an `add`, stock `absent`) and into
  Android's effects list through HMG-API's `effects` change. HMG-API takes an `effects` change
  only with `"stock": "any"` (it merges its entries onto the list as found, refuses a stock name
  or uuid, and puts the found bytes back at removal); the builder checks the effects file
  (MD5 `4d98c1b3…`) in each supplied tree. The manifest pairs SDK product prefixes
  with qualifying firmware. The effects hash check happens at build time. No bind mounts. HMG-API test-loads the library before it goes in the
  list, and its audio guard turns effects off after audio-server crashes.
- **Converter tables.** The filter loads
  `/data/hmgapi/mods/eq-engine/lib/libaudio-resampler.so` when Very high is
  selected and the library passes its check. The boot service sets
  `af.resampler.quality`, lowers it after unexpected audio-server restarts
  and resets it to 0 when EQ Engine is off.
- **48 kHz keeper.** `act.sh keep`, started by the boot step, as upstream. It never restarts
  Android's audio. Wireless CarPlay + Android Auto 3.0 creta.2 changes no audio policy or
  effects file, so there is nothing for the two to disagree on (the round trip with both checks
  their changed files).
- **EQ on CarPlay.** No copy of the car's library, nothing laid over it. The layer
  (`native/cpwatch.c` built with `CPW_HOOK`, `/data/hmgapi/mods/eq-engine/lib/eqe_cpwatch.so`) is loaded by the
  mod's hook (`hmgapi/mod/src`) in the CarPlay app (`com.daudio.app.dipo`) only, right after
  the app's own `Runtime.loadLibrary("CarPlayAndroid")` (point `framework.Runtime.loadLibrary`,
  observe, optional), when `act.sh cpwatch 1` has it on, EQ Engine isn't off, and both CarPlay
  libraries' md5s are in `conf/carplay.md5`. The layer then points libCarPlayAudio.so's four
  TinyALSA import slots at itself, as upstream does. If the guard removes
  `cpw_want`, the control thread fades the current stream to bypass and lets
  new streams pass through even while the EQ settings app is closed. `hmgapi/test/cp_overlap.py` shows on the car's
  file that Wireless's in-memory patch on the same library touches none of the bytes the layer
  reads or writes, and no page that holds an import slot.
- **Root actions.** NEMESIS's `root -c` is replaced by the mod's root channel: a root service
  (`"jar"`, app_process) on the abstract socket `@eqengine-root`. The kernel says who is calling
  (SO_PEERCRED) and only the EQ Engine app's user (from `/data/system/packages.list`, at each
  request) is answered. Requests are act.sh's words, never a shell command line, checked against
  the list of actions the app uses (`ActCommand.check`), each with its arguments checked: USB
  mount points, the app's files folder, numbers. The keeper, the car-start steps and the Lab
  driver watch aren't on it.
- **Audio restarts only in P.** Every audio-server restart goes through `restart_now`, which asks
  `hmgapid vehicle gear.park` and refuses unless it says 1: "Shift to P first, with the car
  switched on (READY)". The Creta reports P only once it is READY. Nothing restarts audio on
  its own. The HMG path checks Park again after the audio probes and before
  either restart signal. It checks the audio server's PID and process start
  time to avoid signalling a replacement process.
- **Lab driver watch** (a bind mount over the car's audio driver): not in this port; `act.sh lab`
  says so.
- **Removal.** HMG-API has no uninstall hook for mods, so EQ Engine keeps its state in the mod's
  folder (`/data/hmgapi/mods/eq-engine/var`, deleted with the mod; an update starts it over, as
  the NEMESIS install starts `state/` over) and the settings in the app's own folder
  (`/data/data/com.eqengine.app/eqengine`, deleted with the app). The scripts never make the
  mod's folder again once it is gone. The boot service stays asleep after it stops, so hmgapid's
  stop takes the keeper with it. `/system` goes back to the stock bytes (the round trip checks
  this).
- **What HMG-API keeps after removal**, by its own design: `/data/hmgapi/run/eq-engine/` (empty
  service folders hmgapid makes), `/data/hmgapi/logs/eq-engine/` (the services' output), and
  any settings in `/data/hmgapi/settings` (this mod has none).

## Building

Set `HMGAPI_SDK` to an unpacked 2.0 SDK and `STOCK` to the private stock
system directory. Supply your own external signing files via `MOD_KEY`
(with its .pub alongside), `SIGN_KS`, `SIGN_PASS_FILE` and `SIGN_ALIAS`.
Use the Android SDK, NDK r25c and Python 3 with NumPy and Pillow.
The build generates the four HMG-API tile icons using `hmgapi/tools/mkicons.py`.

Set `PRODUCT` to the product reported by HMG-API and `CAR_MAP` to its SDK map
(e.g. `SU2IEV.IND.0000.V103.001.260902` and `hyundai/su2iev/ind/260902`).
For one target, leave `EXTRA_TARGETS` unset. For a shared installer, set it to
a local TSV file containing one additional target per line. Each row has
three tab-separated fields in this order.

1. Product reported by HMG-API
2. Map directory relative to the SDK's `maps/`
3. Absolute path to that target's stock system directory

Keep the file outside the checkout. For example, with 260902 as the primary
target, add a second firmware with the following commands.

```sh
export EXTRA_TARGETS="$HOME/eq-extra.tsv"
printf '%s\t%s\t%s\n' 'SU2IEV.IND.0000.V102.001.260430' 'hyundai/su2iev/ind/260430' "$HOME/stock/260430/system" > "$EXTRA_TARGETS"
```

Run `bash hmgapi/package.sh` from a clean checkout. Every target must match its
map and framework hash, the supported effects configuration and an empty
filter destination. The build fails if any target fails these checks.
The package runs through the SDK planner for each supplied target.

CarPlay checks both factory libraries independently of Android EQ. In the
two Creta fixtures, 260902 matches the pair and 260430 has a different
`libCarPlayAudio.so`. Android EQ qualifies on both. No DSP or rate conversion
settings change when a target is added.

### Checking playback

Check wired and wireless playback separately. Play music continuously and
save two log exports to USB. In the watch status files, compare samples
with matching `pid`, `since_s` and stream number. Look for `eq=processing`
and a rising `eq_buffers` count. A microphone session can put the stream
in dry bypass. Read the rate from the matching open output stream.

Keep the existing CarPlay allowlist until each additional library pair has
passed import-layout checks and sustained playback tests. A new SDK map
alone does not qualify a CarPlay build.

The report also records the requested Hold library paths and whether the
JNI files are readable. These checks alone cannot demonstrate a successful
load. Review the report before sharing it.

### Off-car tests

```sh
python3 -B hmgapi/test/targets.py
bash hmgapi/test/run.sh
dash tests/act/hold-diagnostics.sh
mksh tests/act/hold-diagnostics.sh
```

See `tests/act/run.sh` for the full simulated action suite.
