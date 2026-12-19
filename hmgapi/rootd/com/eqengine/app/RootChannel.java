package com.eqengine.app;

import android.net.LocalServerSocket;
import android.net.LocalSocket;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * EQ Engine's root channel for HMG-API (mod.json service "root", run as root by hmgapid with
 * app_process): what NEMESIS's "nemesis root -c" was for the app, narrowed to act.sh's actions the
 * app uses. A local socket in Linux's abstract namespace (@eqengine-root); the kernel says who is
 * calling (SO_PEERCRED), and only the EQ Engine app's user is answered (ChannelCore). Each request
 * is act.sh's words (ActCommand), checked against its list, and act.sh runs with them as arguments.
 */
public final class RootChannel {
    private static final int MAX_AT_ONCE = 3;

    public static void main(String[] args) throws Exception {
        String mod = System.getenv("HMGAPI_MOD_DIR");
        if (mod == null || !new File(mod, "mod.json").isFile()) {
            System.out.println("no HMGAPI_MOD_DIR: run by hmgapid as the mod's service");
            System.exit(2);
        }
        Map<String, String> env = new HashMap<String, String>();
        for (String k : new String[] {"PATH", "LD_LIBRARY_PATH", "ANDROID_ROOT", "ANDROID_DATA", "ANDROID_ASSETS", "BOOTCLASSPATH",
                "EXTERNAL_STORAGE", "ASEC_MOUNTPOINT", "LOOP_MOUNTPOINT", "ANDROID_PROPERTY_WORKSPACE", "ANDROID_SOCKET_zygote",
                "HMGAPI_MOD", "HMGAPI_MOD_DIR", "HMGAPI_DATA"}) {
            String v = System.getenv(k);
            if (v != null) env.put(k, v);
        }
        env.put("HMGAPI_SERVICE", "root");
        final ChannelCore core = new ChannelCore(new File("/data/system/packages.list"), "/system/bin/sh", mod + "/bin/act.sh", env);
        LocalServerSocket server;
        try {
            server = new LocalServerSocket(ActCommand.SOCKET);
        } catch (java.io.IOException e) {
            // (the app talks only to a root listener, so a name taken by another process gets nothing
            // from it; hmgapid starts this service again a little later)
            System.out.println("cannot listen on @" + ActCommand.SOCKET + " (" + e.getMessage()
                    + "): another process holds the name; the EQ Engine app sends nothing to it");
            System.exit(1);
            return;
        }
        System.out.println("listening on @" + ActCommand.SOCKET + " for the EQ Engine app (uid " + ChannelCore.appUid(core.packagesList) + ")");
        final AtomicInteger running = new AtomicInteger();
        final File modJson = new File(mod, "mod.json");
        while (modJson.isFile()) {
            final LocalSocket s = server.accept();
            if (running.incrementAndGet() > MAX_AT_ONCE) {
                running.decrementAndGet();
                try {
                    core.answer(s.getOutputStream(), "busy: too many EQ Engine actions at once\n", 75, null);
                } catch (Throwable ignored) {
                }
                close(s);
                continue;
            }
            new Thread(new Runnable() {
                public void run() {
                    try {
                        int uid = s.getPeerCredentials().getUid();
                        s.setSoTimeout(5000);   // the request; the answer is written as act.sh runs
                        long t0 = System.currentTimeMillis();
                        int rc = core.serve(uid, s.getInputStream(), s.getOutputStream());
                        System.out.println("uid " + uid + ": exit " + rc + " (" + (System.currentTimeMillis() - t0) / 1000 + " s)");
                    } catch (Throwable t) {
                        System.out.println("request failed: " + t);
                    } finally {
                        close(s);
                        running.decrementAndGet();
                    }
                }
            }, "eqengine-root").start();
        }
        System.exit(0);
    }

    private static void close(LocalSocket s) {
        try {
            s.close();
        } catch (Throwable ignored) {
        }
    }
}
