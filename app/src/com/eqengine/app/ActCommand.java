package com.eqengine.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One root action for act.sh, as the HMG-API build sends it to the mod's root channel
 * (RootChannel, hmgapi/src): act.sh's words, never a shell command line. The app builds its
 * actions as "sh /data/eqengine/bin/act.sh verb 'arg' ..." for NEMESIS's root channel; parse()
 * takes the same text apart, so every place in the app stays as it is.
 *
 * check() is the channel's list of what the app may ask for: the actions the app uses, each with
 * its own arguments checked (USB sticks' mount points, the app's own files folder, numbers).
 * Nothing else reaches act.sh: not the keeper, the car-start steps or the Lab's driver watch.
 *
 * Plain Java (no Android), shared by the app and the channel, tested on a PC (hmgapi/test).
 */
final class ActCommand {
    /** The channel's socket, in Linux's abstract namespace. */
    static final String SOCKET = "eqengine-root";
    /** The app's own files folder (getFilesDir; its log is there). */
    static final String APP_FILES = "/data/data/com.eqengine.app/files";
    private static final String PREFIX = "sh /data/eqengine/bin/act.sh ";
    private static final String NOTIFY = "EQE_CPW_NOTIFY=1 ";
    private static final String MAGIC = "EQE1";
    static final int MAX_ARGS = 16, MAX_ARG = 512;

    /** EQE_CPW_NOTIFY=1 for act.sh (cpwatch only). */
    final boolean notify;
    /** The verb, then its arguments. */
    final List<String> args;

    ActCommand(boolean notify, List<String> args) {
        this.notify = notify;
        this.args = Collections.unmodifiableList(new ArrayList<String>(args));
    }

    String verb() {
        return args.isEmpty() ? "" : args.get(0);
    }

    /**
     * The app's command text -> words: an optional "EQE_CPW_NOTIFY=1 ", act.sh's path, then words
     * split at spaces, a word in single quotes taken whole (the app quotes paths that way). null if it
     * is anything else.
     */
    static ActCommand parse(String command) {
        if (command == null) return null;
        boolean notify = false;
        String c = command;
        if (c.startsWith(NOTIFY)) {
            notify = true;
            c = c.substring(NOTIFY.length());
        }
        if (!c.startsWith(PREFIX)) return null;
        c = c.substring(PREFIX.length());
        List<String> words = new ArrayList<String>();
        int i = 0, n = c.length();
        while (i < n) {
            char ch = c.charAt(i);
            if (ch == ' ') {
                i++;
                continue;
            }
            if (ch == '\'') {
                int e = c.indexOf('\'', i + 1);
                if (e < 0) return null;
                words.add(c.substring(i + 1, e));
                i = e + 1;
                if (i < n && c.charAt(i) != ' ') return null;
            } else {
                int e = c.indexOf(' ', i);
                if (e < 0) e = n;
                String w = c.substring(i, e);
                if (w.indexOf('\'') >= 0) return null;
                words.add(w);
                i = e;
            }
        }
        if (words.isEmpty() || words.size() > MAX_ARGS) return null;
        return new ActCommand(notify, words);
    }

    /** "EQE1 <notify 0|1> <count>\n", then each word on a line of its own. */
    byte[] encode() {
        StringBuilder b = new StringBuilder();
        b.append(MAGIC).append(' ').append(notify ? 1 : 0).append(' ').append(args.size()).append('\n');
        for (String a : args) b.append(a).append('\n');
        try {
            return b.toString().getBytes("UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** One request from the channel's socket (at most MAX_ARGS words of MAX_ARG bytes); null if malformed. */
    static ActCommand read(InputStream in) throws IOException {
        String head = line(in, 32);
        if (head == null) return null;
        String[] h = head.split(" ");
        if (h.length != 3 || !MAGIC.equals(h[0]) || !("0".equals(h[1]) || "1".equals(h[1]))) return null;
        int count;
        try {
            count = Integer.parseInt(h[2]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (count < 1 || count > MAX_ARGS) return null;
        List<String> a = new ArrayList<String>();
        for (int i = 0; i < count; i++) {
            String w = line(in, MAX_ARG);
            if (w == null) return null;
            a.add(w);
        }
        return new ActCommand("1".equals(h[1]), a);
    }

    private static String line(InputStream in, int max) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        while (true) {
            int c = in.read();
            if (c < 0) return null;
            if (c == '\n') break;
            if (b.size() >= max) return null;
            b.write(c);
        }
        return new String(b.toByteArray(), "UTF-8");
    }

    /** null when the channel may run it; else why not. */
    static String check(ActCommand c) {
        if (c == null) return "not an EQ Engine action";
        List<String> a = c.args;
        for (String w : a)
            for (int i = 0; i < w.length(); i++)
                if (w.charAt(i) < 0x20 || w.charAt(i) == 0x7f) return "a control character in an argument";
        String v = c.verb();
        int n = a.size();
        if (c.notify && !"cpwatch".equals(v)) return "EQE_CPW_NOTIFY is for cpwatch only";
        if ("on".equals(v) || "off".equals(v)) return n == 1 ? null : "no arguments";
        if ("restart".equals(v)) return n == 1 || (n == 2 && oneOf(a.get(1), "0", "3", "4")) ? null : "usage: restart [0|3|4]";
        if ("conv".equals(v)) return n == 2 && oneOf(a.get(1), "0", "3", "4") ? null : "usage: conv 0|3|4";
        if ("cpwatch".equals(v)) return n == 2 && oneOf(a.get(1), "0", "1") ? null : "usage: cpwatch 0|1";
        if ("trace".equals(v)) return n == 2 && number(a.get(1), 300) ? null : "usage: trace <seconds>";
        if ("open".equals(v))
            return n == 2 && a.get(1).matches("com\\.android\\.soundsettings/[A-Za-z0-9_.$]{1,120}") ? null : "only Sound Settings screens";
        if ("shot".equals(v)) return n == 3 && usb(a.get(1)) && number(a.get(2), 30) ? null : "usage: shot <USB stick> <seconds>";
        if ("curves".equals(v))
            return n == 3 && oneOf(a.get(1), "save", "load") && usb(a.get(2)) ? null : "usage: curves save|load <USB stick>";
        if ("save".equals(v))
            return (n == 3 || (n == 4 && oneOf(a.get(3), "0", "1"))) && usb(a.get(1)) && APP_FILES.equals(a.get(2)) ? null
                    : "usage: save <USB stick> <the app's files folder> [0|1]";
        if ("report".equals(v))
            return n == 4 && usb(a.get(1)) && APP_FILES.equals(a.get(2)) && number(a.get(3), 600) ? null
                    : "usage: report <USB stick> <the app's files folder> <seconds>";
        if ("crashsave".equals(v)) {
            if (n < 2 || !APP_FILES.equals(a.get(1))) return "usage: crashsave <the app's files folder> <USB stick>...";
            for (int i = 2; i < n; i++) if (!usb(a.get(i))) return "not a USB stick: " + a.get(i);
            return null;
        }
        return "not an action the app may ask for: " + v;
    }

    /** At most this long (s) before the channel stops the action: the app's own waits, with room. */
    /**
     * The app's side of the channel: who is listening on the socket (the kernel's SO_PEERCRED of the
     * listener). Only root, EQ Engine's root service run by hmgapid, is sent a request: any app can
     * open an abstract socket of that name first. null when it may be sent, otherwise why not.
     */
    static String serverRefusal(int uid) {
        if (uid == 0) return null;
        return "EQ Engine's root service is not the one listening (the socket @" + SOCKET + " belongs to user " + uid
                + ", not root): nothing was sent. Restart the head unit; if this stays, remove apps you don't know.";
    }

    static int timeLimit(ActCommand c) {
        String v = c.verb();
        if ("trace".equals(v)) return 300 + 60;
        if ("report".equals(v)) return 600 + 120;
        if ("save".equals(v) || "curves".equals(v)) return 300;
        if ("crashsave".equals(v)) return 60;
        if ("shot".equals(v)) return 30 + 60;
        return 180;
    }

    /** A USB stick's mount point as Root.usbRoots lists them (vold's raw mount or its /storage view). */
    static boolean usb(String p) {
        return p.matches("/(mnt/media_rw|storage)/usb[A-Za-z0-9_-]{0,16}");
    }

    private static boolean number(String s, int max) {
        if (s.length() == 0 || s.length() > 4) return false;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        return Integer.parseInt(s) <= max;
    }

    private static boolean oneOf(String s, String... ok) {
        for (String o : ok) if (o.equals(s)) return true;
        return false;
    }
}
