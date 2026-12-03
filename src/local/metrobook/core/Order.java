package local.metrobook.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/**
 * The order of tags and of the items under each tag on the dashboard. Tags are compared without
 * regard to letter case.
 */
public final class Order {
    private Order() {
    }

    /**
     * The tags in use: those the user has arranged, in that order, then any others
     * alphabetically.
     */
    public static List<String> tags(List<String> inUse, List<String> arranged) {
        TreeSet<String> left = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        left.addAll(inUse);
        List<String> ordered = new ArrayList<>();
        for (String tag : arranged) {
            String match = left.ceiling(tag);
            if (match != null && match.equalsIgnoreCase(tag)) {
                ordered.add(match);
                left.remove(match);
            }
        }
        ordered.addAll(left);
        return ordered;
    }

    /** Swaps the entry with its neighbour. Step is -1 for up and 1 for down. */
    public static <T> boolean move(List<T> list, int index, int step) {
        int other = index + step;
        if (index < 0 || index >= list.size() || other < 0 || other >= list.size()) {
            return false;
        }
        Collections.swap(list, index, other);
        return true;
    }

    /**
     * Where the next item with the same tag is, looking up or down, or -1 if the item is already
     * first or last under its tag. Items are moved only within their own tag.
     *
     * @param tags the tag of each item, in saved order
     */
    public static int neighbour(List<String> tags, int index, int step) {
        for (int i = index + step; i >= 0 && i < tags.size(); i += step) {
            if (tags.get(i).equalsIgnoreCase(tags.get(index))) {
                return i;
            }
        }
        return -1;
    }
}
