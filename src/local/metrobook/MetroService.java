package local.metrobook;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Button;
import android.widget.Toast;

import local.metrobook.core.Action;
import local.metrobook.core.FlowEngine;
import local.metrobook.core.UiNode;
import local.metrobook.core.UpiApp;

/** Reads the metro app's screen and carries out what FlowEngine decides. */
public class MetroService extends AccessibilityService {
    private static final String TAG = "MetroBook";
    private static final long TICK_MS = 120;

    static MetroService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final StringBuilder details = new StringBuilder();
    private final Runnable tick = this::tick;
    private FlowEngine engine;
    private Store store;
    private Button stopButton;

    @Override
    protected void onServiceConnected() {
        instance = this;
        store = new Store(this);
    }

    @Override
    public void onDestroy() {
        end();
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    void startBooking(String source, String destination, int passengers, UpiApp upi) {
        begin(FlowEngine.booking(store.phone(), source, destination, passengers,
                SystemClock.uptimeMillis()).payWith(upi));
    }

    void startTrainTimes(String source, String destination) {
        begin(FlowEngine.trainTimes(store.phone(), source, destination,
                SystemClock.uptimeMillis()));
    }

    void startTopUp(String card, int amount, UpiApp upi) {
        begin(FlowEngine.topUp(store.phone(), card, amount, SystemClock.uptimeMillis())
                .payWith(upi));
    }

    void startBalanceCheck(String card) {
        begin(FlowEngine.balanceCheck(store.phone(), card, SystemClock.uptimeMillis()));
    }

    void startStationUpdate() {
        begin(FlowEngine.stationCollector(store.phone(), SystemClock.uptimeMillis()));
    }

    boolean isRunning() {
        return engine != null;
    }

    private void begin(FlowEngine next) {
        end();
        engine = next;
        details.setLength(0);
        store.setDetails("");
        showStopButton();
        // A short pause lets the metro app come to the front.
        handler.postDelayed(tick, 1_000);
    }

    private void end() {
        handler.removeCallbacks(tick);
        engine = null;
        if (stopButton != null) {
            getSystemService(WindowManager.class).removeView(stopButton);
            stopButton = null;
        }
    }

    private void tick() {
        if (engine == null) {
            return;
        }
        try {
            AccessibilityNodeInfo window = getRootInActiveWindow();
            if (window != null) {
                String packageName = String.valueOf(window.getPackageName());
                UiNode root = null;
                if (FlowEngine.METRO.equals(packageName)) {
                    long readStarted = SystemClock.uptimeMillis();
                    root = withSignInFirst(copy(window, 0));
                    long readTook = SystemClock.uptimeMillis() - readStarted;
                    if (readTook > 300) {
                        Log.i(TAG, "slow screen read " + readTook + " ms");
                    }
                } else if (engine.wantsScreenOf(packageName)) {
                    root = copy(window, 0);
                }
                Action action = engine.next(packageName, root, SystemClock.uptimeMillis());
                if (action.record && root != null) {
                    record(action, root);
                }
                perform(action);
            } else {
                // Still lets the time limits apply while no window can be read.
                perform(engine.next(FlowEngine.METRO, null, SystemClock.uptimeMillis()));
            }
        } catch (Exception e) {
            Log.e(TAG, "Run failed", e);
            finish("Stopped because of an app error: " + e.getClass().getSimpleName());
        }
        if (engine != null) {
            handler.postDelayed(tick, TICK_MS);
        }
    }

    /**
     * A sign-in pop-up can be a window of its own that is not the active one. If any metro app
     * window asks for sign-in, that window is handled first.
     */
    private UiNode withSignInFirst(UiNode active) {
        if (FlowEngine.asksForSignIn(active)) {
            return active;
        }
        int activeId = ((AccessibilityNodeInfo) active.handle).getWindowId();
        for (AccessibilityWindowInfo window : getWindows()) {
            // The active window has just been checked; reading it again costs time.
            AccessibilityNodeInfo info = window.getId() == activeId ? null : window.getRoot();
            if (info != null && FlowEngine.METRO.contentEquals(
                    String.valueOf(info.getPackageName()))) {
                UiNode other = copy(info, 0);
                if (FlowEngine.asksForSignIn(other)) {
                    return other;
                }
            }
        }
        return active;
    }

    private void perform(Action action) {
        if (action.type != Action.Type.WAIT) {
            // Timing of each step, for finding delays. No screen text is logged.
            Log.i(TAG, "step " + action.type
                    + (action.node == null ? "" : " " + action.node.id));
        }
        switch (action.type) {
            case TAP:
                tap(action);
                break;
            case SET_TEXT:
                setText(action.node, action.value);
                break;
            case FILL_PASSWORD:
                setText(action.node, store.password());
                break;
            case SCROLL:
                if (!((AccessibilityNodeInfo) action.node.handle)
                        .performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                    swipeUp(action.node);
                }
                break;
            case DONE:
                if (engine.isCollecting()) {
                    store.setStations(engine.stations());
                }
                finish(action.value);
                break;
            case FAIL:
                finish("Stopped: " + action.value);
                break;
            default:
                break;
        }
    }

    private void tap(Action action) {
        UiNode target = action.node;
        while (target != null && !target.clickable) {
            target = target.parent;
        }
        if (target == null) {
            target = action.node;
        }
        // With automatic switching, the service goes off as soon as the UPI app is tapped.
        boolean switchOff = action.handover && AutoToggle.allowed(this);
        if (!action.gesture && ((AccessibilityNodeInfo) target.handle)
                .performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            if (switchOff) {
                handedOver();
            }
            return;
        }
        Path point = new Path();
        point.moveTo(action.node.centerX, action.node.centerY);
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(point, 0, 60))
                .build(), !switchOff ? null : new GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription gesture) {
                        handedOver();
                    }
                }, null);
    }

    private void handedOver() {
        finish("UPI app opened. Check the amount, then pay.");
    }

    /** Used where a list ignores the scroll request. */
    private void swipeUp(UiNode list) {
        Path path = new Path();
        path.moveTo(list.centerX, list.centerY);
        path.lineTo(list.centerX, Math.max(0, list.centerY - 500));
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 300))
                .build(), null, null);
    }

    private void setText(UiNode node, String value) {
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        if (!((AccessibilityNodeInfo) node.handle)
                .performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            finish("Stopped: a text box could not be filled.");
        }
    }

    private void finish(String message) {
        end();
        Alert.notifyDone(this);
        store.setLastResult(message);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        // Left on only while MetroBook itself is open.
        if (!MainActivity.visible && AutoToggle.allowed(this)) {
            disableSelf();
        }
    }

    /** Copies the visible part of the screen. Password text is never copied. */
    private UiNode copy(AccessibilityNodeInfo info, int depth) {
        UiNode node = new UiNode();
        String id = info.getViewIdResourceName();
        node.id = id == null ? "" : id.substring(id.indexOf('/') + 1);
        node.type = String.valueOf(info.getClassName());
        node.password = info.isPassword();
        node.text = node.password || info.getText() == null ? "" : info.getText().toString();
        node.desc = info.getContentDescription() == null
                ? "" : info.getContentDescription().toString();
        node.clickable = info.isClickable();
        node.checked = info.isChecked();
        node.enabled = info.isEnabled();
        node.editable = info.isEditable();
        node.handle = info;
        Rect bounds = new Rect();
        info.getBoundsInScreen(bounds);
        node.centerX = Math.max(0, bounds.centerX());
        node.centerY = Math.max(0, bounds.centerY());
        for (int i = 0; depth < 60 && i < info.getChildCount(); i++) {
            AccessibilityNodeInfo child = info.getChild(i);
            if (child != null && child.isVisibleToUser()) {
                node.add(copy(child, depth + 1));
            }
        }
        return node;
    }

    /** Keeps a text copy of notable screens, with names and long numbers masked. */
    private void record(Action action, UiNode root) {
        if (details.length() > 60_000) {
            return;
        }
        details.append("--- ").append(action.type)
                .append(action.value == null ? "" : ": " + action.value).append(" ---\n");
        for (UiNode n : root.all(n -> !n.id.isEmpty() || !n.text.isEmpty() || !n.desc.isEmpty())) {
            boolean personal = n.id.equals("user_id") || n.id.equals("user_name")
                    || n.id.equals("myLocation") || n.password;
            details.append(n.type.substring(n.type.lastIndexOf('.') + 1))
                    .append(" | ").append(n.id)
                    .append(" | ").append(personal ? "<hidden>" : mask(n.text))
                    .append(" | ").append(mask(n.desc))
                    .append(n.clickable ? " | clickable" : "")
                    .append('\n');
        }
        store.setDetails(details.toString());
    }

    private static String mask(String value) {
        return value.replaceAll("\\d{6,}", "<number>")
                .replaceAll("\\S+@\\S+", "<email>")
                .replace('\n', ' ');
    }

    private void showStopButton() {
        Button button = new Button(this);
        button.setText("Stop MetroBook");
        button.setOnClickListener(v -> finish("Stopped by you."));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = Math.round(40 * getResources().getDisplayMetrics().density);
        getSystemService(WindowManager.class).addView(button, params);
        stopButton = button;
    }
}
