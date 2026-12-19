package com.eqengine.app;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The texts people see, in their language (0.8.4). They are in app/res/values/ (English) and
 * values-ko, -fr, -es; a language is added with a folder of its own and a line in CODES and NAMES.
 * The head unit's language is used when EQ Engine has it, else the one chosen in EQ Engine.
 *
 * The log, the car report and everything written to files stay in English, so that logs can be read:
 * en() is for those. The scripts and the engine say things in English too, which their callers
 * compare and log; say() turns them into the shown language where they are shown (res/values/said.xml).
 */
final class L {
    static final String[] CODES = {"en", "ko", "fr", "es"};
    /** Each in its own language. */
    static final String[] NAMES = {"English", "한국어", "Français", "Español"};

    private static Resources shown, english;
    private static String code = "en";

    private L() {}

    /** chosen: one of CODES, or "" for the head unit's language. True when the shown language changed. */
    static synchronized boolean init(Context c, String chosen) {
        String k = known(chosen) ? chosen : system();
        if (k == null) k = CODES[0];
        boolean changed = shown != null && !k.equals(code);
        if (shown == null || changed) {
            Context app = c.getApplicationContext();
            if (english == null) english = in(app, "en");
            shown = k.equals("en") ? english : in(app, k);
            code = k;
            lately.clear();
        }
        return changed;
    }

    static boolean known(String k) {
        for (String x : CODES) if (x.equals(k)) return true;
        return false;
    }

    /** The head unit's language when EQ Engine has it, or null. */
    static String system() {
        Locale l = Locale.getDefault();
        String k = l == null ? "" : l.getLanguage();
        return known(k) ? k : null;
    }

    static String code() {
        return code;
    }

    /** The shown language is one the layouts were not made for: texts may have to get smaller. */
    static boolean longer() {
        return !code.equals("en");
    }

    static String name(String k) {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(k)) return NAMES[i];
        return k;
    }

    private static Resources in(Context app, String k) {
        try {
            Configuration conf = new Configuration(app.getResources().getConfiguration());
            conf.locale = new Locale(k);
            // (Android 4.2 on; the stubs this is compiled against are older)
            Context c = (Context) Context.class.getMethod("createConfigurationContext", Configuration.class).invoke(app, conf);
            return c.getResources();
        } catch (Throwable t) {
            EqLog.e("texts in \"" + k + "\" are not available", t);
            return app.getResources();
        }
    }

    /** The text in the shown language; args fill in %1$s, %2$s, ... (without args, % is just a %). A number given as an
     *  argument ("1.3", "+0.7 dB") is written as the shown language writes it (num). */
    static String s(int id, Object... args) {
        if (comma())
            for (int i = 0; i < args.length; i++)
                if (args[i] instanceof String && NUM.matcher((String) args[i]).matches()) args[i] = num((String) args[i]);
        return of(shown, id, args);
    }

    /** A number alone, maybe with its unit: "1.3", "-6.1", "+0.7 dB", "44.1 kHz", "1.9 %". */
    private static final Pattern NUM = Pattern.compile("[+\\-]?\\d+\\.\\d+(?: ?(?:dB|dBFS|ms|s|kHz|Hz|%|cm|us))?");
    /** The decimal point of one number (not of a version such as 0.8.4). */
    private static final Pattern DEC = Pattern.compile("(?<![\\d.])(\\d+)\\.(\\d+)(?![\\d.])");

    /** The shown language writes a decimal comma (French; 0.8.4). Korean and Spanish (the head unit's es_US) use the point. */
    static boolean comma() {
        return code.equals("fr");
    }

    /** A number made for the screen, with the shown language's decimal mark. The log and files keep the point. */
    static String num(String t) {
        return t == null || !comma() ? t : DEC.matcher(t).replaceAll("$1,$2");
    }

    /** The text in English, for the log and for files. */
    static String en(int id, Object... args) {
        return of(english, id, args);
    }

    private static String of(Resources r, int id, Object... args) {
        if (r == null) return "";
        try {
            String t = r.getString(id);
            return args.length == 0 ? t : String.format(Locale.US, t, args);
        } catch (RuntimeException e) {
            // a translation with a placeholder the English text has not: the English one
            return r != english ? of(english, id, args) : "";
        }
    }

    // ------------------------------------------------------------------ what the scripts and the engine say

    private static final class Said {
        Pattern p;
        int id, literal;
        /** group n holds %order[n]$s */
        int[] order;
    }

    private static List<Said> said;
    private static final Pattern ARG = Pattern.compile("%([1-9])\\$s");

    /** What say() found lately: the Status and Settings pages ask for the same texts every second. */
    private static final Map<String, String> lately = new LinkedHashMap<String, String>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > 80;
        }
    };

    /** An English text of the scripts or the engine, in the shown language (as it is when it is not known). */
    static synchronized String say(String text) {
        if (text == null || text.length() == 0 || code.equals("en") || english == null) return text;
        if (NUM.matcher(text).matches()) return num(text);
        String known = lately.get(text);
        if (known != null) return known;
        String t = find(text);
        lately.put(text, t);
        return t;
    }

    private static String find(String text) {
        if (said == null) said = table();
        for (Said q : said) {
            Matcher m = q.p.matcher(text);
            if (!m.matches()) continue;
            Object[] a = new Object[q.order.length];
            for (int i = 0; i < a.length; i++) a[q.order[i] - 1] = say(m.group(i + 1));
            return s(q.id, a);
        }
        return text;
    }

    /** One pattern for each text of said.xml (R.string.said_...), the ones with the most fixed text first. */
    private static List<Said> table() {
        List<Said> l = new ArrayList<Said>();
        for (Field f : R.string.class.getFields()) {
            // Root also returns English strings for the log. Translate those at display time.
            if (!f.getName().startsWith("said_") && !f.getName().startsWith("root_hmg_")) continue;
            try {
                Said q = new Said();
                q.id = f.getInt(null);
                String t = english.getString(q.id);
                StringBuilder re = new StringBuilder();
                List<Integer> order = new ArrayList<Integer>();
                Matcher m = ARG.matcher(t);
                int at = 0;
                while (m.find()) {
                    re.append(Pattern.quote(t.substring(at, m.start()).replace("%%", "%"))).append("(.+?)");
                    order.add(Integer.parseInt(m.group(1)));
                    at = m.end();
                }
                String rest = t.substring(at);
                re.append(Pattern.quote(order.isEmpty() ? rest : rest.replace("%%", "%")));
                q.p = Pattern.compile(re.toString(), Pattern.DOTALL);
                q.literal = t.length() - 5 * order.size();
                q.order = new int[order.size()];
                for (int i = 0; i < q.order.length; i++) q.order[i] = order.get(i);
                l.add(q);
            } catch (Throwable t) {
                EqLog.e("said text " + f.getName(), t);
            }
        }
        Collections.sort(l, new Comparator<Said>() {
            public int compare(Said a, Said b) {
                return b.literal - a.literal;
            }
        });
        return l;
    }
}
