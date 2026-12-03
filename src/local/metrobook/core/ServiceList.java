package local.metrobook.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Edits Android's list of enabled accessibility services, a text such as
 * "pkg.one/pkg.one.Service:pkg.two/.Service". Entries of other apps are never changed.
 */
public final class ServiceList {
    private ServiceList() {
    }

    /** The list with the component added once, at the end. */
    public static String with(String list, String component) {
        String others = without(list, component);
        return others.isEmpty() ? component : others + ":" + component;
    }

    /** The list with the component removed. */
    public static String without(String list, String component) {
        List<String> kept = new ArrayList<>();
        for (String entry : (list == null ? "" : list).split(":")) {
            if (!entry.isEmpty() && !full(entry).equalsIgnoreCase(full(component))) {
                kept.add(entry);
            }
        }
        return String.join(":", kept);
    }

    /** Expands the short form "package/.Class". */
    private static String full(String entry) {
        int slash = entry.indexOf('/');
        if (slash < 0 || !entry.startsWith(".", slash + 1)) {
            return entry;
        }
        return entry.substring(0, slash + 1) + entry.substring(0, slash)
                + entry.substring(slash + 1);
    }
}
