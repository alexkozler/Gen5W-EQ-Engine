package com.eqengine.app;

import java.io.File;
import java.io.FileOutputStream;

/**
 * What Android plays on its main output now, and at which rate of its own (0.9.0). Only the audio server's dump says
 * so, which an app may not read: while the screen shows, want() asks EQ Engine's keeper (act.sh, play_tick) to look,
 * and read() takes what it found. On the background thread only.
 */
final class NowPlaying {
    private static final String WANT = "/data/eqengine/share/play_want";
    private static final String FILE = "/data/eqengine/state/playing", CP_ANDROID = "/data/eqengine/state/cp_android";
    /** The keeper takes a request for 8 s. */
    private static final int ASK_EVERY_S = 4;
    private static int askedAt = -1000, askedFor;

    /** The main output's rate; 0: not known. */
    int out;
    /** The playing music's own rate; 0: nothing plays, or not known. */
    int rate;
    /** The program that plays it ("" when Android's audio server plays it itself, as Bluetooth audio, or not known). */
    String app = "";
    /** The factory CarPlay app has had a track on the main output at this car start: CarPlay plays through Android. */
    boolean carPlayAndroid;

    /** Asks for a look every `every` seconds. */
    static void want(int every) {
        int now = uptime();
        if (now < 0 || every == askedFor && now - askedAt < ASK_EVERY_S && now >= askedAt) return;
        askedAt = now;
        askedFor = every;
        File f = new File(WANT), t = new File(WANT + ".tmp");
        FileOutputStream o = null;
        try {
            o = new FileOutputStream(t);
            o.write((now + " " + every + "\n").getBytes("US-ASCII"));
            o.close();
            o = null;
            t.renameTo(f);
        } catch (Throwable ignored) {
            // the folder is made at the install; without it the pages leave out what plays
        } finally {
            Root.close(o);
        }
    }

    static NowPlaying read(int msPid) {
        NowPlaying n = new NowPlaying();
        n.carPlayAndroid = new File(CP_ANDROID).exists();
        int at = -1, server = -1, best = -1;
        for (String l : Root.readLines(new File(FILE), 40)) {
            if (l.startsWith("at=")) at = num(l.substring(3));
            else if (l.startsWith("server=")) server = num(l.substring(7));
            else if (l.startsWith("out=")) n.out = num(l.substring(4));
            else if (l.startsWith("track=")) {
                String[] p = l.substring(6).trim().split(" ");
                if (p.length != 3 || num(p[2]) <= 0) continue;
                String app = num(p[0]) == msPid ? "" : name(num(p[0]));
                // EQ Engine's own silent track (a 48 kHz switch)
                if (app.contains("app_process") || app.startsWith("com.eqengine")) continue;
                // the phone's music first, then the music stream (3), then whatever plays
                int w = known(app) ? 2 : num(p[1]) == 3 ? 1 : 0;
                if (w > best) {
                    best = w;
                    n.app = app;
                    n.rate = num(p[2]);
                }
            }
        }
        int age = uptime() - at;
        // written for the audio server that runs now, and not left from a screen closed a while ago
        if (at < 0 || server != msPid || age < -2 || age > askedFor + ASK_EVERY_S + 4) {
            n.out = n.rate = 0;
            n.app = "";
        }
        return n;
    }

    private static boolean known(String app) {
        return MainActivity.isCarPlay(app) || app.startsWith("com.google.android.projection");
    }

    /** The app's name for the screen: only CarPlay and Android Auto have one. */
    String shownName() {
        return known(app) ? MainActivity.ownerName(app) : "";
    }

    private static String name(int pid) {
        String c = pid > 0 ? Root.readFirstLine(new File("/proc/" + pid + "/cmdline")) : null;
        if (c == null) return "";
        int nul = c.indexOf('\0');
        return nul >= 0 ? c.substring(0, nul) : c;
    }

    private static int uptime() {
        String u = Root.readFirstLine(new File("/proc/uptime"));
        int dot = u == null ? -1 : u.indexOf('.');
        return dot > 0 ? num(u.substring(0, dot)) : -1;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
