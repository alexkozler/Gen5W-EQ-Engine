package com.eqengine.app;

import android.content.Context;

import java.io.File;

/**
 * Where EQ Engine's files are on the unit, for the host it was built for: NEMESIS (everything in
 * /data/eqengine, root actions through NEMESIS's root channel) or HMG-API (hmgapi/build.sh builds
 * the app with HMGAPI = true). With HMG-API the package's own files and EQ Engine's state are in
 * the mod's folder (state, Lab and CarPlay notes in var/, readable by the app), the settings and the
 * folder shared with the CarPlay app in this app's own data folder, and root actions go through the
 * mod's root channel (RootChannel, a local socket that answers this app's user only).
 */
final class Host {
    /** Set to true by hmgapi/build.sh for the HMG-API build. */
    static final boolean HMGAPI = false;

    private static final String NEM = "/data/eqengine";
    /** The HMG-API mod's own state (hmgapi/mod/mod.json "id": eq-engine; HMG-API deletes it with the mod). */
    static final String MOD_VAR = "/data/hmgapi/mods/eq-engine/var";
    /** This app's own folder for the settings and the CarPlay share (Android deletes it with the app). */
    static final String APP_D = "/data/data/com.eqengine.app/eqengine";

    static final String STATE_DIR = HMGAPI ? MOD_VAR + "/state" : NEM + "/state";
    static final String LAB = HMGAPI ? MOD_VAR + "/lab" : NEM + "/lab";
    static final String CPW = HMGAPI ? MOD_VAR + "/cpw" : NEM + "/cpw";
    static final String SETTINGS = HMGAPI ? APP_D + "/settings" : NEM + "/settings";
    static final String SHARE = HMGAPI ? APP_D + "/share" : NEM + "/share";
    /** The start of every root action's command (Root.run; with HMG-API the root channel takes its words). */
    static final String ACT = "sh /data/eqengine/bin/act.sh";

    private Host() {}

    /**
     * HMG-API: makes this app's settings folder (its own only) and the folder the CarPlay app reads
     * EQ on CarPlay's settings from (passable and readable by other users, as the NEMESIS installer
     * made /data/eqengine/share). Root never makes or changes anything in this app's folder except
     * a setting written as a whole new file (act.sh set_put).
     */
    static void prepare(Context ctx) {
        if (!HMGAPI) return;
        try {
            File top = new File(APP_D), set = new File(SETTINGS), share = new File(SHARE);
            if (!top.isDirectory() && !top.mkdirs()) return;
            top.setExecutable(true, false);
            if (!set.isDirectory()) set.mkdirs();
            if (!share.isDirectory()) share.mkdirs();
            share.setExecutable(true, false);
            share.setReadable(true, false);
        } catch (Throwable t) {
            EqLog.w("could not make the app's folders: " + t);
        }
    }
}
