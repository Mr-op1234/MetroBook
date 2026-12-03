package local.metrobook.core;

/** The next thing the service should do. */
public final class Action {
    public enum Type { WAIT, TAP, SET_TEXT, FILL_PASSWORD, SCROLL, DONE, FAIL }

    public final Type type;
    public final UiNode node;
    public final String value;
    /** Tap by touching the screen, used when a normal click had no effect. */
    public boolean gesture;
    /** Save this screen to the run details. */
    public boolean record;
    /** This tap opens the UPI app, so nothing more needs to be done after it. */
    public boolean handover;

    Action(Type type, UiNode node, String value) {
        this.type = type;
        this.node = node;
        this.value = value;
    }
}
