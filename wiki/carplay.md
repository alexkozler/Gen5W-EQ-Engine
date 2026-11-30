# EQ on CarPlay

[Wiki home](README.md) · [EQ page](eq-page.md) · [Positional Sound](positional-sound.md) · [Settings](settings.md) ·
[Status and Diagnostics](status-and-diagnostics.md) · [Troubleshooting](troubleshooting.md)

CarPlay's music, wired or wireless, gets the same EQ (Easy or Expert), preamp, clip guard,
listening position, stereo width and mono bass as Android Auto, with the same filter code, at
CarPlay's own rate (44.1 or 48 kHz) and with nothing converted. The meter, the live view and the
Status page show CarPlay's music while it plays. Siri and calls are never processed. Added delay: 1.4 ms (the clip guard's
look-ahead), plus the seat delay if you set one.

Settings > EQ on CarPlay turns it off (CarPlay is flat at once) or on again (from the next car
start, or at once when it was on at this car start). If it cannot load, or the CarPlay app keeps restarting with it, it turns itself off and the
app says so the next time you open it.

If it does not work: [CarPlay has no EQ](troubleshooting.md#carplay-has-no-eq).

## How it works

CarPlay's music does not go through Android's audio server. The factory CarPlay app receives it
from the phone and writes it to the speaker link itself, with TinyALSA, at the stream's own rate:
usually 44.1 kHz, and 48 kHz when the phone sends that (seen on a Genesis G70, where it changed when
the iPhone's Camera app opened or closed). So no Android audio effect can reach it; EQ Engine has
to run inside that app.

- **At each car start**, before the CarPlay app starts, EQ Engine lays a small library of its own
  over the app's JNI library, `/system/lib/libCarPlayAndroid.so`, with an in-memory bind mount
  (nothing on the car is written). Android then starts the app from the zygote as it always does.
- When the app loads its JNI library, EQ Engine's library loads an **unchanged copy of the car's
  own file** (made by EQ Engine and checked by md5) and hands it the app's call, so the app works
  exactly as before. It then points four entries of the CarPlay audio library's import table
  (`pcm_open`, `pcm_close`, `pcm_write`, `pcm_read`, found from its dynamic symbol table) at its
  own functions. No code is changed.
- Each of those calls is handed on to the car's TinyALSA. The stream it treats as **music** is
  the one CarPlay opens on the main speaker link at 44.1 or 48 kHz, 16-bit stereo; that stream is
  first run through EQ Engine's filter, into a buffer of its own. CarPlay's music always comes that
  way. EQ Engine cannot see what a stream is for, so another sound CarPlay played there in that
  format while no music played would get the EQ too; a second stream while music plays is left
  alone. Siri and calls use other rates and are handed on untouched, and the music goes dry while
  the microphone is open.
- The app's settings reach it through a small file it reads ten times a second, so changes are
  heard within a fraction of a second. Its levels and live view come back the same way.
- Before it is used, at the install and again after a factory software update, EQ Engine checks it
  in a separate process: that it finds TinyALSA, and that the car's file is the library it expects.
- EQ Engine **does not restart the CarPlay app** to turn EQ on CarPlay on or off: that takes effect
  at the next car start. Restarting that app while a phone is connected loses the session (seen on
  the test car with test builds). The one exception: if EQ Engine's layer could not load, CarPlay
  cannot work in that run of the app anyway, so EQ Engine takes the layer off and restarts the app
  once, and only when it finds no phone connected; otherwise it asks you to restart the car.
- If the CarPlay app restarts twice within two minutes with it, or the library cannot load, EQ
  Engine takes it off (from the CarPlay app's next start), turns the switch off and tells you.

## With other add-ons

Add-ons such as HMG-API hook the CarPlay app when Android starts it from the zygote, and HMG-API's
wireless package patches the CarPlay libraries in memory after checking their md5 at their path.
EQ Engine keeps out of their way:
- the app is always started by Android from the zygote, never by EQ Engine, so their hooks are set
  up as usual;
- EQ Engine stands in only for `libCarPlayAndroid.so`. It never lays anything over the CarPlay
  libraries those patches check (`libCarPlayAudio.so`, `libCarPlayCore.so`, `libCarPlayUtils.so`,
  `libiap2session.so`), so their patches go in unchanged;
- it was tested with HMG-API and its wireless CarPlay and Android Auto package: wired and wireless
  CarPlay played through EQ Engine with HMG-API's hooks in the app. Diagnostics shows whether
  HMG-API's hooks are in the CarPlay app;
- if another package has laid a file of its own over `libCarPlayAndroid.so`, EQ on CarPlay stays
  off (and says so) rather than covering it, and turning EQ Engine off, uninstalling it or the
  rescue stick never take another package's mount away: EQ Engine unmounts only its own files
  (checked by md5);
- **NEMESIS 1.17's LivePatch** shows a folder in which a package adds a new file through a
  read-only layer of symlinks laid over the whole folder, pointing at a view of the stock files.
  Enhanced Phone Projection 3.x adds one to `/system/lib`. That view is a private mount: a file
  laid over one of its files reaches only the mount namespace it was laid over in, and on a car
  with this setup Android's zygote, which starts the CarPlay app, is in another one. A file laid
  over `libCarPlayAndroid.so` before the layer was built is hidden by it as well. Either way the
  CarPlay app gets the factory library, and through 0.7.8 EQ Engine then took the factory file it
  saw for another package's: EQ on CarPlay stayed off and said "another package has a file laid
  over /system/lib/libCarPlayAndroid.so".
- From 0.8.0, EQ Engine lays its file over once Android's zygote runs (LivePatch builds its layers
  just before it), on the file the layer points to, inside the zygote's mount namespace when that
  is another one, and tells another package's file from the factory one by what the CarPlay app
  would open. If the layer is built again later, or a new zygote starts, EQ Engine's background
  check lays it over again for the CarPlay app's next start. Turning it off, uninstalling and the
  rescue stick take it off there too.
- This needs NEMESIS 1.17 and a package that adds a file there: NEMESIS 1.17 on its own, HMG-API's
  wireless package, or Enhanced Phone Projection on older NEMESIS (which writes `/system` itself)
  do not build such a layer, and EQ Engine works as before there. Tested with Enhanced Phone
  Projection 3.0.0 on NEMESIS 1.17 on the Tucson in [Verified vehicles](../README.md#verified-vehicles), whose
  zygote does run in a mount namespace of its own.
