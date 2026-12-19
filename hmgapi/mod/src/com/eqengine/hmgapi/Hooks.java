package com.eqengine.hmgapi;

import hmgapi.hook.LoadedApp;
import hmgapi.hook.MethodHook;
import hmgapi.hook.ModContext;
import hmgapi.hook.ModEntry;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * EQ on CarPlay for HMG-API: loads EQ Engine's CarPlay layer (native/cpwatch.c built with
 * CPW_HOOK, from the installed mod directory) into the factory CarPlay app, right
 * after the app has loaded its own JNI library (framework.Runtime.loadLibrary "CarPlayAndroid",
 * an observe hook). Nothing is laid over the app's library, no copy of it is made, and the app is
 * never restarted for it.
 *
 * Only in the CarPlay app's main process, and only when act.sh has it on (state/cpw_want, written
 * by "act.sh cpwatch 1" after its checks), EQ Engine is not off (state/disabled), the layer is the
 * one this package carries, and both of the app's CarPlay libraries are builds it was checked on
 * (conf/carplay.md5). Anything else: nothing is loaded, and the log says why.
 */
public final class Hooks extends ModEntry {
    static final String DIPO = "com.daudio.app.dipo";
    static final String POINT = "framework.Runtime.loadLibrary";
    static final String LAYER = "/data/hmgapi/mods/eq-engine/lib/eqe_cpwatch.so";
    static final String STATE = "/data/hmgapi/mods/eq-engine/var/state/";
    static final String[] LIBS = {"libCarPlayAndroid.so", "libCarPlayAudio.so"};

    /** Read in the zygote (root): the mod's conf folder isn't readable by the CarPlay app. */
    static final Set<String> KNOWN = new HashSet<String>();
    static volatile String layerMd5;
    static final AtomicBoolean TRIED = new AtomicBoolean();

    @Override
    public void zygoteInit(ModContext mod) {
        try {
            for (String l : lines(new File(mod.dir, "conf/carplay.md5"))) {
                String[] f = l.trim().split("\\s+");
                if (f.length >= 2 && f[1].matches("[0-9a-f]{32}")) KNOWN.add(f[0] + " " + f[1]);
            }
            for (String l : lines(new File(mod.dir, "conf/eqe_cpwatch.md5"))) {
                if (l.trim().matches("[0-9a-f]{32}")) layerMd5 = l.trim();
            }
            // md5s of the factory CarPlay libraries, once here (ModContext keeps them for every app)
            for (String l : LIBS) ModContext.md5("/system/lib/" + l);
        } catch (Throwable t) {
            mod.error("reading the CarPlay checks", t);
        }
    }

    @Override
    public void appLoaded(final ModContext mod, LoadedApp app) {
        if (!DIPO.equals(app.packageName) || !DIPO.equals(app.processName)) return;
        Object m = null;
        try {
            m = mod.hook(app.classLoader, POINT, new MethodHook() {
                @Override
                protected void afterHookedMethod(Param p) {
                    if (p.hasThrowable() || p.args.length < 1 || !"CarPlayAndroid".equals(p.args[0])) return;
                    load(mod, "after the app loaded libCarPlayAndroid.so");
                }
            });
        } catch (Throwable t) {
            mod.error("hooking " + POINT, t);
        }
        if (m == null) mod.log("EQ on CarPlay: " + POINT + " is not mapped on this car; only a library already loaded is looked at");
        // the app's library loaded before this (not seen so far): the layer goes in now
        if (mapped("libCarPlayAndroid.so")) load(mod, "the app had already loaded libCarPlayAndroid.so");
    }

    /** Why EQ on CarPlay isn't to be loaded in this start of the app, or null. */
    static String why() {
        if (new File(STATE + "disabled").exists()) return "EQ Engine is off";
        String want = first(new File(STATE + "cpw_want"));
        if (want == null || !want.startsWith("1 ")) return "it is off (state/cpw_want)";
        for (String l : LIBS) {
            String md5 = ModContext.md5("/system/lib/" + l);
            if (md5 == null || !KNOWN.contains(l + " " + md5)) return l + " is not a build it was checked on (md5 " + md5 + ")";
        }
        String lm = layerDigest();
        if (layerMd5 == null || !layerMd5.equals(lm)) return "the layer " + LAYER + " is not this package's (md5 " + lm + ")";
        return null;
    }

    // ModContext caches hashes across forks. The installed mod may have changed
    // since zygoteInit, so check the actual readable file in the app process.
    static String layerDigest() {
        try (FileInputStream in = new FileInputStream(LAYER)) {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
            StringBuilder hex = new StringBuilder();
            for (byte b : md.digest()) hex.append(Integer.toHexString(256 + (b & 255)).substring(1));
            return hex.toString();
        } catch (Exception ignored) {
            return null;
        }
    }

    static void load(ModContext mod, String when) {
        if (!TRIED.compareAndSet(false, true)) return;
        String no = why();
        if (no != null) {
            mod.log("EQ on CarPlay not loaded: " + no);
            return;
        }
        try {
            System.load(LAYER);
            mod.log("EQ on CarPlay: layer loaded " + when);
        } catch (Throwable t) {
            mod.error("EQ on CarPlay: the layer did not load", t);
        }
    }

    static boolean mapped(String name) {
        for (String l : lines(new File("/proc/self/maps"))) if (l.endsWith("/" + name)) return true;
        return false;
    }

    static String first(File f) {
        java.util.List<String> l = lines(f);
        return l.isEmpty() ? null : l.get(0);
    }

    static java.util.List<String> lines(File f) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(f));
            String s;
            while ((s = r.readLine()) != null && out.size() < 4000) out.add(s);
        } catch (Throwable ignored) {
        } finally {
            if (r != null) try {
                r.close();
            } catch (Throwable ignored) {
            }
        }
        return out;
    }
}
