package com.eqengine.app;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The root channel's work, apart from the socket (plain Java: tested on a PC, hmgapi/test): who may
 * ask (the EQ Engine app's user only, from Android's package list at each request: a reinstall can
 * give the app a new one), what may be asked (ActCommand.check) and how it runs (act.sh with its
 * words as arguments, never through a shell command line, with a time limit).
 */
final class ChannelCore {
    static final String PKG = "com.eqengine.app";

    final File packagesList;
    final String sh;
    final String act;
    final Map<String, String> baseEnv;

    ChannelCore(File packagesList, String sh, String act, Map<String, String> baseEnv) {
        this.packagesList = packagesList;
        this.sh = sh;
        this.act = act;
        this.baseEnv = baseEnv;
    }

    /** The app's user id from Android's package list ("<package> <uid> ..."), or -1. */
    static int appUid(File packagesList) {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(packagesList));
            String l;
            while ((l = r.readLine()) != null) {
                String[] f = l.trim().split("\\s+");
                if (f.length >= 2 && PKG.equals(f[0])) {
                    int u = Integer.parseInt(f[1]);
                    // apps' users only: never root's, system's or another fixed system user
                    return u >= 10000 ? u : -1;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (r != null) try {
                r.close();
            } catch (IOException ignored) {
            }
        }
        return -1;
    }

    /** null when this caller may ask at all; else why not. */
    String refuseCaller(int peerUid) {
        int app = appUid(packagesList);
        if (app < 0) return "the EQ Engine app is not installed";
        if (peerUid != app) return "only the EQ Engine app may use this (caller uid " + peerUid + ")";
        return null;
    }

    /** One request: reads it, checks it, runs it and answers "<act.sh's output>(exit N)". Returns N. */
    int serve(int peerUid, InputStream in, OutputStream out) throws IOException {
        String no = refuseCaller(peerUid);
        if (no != null) return answer(out, "refused: " + no + "\n", 13, null);
        ActCommand c = ActCommand.read(in);
        no = ActCommand.check(c);
        if (no != null) return answer(out, "refused: " + no + "\n", 2, c);
        return run(c, out);
    }

    private int run(ActCommand c, OutputStream out) throws IOException {
        List<String> argv = new ArrayList<String>();
        argv.add(sh);
        argv.add(act);
        argv.addAll(c.args);
        ProcessBuilder pb = new ProcessBuilder(argv).redirectErrorStream(true);
        Map<String, String> env = pb.environment();
        env.clear();
        env.putAll(baseEnv);
        if (c.notify) env.put("EQE_CPW_NOTIFY", "1");
        final Process p;
        try {
            p = pb.start();
        } catch (IOException e) {
            return answer(out, "act.sh could not be started: " + e.getMessage() + "\n", 1, c);
        }
        p.getOutputStream().close();
        final int limit = ActCommand.timeLimit(c);
        final boolean[] killed = {false};
        Thread watch = new Thread(new Runnable() {
            public void run() {
                // (Process.waitFor with a time limit is not in Android 4.4)
                long end = System.currentTimeMillis() + limit * 1000L;
                while (System.currentTimeMillis() < end) {
                    try {
                        p.exitValue();
                        return;
                    } catch (IllegalThreadStateException running) {
                    }
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                killed[0] = true;
                p.destroy();
            }
        }, "eqengine-root-limit");
        watch.setDaemon(true);
        watch.start();
        StringBuilder sb = new StringBuilder();
        InputStream o = p.getInputStream();
        byte[] b = new byte[4096];
        int n;
        java.io.ByteArrayOutputStream raw = new java.io.ByteArrayOutputStream();
        while ((n = o.read(b)) > 0) if (raw.size() < 8000) raw.write(b, 0, Math.min(n, 8000 - raw.size()));
        int rc;
        try {
            rc = p.waitFor();
        } catch (InterruptedException e) {
            rc = 1;
        }
        sb.append(new String(raw.toByteArray(), "UTF-8"));
        if (killed[0]) {
            sb.append("stopped after ").append(limit).append(" s\n");
            rc = 124;
        }
        return answer(out, sb.toString(), rc, c);
    }

    int answer(OutputStream out, String text, int rc, ActCommand c) throws IOException {
        out.write((text + "(exit " + rc + ")\n").getBytes("UTF-8"));
        out.flush();
        return rc;
    }
}
