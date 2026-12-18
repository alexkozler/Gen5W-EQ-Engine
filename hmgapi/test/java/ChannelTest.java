package com.eqengine.app;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileWriter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** The root channel's checks, on a PC: who may ask, what may be asked, how act.sh is run. */
public final class ChannelTest {
    static int pass, fail;

    static void ok(String what, boolean c) {
        if (c) pass++;
        else fail++;
        System.out.println((c ? "  ok   " : "  FAIL ") + what);
    }

    static String allowed(String cmd) {
        return ActCommand.check(ActCommand.parse(cmd));
    }

    public static void main(String[] a) throws Exception {
        String act = "sh /data/eqengine/bin/act.sh";
        String files = "'/data/data/com.eqengine.app/files'";
        System.out.println("== what the app asks for, as it writes it, is let through");
        for (String c : new String[] {act + " on", act + " off", act + " restart", act + " restart 4", act + " restart 0",
                act + " conv 3", act + " cpwatch 1", act + " cpwatch 0", "EQE_CPW_NOTIFY=1 " + act + " cpwatch 1",
                act + " open com.android.soundsettings/com.android.soundsettings.SoundSettingsActivity", act + " trace 120",
                act + " shot '/mnt/media_rw/usb0' 5", act + " curves save '/storage/usb1'", act + " curves load '/mnt/media_rw/usb0'",
                act + " save '/mnt/media_rw/usb0' " + files + " 1", act + " save '/storage/usb0' " + files,
                act + " report '/mnt/media_rw/usb0' " + files + " 30",
                act + " crashsave " + files + " '/mnt/media_rw/usb0' '/storage/usb0'", act + " crashsave " + files})
            ok(c.substring(c.indexOf("act.sh") + 7) + (c.startsWith("EQE") ? " (notify)" : ""), allowed(c) == null);

        System.out.println("== anything else is refused");
        String[][] no = {
            {"the keeper", act + " keep"}, {"the car-start step", act + " cpwboot"}, {"the keeper's guard", act + " cpwguard"},
            {"the driver watch (dropped)", act + " lab 1"}, {"an unknown verb", act + " sh -c id"},
            {"a converter that isn't one", act + " restart 5"}, {"restart with two words", act + " restart 4 4"},
            {"on with an argument", act + " on now"},
            {"a folder that isn't a stick", act + " save '/data/system' " + files},
            {"a stick path going up", act + " save '/mnt/media_rw/usb0/../../data' " + files},
            {"another app's folder", act + " save '/mnt/media_rw/usb0' '/data/data/com.other/files'"},
            {"a shell word in a stick's place", act + " shot '/mnt/media_rw/usb0;reboot' 5"},
            {"a command substitution", act + " trace $(reboot)"}, {"a long trace", act + " trace 99999"},
            {"notify for another verb", "EQE_CPW_NOTIFY=1 " + act + " off"},
            {"another app's screen", act + " open com.android.settings/.Settings"},
            {"another script", "sh /data/local/tmp/x.sh on"}, {"a prefix with more", "rm -rf / ; " + act + " on"},
            {"an open quote", act + " shot '/mnt/media_rw/usb0 5"}, {"a quote inside a word", act + " trace 1'2'"},
            {"a crashsave with no app folder", act + " crashsave '/mnt/media_rw/usb0'"},
            {"a report that runs too long", act + " report '/mnt/media_rw/usb0' " + files + " 9000"}};
        for (String[] n : no) ok(n[0], allowed(n[1]) != null);
        ok("a newline inside an argument", ActCommand.check(new ActCommand(false, Arrays.asList("shot", "/mnt/media_rw/usb0\nx", "5"))) != null);
        ok("nothing at all", ActCommand.check(null) != null);
        ok("the app sends to a root listener", ActCommand.serverRefusal(0) == null);
        ok("the app sends nothing to another app's listener (socket squatted), and says why",
                ActCommand.serverRefusal(10057) != null && ActCommand.serverRefusal(10057).contains("not root"));
        ok("nor to a system listener", ActCommand.serverRefusal(1000) != null);

        System.out.println("== the request on the socket");
        ActCommand c = ActCommand.parse("EQE_CPW_NOTIFY=1 " + act + " cpwatch 1");
        ActCommand r = ActCommand.read(new ByteArrayInputStream(c.encode()));
        ok("read back as sent", r != null && r.notify && r.args.equals(Arrays.asList("cpwatch", "1")));
        ok("a wrong header", ActCommand.read(new ByteArrayInputStream("EQE2 0 1\non\n".getBytes())) == null);
        ok("more words than it said", ActCommand.read(new ByteArrayInputStream("EQE1 0 3\non\n".getBytes())) == null);
        ok("too many words", ActCommand.read(new ByteArrayInputStream("EQE1 0 99\n".getBytes())) == null);
        StringBuilder big = new StringBuilder("EQE1 0 1\n");
        for (int i = 0; i < 2000; i++) big.append('a');
        ok("a word too long", ActCommand.read(new ByteArrayInputStream((big + "\n").getBytes())) == null);

        System.out.println("== who may ask: the app's user only, from Android's package list");
        File t = new File(a[0]);
        File pl = new File(t, "packages.list");
        write(pl, "com.android.x 1000 0 /data/data/com.android.x platform none\ncom.eqengine.app 10045 0 /data/data/com.eqengine.app default 3003\n");
        ok("the app's uid from packages.list", ChannelCore.appUid(pl) == 10045);
        write(new File(t, "sys.list"), "com.eqengine.app 1000 0 /data/data/com.eqengine.app platform none\n");
        ok("a system uid for the app's name is not taken", ChannelCore.appUid(new File(t, "sys.list")) == -1);
        ok("no list: no app", ChannelCore.appUid(new File(t, "none.list")) == -1);

        File mark = new File(t, "ran.txt");
        File stub = new File(t, "act.sh");
        write(stub, "for x in \"$@\"; do echo \"arg[$x]\"; done; echo \"notify[$EQE_CPW_NOTIFY]\"; echo ran >> " + mark + "\nexit 3\n");
        Map<String, String> env = new HashMap<String, String>();
        env.put("PATH", "/usr/bin:/bin");
        ChannelCore core = new ChannelCore(pl, "/bin/sh", stub.getPath(), env);
        String out = serve(core, 10046, act + " on");
        ok("another app's uid: refused, act.sh not run", out.contains("refused: only the EQ Engine app") && out.endsWith("(exit 13)\n") && !mark.exists());
        out = serve(core, 1000, act + " on");
        ok("the system uid: refused", out.contains("refused") && !mark.exists());
        out = serve(core, 0, act + " on");
        ok("root itself: refused (the app's user only)", out.contains("refused") && !mark.exists());
        out = serve(core, 10045, act + " keep");
        ok("the app, a verb not on the list: refused, act.sh not run", out.contains("refused: not an action") && out.endsWith("(exit 2)\n") && !mark.exists());
        out = serve(core, 10045, act + " save '/mnt/media_rw/usb0' " + files + " 1");
        ok("the app, an action on the list: act.sh runs with its words as arguments",
                out.contains("arg[save]\narg[/mnt/media_rw/usb0]\narg[/data/data/com.eqengine.app/files]\narg[1]\n") && mark.exists());
        ok("act.sh's exit code is passed on", out.endsWith("(exit 3)\n"));
        ok("no notify unless asked", out.contains("notify[]"));
        out = serve(core, 10045, "EQE_CPW_NOTIFY=1 " + act + " cpwatch 1");
        ok("notify for cpwatch", out.contains("notify[1]") && out.contains("arg[cpwatch]\narg[1]\n"));
        write(pl, "com.eqengine.app 10077 0 /data/data/com.eqengine.app default 3003\n");
        out = serve(core, 10045, act + " on");
        ok("the app reinstalled with a new uid: the old one is refused", out.contains("refused"));
        out = serve(core, 10077, act + " on");
        ok("... and the new one is answered", out.contains("arg[on]"));
        new File(pl.getPath()).delete();
        out = serve(core, 10077, act + " on");
        ok("the app uninstalled: refused", out.contains("refused: the EQ Engine app is not installed"));

        System.out.println("channel: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    static String serve(ChannelCore core, int uid, String cmd) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ActCommand c = ActCommand.parse(cmd);
        core.serve(uid, new ByteArrayInputStream(c.encode()), o);
        return o.toString("UTF-8");
    }

    static void write(File f, String s) throws Exception {
        FileWriter w = new FileWriter(f);
        w.write(s);
        w.close();
    }
}
