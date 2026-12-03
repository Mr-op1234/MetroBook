package local.metrobook.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** A plain copy of one on-screen element, so the booking logic can be tested without a phone. */
public final class UiNode {
    public String id = "";
    public String type = "";
    public String text = "";
    public String desc = "";
    public boolean clickable;
    public boolean checked;
    public boolean enabled = true;
    public boolean password;
    public boolean editable;
    public UiNode parent;
    public final List<UiNode> children = new ArrayList<>();
    /** The Android node and its screen position; unused by the booking logic. */
    public Object handle;
    public int centerX;
    public int centerY;

    public UiNode add(UiNode child) {
        child.parent = this;
        children.add(child);
        return this;
    }

    public UiNode first(Predicate<UiNode> match) {
        if (match.test(this)) {
            return this;
        }
        for (UiNode child : children) {
            UiNode found = child.first(match);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    public UiNode byId(String wanted) {
        return first(n -> n.id.equals(wanted));
    }

    public List<UiNode> all(Predicate<UiNode> match) {
        List<UiNode> out = new ArrayList<>();
        collect(match, out);
        return out;
    }

    private void collect(Predicate<UiNode> match, List<UiNode> out) {
        if (match.test(this)) {
            out.add(this);
        }
        for (UiNode child : children) {
            child.collect(match, out);
        }
    }
}
