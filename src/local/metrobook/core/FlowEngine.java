package local.metrobook.core;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Looks at the screen that is showing and picks one action. It does not assume a fixed order of
 * screens, so a login pop-up or a Retry button can appear at any point.
 */
public final class FlowEngine {
    public static final String METRO = "org.cris.kmmts";

    static final long ACTION_GAP = 900;
    static final long REPEAT_GAP = 4_000;
    /** Choosing stations changes nothing that matters, so it can move quickly. */
    static final long QUICK_GAP = 150;
    static final long QUICK_REPEAT_GAP = 1_500;
    static final long FIELD_SETTLE = 1_500;
    /**
     * A station box ignores touches for a moment after its screen appears, for a length of time
     * that varies. So it is touched again at short intervals until the list opens.
     */
    static final long BOX_REPEAT_GAP = 250;
    private static final int BOX_REPEATS = 18;
    /** Time for the list to close after a recent-station button, before trying the row. */
    static final long CHIP_WAIT = 700;
    /** How long the payment page's app row may show nothing new before moving on. */
    static final long UPI_SETTLE = 700;
    static final long STUCK = 30_000;
    static final long TOTAL = 150_000;
    static final long LOGIN_WAIT = 20_000;
    static final long PAY_WAIT = 20_000;
    static final long RETRY_SETTLE = 2_500;
    static final long HANDOVER_WAIT = 8_000;
    static final long TIMES_WAIT = 6_000;
    static final long MESSAGE_SETTLE = 2_000;
    static final long FARE_SETTLE = 1_500;
    public static final int MAX_PASSENGERS = 4;
    private static final int MAX_COUNT_TAPS = 12;
    static final long BALANCE_SETTLE = 4_000;
    static final long BALANCE_WAIT = 9_000;
    static final long DONE_SETTLE = 3_000;
    static final long UPI_WAIT = 6_000;
    static final long CHOOSER_WAIT = 8_000;
    /** Android's own "Open with" list. Other phone makers' lists are left to the user. */
    private static final List<String> CHOOSERS =
            Arrays.asList("android", "com.android.intentresolver");
    private static final int MAX_UPI_SCROLLS = 8;
    static final long CARDS_WAIT = 2_000;
    private static final int MAX_CARD_SCROLLS = 10;
    public static final List<Integer> TOP_UP_AMOUNTS =
            Collections.unmodifiableList(Arrays.asList(100, 200, 300, 500, 1000));
    private static final int MAX_RETRIES = 2;
    private static final int MAX_PAY_TAPS = 3;

    private static final Pattern SIGN_IN =
            Pattern.compile("(?i)\\s*(sign\\s?in|log\\s?in)(\\s+(now|again))?\\s*");
    private static final Pattern NUMBER = Pattern.compile("\\d+(\\.\\d+)?");

    private enum Mode { BOOK, TRAIN_TIMES, COLLECT, TOP_UP, BALANCE }

    private final Mode mode;
    private final String phone;
    private final String source;
    private final String destination;
    private final long started;

    private long lastAction = -ACTION_GAP;
    private long lastProgress;
    private String lastKey = "";
    private int repeats;
    private boolean finished;

    private boolean passwordFilled;
    private long loginAt = -1;
    private long retrySeenAt = -1;
    private int retries;
    private Boolean pickingSource;
    private int payTaps;
    private boolean awaitingPayment;
    private long payAt;
    private BigDecimal fare;
    private UpiApp upiApp = UpiApp.GOOGLE_PAY;
    private long upiTappedAt = -1;
    private final Set<String> upiTilesSeen = new HashSet<>();
    private int upiScrolls;
    private long upiMissingSince = -1;
    private long stationChosenAt = -1;
    private boolean sourceChosen;
    private long chipTappedAt = -1;
    private Boolean chipTriedForSource;
    private long chooserAskedAt = -1;
    private boolean chooserRowTapped;
    private final Set<String> chooserNamesSeen = new HashSet<>();
    private long chooserNewAt = -1;

    private long routeShownAt = -1;
    private long noTrainAt = -1;
    private int passengers = 1;
    private int countTaps;
    private long countTappedAt = -1;
    private String card = "";
    private int topUpAmount;
    private boolean savedCardTried;
    private long cardsAwaitedSince = -1;
    private final Set<String> cardsSeen = new HashSet<>();
    private int cardScrolls;
    private long formChangedAt = -1;
    private long balanceAt = -1;
    private final Map<String, String> stations = new LinkedHashMap<>();
    private int staleScrolls;

    private FlowEngine(Mode mode, String phone, String source, String destination, long now) {
        this.mode = mode;
        this.phone = phone;
        this.source = normal(source);
        this.destination = normal(destination);
        this.started = now;
        this.lastProgress = now;
    }

    public static FlowEngine booking(String phone, String source, String destination, long now) {
        return new FlowEngine(Mode.BOOK, phone, source, destination, now);
    }

    /** Books one ticket for the given number of passengers, from 1 to MAX_PASSENGERS. */
    public static FlowEngine booking(String phone, String source, String destination,
            int passengers, long now) {
        if (passengers < 1 || passengers > MAX_PASSENGERS) {
            throw new IllegalArgumentException("Passengers: " + passengers);
        }
        FlowEngine engine = booking(phone, source, destination, now);
        engine.passengers = passengers;
        return engine;
    }

    /** Whether the service should read this app's screen, because the UPI list is expected. */
    public boolean wantsScreenOf(String packageName) {
        return chooserAskedAt >= 0 && upiTappedAt < 0 && CHOOSERS.contains(packageName);
    }

    /** The UPI app to choose on the payment page. Google Pay unless this is called. */
    public FlowEngine payWith(UpiApp app) {
        upiApp = app;
        return this;
    }

    /**
     * Tops up a metro card. An empty card number means: use the number the metro app has already
     * filled in, or its only saved card.
     */
    public static FlowEngine topUp(String phone, String card, int amount, long now) {
        if (!TOP_UP_AMOUNTS.contains(amount)) {
            throw new IllegalArgumentException("Amount: " + amount);
        }
        if (!card.isEmpty() && Rules.cardProblem(card) != null) {
            throw new IllegalArgumentException(Rules.cardProblem(card));
        }
        FlowEngine engine = new FlowEngine(Mode.TOP_UP, phone, "", "", now);
        engine.card = card;
        engine.topUpAmount = amount;
        return engine;
    }

    /** Opens the metro app's balance check, enters the card number and taps Check balance. */
    public static FlowEngine balanceCheck(String phone, String card, long now) {
        if (Rules.cardProblem(card) != null) {
            throw new IllegalArgumentException(Rules.cardProblem(card));
        }
        FlowEngine engine = new FlowEngine(Mode.BALANCE, phone, "", "", now);
        engine.card = card;
        return engine;
    }

    /** Fills the route on the Train Time screen. It never books anything. */
    public static FlowEngine trainTimes(String phone, String source, String destination,
            long now) {
        return new FlowEngine(Mode.TRAIN_TIMES, phone, source, destination, now);
    }

    public static FlowEngine stationCollector(String phone, long now) {
        return new FlowEngine(Mode.COLLECT, phone, "", "", now);
    }

    public boolean isCollecting() {
        return mode == Mode.COLLECT;
    }

    public boolean isFinished() {
        return finished;
    }

    /** Stations seen so far by the collector, each as the metro app shows it. */
    public List<String> stations() {
        return new ArrayList<>(stations.values());
    }

    public Action next(String packageName, UiNode root, long now) {
        if (finished) {
            return waiting();
        }
        if (now - started > TOTAL) {
            return fail("This took too long.");
        }
        if (!METRO.equals(packageName)) {
            if (upiTappedAt >= 0 && !wantsToFinishChoosing(packageName)) {
                return done("Handed over. Check the amount in your UPI app, then pay.");
            }
            // The only thing ever tapped outside the metro app is the chosen app in the UPI
            // list that MetroBook itself opened.
            if (chooserAskedAt >= 0) {
                return chooser(packageName, root, now);
            }
            return stuck(now, "The metro app is not in front.");
        }
        if (root == null || now - lastAction < (quick(lastKey) ? QUICK_GAP : ACTION_GAP)) {
            return waiting();
        }

        Action action = paymentPage(root, now);
        if (action == null) action = login(root, now);
        if (action == null) action = sessionPrompt(root, now);
        if (action == null) action = retry(root, now);
        if (action == null && mode == Mode.BALANCE) action = balance(root, now);
        if (action == null && mode == Mode.TOP_UP) action = topUpForm(root, now);
        if (action == null && mode != Mode.TOP_UP && mode != Mode.BALANCE) {
            action = stationPicker(root, now);
            if (action == null) action = bookingScreen(root, now);
        }
        if (action == null) action = home(root, now);
        return action != null ? action : stuck(now, "Unrecognised screen.");
    }

    private Action paymentPage(UiNode root, long now) {
        List<UiNode> tiles = root.all(n -> n.clickable && n.desc.startsWith("pi_upi_"));
        if (tiles.isEmpty()
                && root.first(n -> n.desc.equals("scn_paymentpagescreen")) == null
                && root.first(n -> n.desc.equals("flb_pay_by_any_upi_app")) == null) {
            return null;
        }
        if (mode != Mode.BOOK && mode != Mode.TOP_UP || payTaps == 0) {
            return fail("A payment page was already open. Close it and press Start again.");
        }
        if (upiTappedAt >= 0) {
            if (now - upiTappedAt >= HANDOVER_WAIT) {
                return done(upiApp.label + " was tapped. If it did not open, tap it yourself.");
            }
            return waiting();
        }
        UiNode amount = root.first(n -> n.text.startsWith("Amount:"));
        if (amount != null) {
            BigDecimal shown = money(amount.text);
            if (shown != null && fare != null && shown.compareTo(fare) != 0) {
                return fail("The payment amount does not match the amount chosen.");
            }
        }
        if (chooserAskedAt >= 0) {
            if (now - chooserAskedAt > CHOOSER_WAIT) {
                return fail("The list of UPI apps did not open.");
            }
            return waiting();
        }
        if (tiles.isEmpty()) {
            if (root.first(n -> n.desc.equals("flb_pay_by_any_upi_app")) == null) {
                return stuck(now, "No UPI apps are listed on the payment page.");
            }
            if (upiMissingSince < 0) {
                upiMissingSince = now;
            }
            return now - upiMissingSince < UPI_WAIT ? waiting() : anyUpiApp(root, now);
        }
        for (UiNode tile : tiles) {
            UiNode name = tile.first(n -> !n.text.trim().isEmpty());
            if (upiApp.matches(name == null ? "" : name.text, tile.desc)) {
                Action tap = act("upi", new Action(Action.Type.TAP, tile, null), now);
                if (tap.type == Action.Type.TAP) {
                    tap.handover = true;
                    upiTappedAt = now;
                    awaitingPayment = false;
                }
                return tap;
            }
        }
        return searchUpiRow(root, tiles, now);
    }

    /** Scrolls the row of UPI apps sideways while new ones appear, then gives up. */
    private Action searchUpiRow(UiNode root, List<UiNode> tiles, long now) {
        UiNode section = root.first(n -> n.desc.equals("con_upiapps"));
        UiNode row = section == null ? null
                : section.first(n -> n.desc.equals("con_scroll_view"));
        boolean found = false;
        for (UiNode tile : tiles) {
            found |= upiTilesSeen.add(tile.desc);
        }
        if (found) {
            upiMissingSince = now;
            lastProgress = now;
            if (row != null && upiScrolls < MAX_UPI_SCROLLS) {
                upiScrolls++;
                lastKey = "upi-scroll";
                lastAction = now;
                return new Action(Action.Type.SCROLL, row, null);
            }
        }
        // Tiles can take a moment to load.
        if (now - upiMissingSince < UPI_SETTLE) {
            return waiting();
        }
        return anyUpiApp(root, now);
    }

    /** "Pay by Any UPI app", then "proceed to pay", which opens Android's list of UPI apps. */
    private Action anyUpiApp(UiNode root, long now) {
        UiNode section = root.first(n -> n.desc.equals("flb_pay_by_any_upi_app"));
        if (section == null) {
            return fail(upiApp.label + " is not listed on the payment page. Tap a UPI app "
                    + "yourself, or choose another one in MetroBook.");
        }
        UiNode proceed = section.first(n -> n.text.trim().equalsIgnoreCase("proceed to pay"));
        if (proceed != null) {
            Action tap = act("upi-proceed", new Action(Action.Type.TAP, proceed, null), now);
            if (tap.type == Action.Type.TAP) {
                chooserAskedAt = now;
                chooserNewAt = now;
                awaitingPayment = false;
            }
            return tap;
        }
        UiNode open = section.first(n -> n.desc.equals("clk_select"));
        return act("upi-any",
                new Action(Action.Type.TAP, open == null ? section : open, null), now);
    }

    /** A row tapped in a plain list still needs "Just once". */
    private boolean wantsToFinishChoosing(String packageName) {
        return chooserRowTapped && CHOOSERS.contains(packageName);
    }

    /** Picks the chosen app in Android's list. "Always" is never touched. */
    private Action chooser(String packageName, UiNode root, long now) {
        if (!CHOOSERS.contains(packageName)) {
            if (packageName.equals(upiApp.packageName)) {
                return done("Handed over. Check the amount in your UPI app, then pay.");
            }
            return now - chooserAskedAt < CHOOSER_WAIT ? waiting()
                    : done("Choose " + upiApp.label + " yourself, then check the amount.");
        }
        if (root == null || now - lastAction < QUICK_GAP) {
            return waiting();
        }
        UiNode title = root.first(n -> n.id.equals("title") && n.text.startsWith("Open with "));
        String suggested = title == null ? null : title.text.substring("Open with ".length());
        UiNode once = root.byId("button_once");
        boolean onceReady = once != null && once.enabled;
        if (onceReady && suggested != null && upiApp.matches(suggested, "")) {
            return handOver("chooser-once", once, now);
        }
        // A plain list: the row has been selected, and "Just once" confirms it.
        if (onceReady && suggested == null && chooserRowTapped) {
            return handOver("chooser-once", once, now);
        }
        UiNode row = root.first(n -> n.id.equals("text1") && upiApp.matches(n.text, ""));
        if (row != null) {
            if (suggested != null) {
                // Below a suggested app, tapping another row opens it straight away.
                return handOver("chooser-row", row, now);
            }
            Action tap = act("chooser-row", new Action(Action.Type.TAP, row, null), now);
            if (tap.type == Action.Type.TAP) {
                chooserRowTapped = true;
            }
            return tap;
        }
        UiNode list = root.byId("resolver_list");
        boolean found = false;
        for (UiNode name : root.all(n -> n.id.equals("text1"))) {
            found |= chooserNamesSeen.add(name.text);
        }
        if (found) {
            chooserNewAt = now;
            lastProgress = now;
            if (list != null) {
                lastAction = now;
                return new Action(Action.Type.SCROLL, list, null);
            }
        }
        return now - chooserNewAt < UPI_WAIT ? waiting()
                : fail(upiApp.label + " is not in the list of UPI apps. Tap your app yourself.");
    }

    private Action handOver(String key, UiNode node, long now) {
        Action tap = act(key, new Action(Action.Type.TAP, node, null), now);
        if (tap.type == Action.Type.TAP) {
            tap.handover = true;
            chooserRowTapped = false;
            upiTappedAt = now;
        }
        return tap;
    }

    /**
     * Whether the screen, or a pop-up on it, is asking the user to sign in. Every feature checks
     * this before anything else it might do.
     */
    public static boolean asksForSignIn(UiNode root) {
        return passwordBox(root) != null || sessionNotice(root) != null;
    }

    /** The password box of a sign-in form. Forms with two, such as sign-up, are left alone. */
    private static UiNode passwordBox(UiNode root) {
        List<UiNode> boxes = root.all(n -> n.password && n.editable);
        return boxes.size() == 1 ? boxes.get(0) : null;
    }

    private static UiNode signInButton(UiNode root) {
        UiNode button = root.byId("btnLogin");
        if (button == null) {
            button = root.first(n -> SIGN_IN.matcher(n.text).matches() && isTappable(n));
        }
        if (button == null) {
            button = root.first(n -> {
                String id = n.id.toLowerCase(Locale.ROOT);
                return n.clickable && !n.editable
                        && (id.contains("login") || id.contains("signin"));
            });
        }
        return button;
    }

    private static UiNode sessionNotice(UiNode root) {
        return root.first(n -> {
            String t = n.text.toLowerCase(Locale.ROOT);
            boolean ended = t.contains("session") && (t.contains("expire")
                    || t.contains("timed out") || t.contains("timeout")
                    || t.contains("invalid"));
            return ended || t.contains("login again") || t.contains("log in again")
                    || t.contains("please login") || t.contains("please log in")
                    || t.contains("please sign in");
        });
    }

    private Action login(UiNode root, long now) {
        UiNode password = passwordBox(root);
        if (password == null) {
            return null;
        }
        UiNode button = signInButton(root);
        if (button == null) {
            return stuck(now, "A password box appeared without a Sign in button.");
        }
        if (phone.isEmpty()) {
            return fail("The metro app asked you to sign in. Add your account in MetroBook.");
        }
        if (loginAt >= 0) {
            if (now - loginAt > LOGIN_WAIT) {
                return fail("Sign in did not go through. Check your phone number and password. "
                        + "It was tried only once.");
            }
            return waiting();
        }
        UiNode user = root.byId("user_id");
        if (user != null && user.editable) {
            String digits = user.text.replaceAll("\\D", "");
            if (digits.isEmpty()) {
                return act("phone", new Action(Action.Type.SET_TEXT, user, phone), now);
            }
            if (digits.length() >= 10 && !digits.endsWith(phone)) {
                return fail("The metro app shows a different phone number.");
            }
        }
        if (!passwordFilled) {
            Action fill = act("password",
                    new Action(Action.Type.FILL_PASSWORD, password, null), now);
            passwordFilled = fill.type == Action.Type.FILL_PASSWORD;
            return fill;
        }
        Action tap = act("signin", new Action(Action.Type.TAP, button, null), now);
        if (tap.type == Action.Type.TAP) {
            tap.record = true;
            loginAt = now;
            startAgainAfterSignIn();
        }
        return tap;
    }

    /** The "session expired" pop-up, in case it only offers a button leading to the login form. */
    private Action sessionPrompt(UiNode root, long now) {
        if (sessionNotice(root) == null) {
            return null;
        }
        UiNode button = root.first(n -> (SIGN_IN.matcher(n.text).matches()
                || n.text.trim().equalsIgnoreCase("ok")) && isTappable(n));
        if (button == null) {
            return null;
        }
        Action tap = act("session", new Action(Action.Type.TAP, button, null), now);
        if (tap.type == Action.Type.TAP) {
            tap.record = true;
            startAgainAfterSignIn();
        }
        return tap;
    }

    /** Anything that was waiting for a result has to be asked for again. */
    private void startAgainAfterSignIn() {
        awaitingPayment = false;
        balanceAt = -1;
        routeShownAt = -1;
        noTrainAt = -1;
    }

    private Action retry(UiNode root, long now) {
        UiNode button = root.first(n -> n.text.trim().equalsIgnoreCase("retry")
                || n.desc.trim().equalsIgnoreCase("retry"));
        if (button == null) {
            retrySeenAt = -1;
            return null;
        }
        if (retrySeenAt < 0) {
            // Give the login pop-up time to appear before touching Retry.
            retrySeenAt = now;
            Action pause = waiting();
            pause.record = true;
            return pause;
        }
        if (now - retrySeenAt < RETRY_SETTLE) {
            return waiting();
        }
        if (retries >= MAX_RETRIES) {
            return fail("The metro app still shows an error after retrying.");
        }
        Action tap = act("retry", new Action(Action.Type.TAP, button, null), now);
        if (tap.type == Action.Type.TAP) {
            tap.record = true;
            retries++;
            retrySeenAt = -1;
            awaitingPayment = false;
        }
        return tap;
    }

    private Action stationPicker(UiNode root, long now) {
        UiNode search = root.byId("search_src_text");
        if (search == null) {
            return null;
        }
        UiNode list = root.byId("stationListView");
        if (list == null) {
            return stuck(now, "The station list did not load.");
        }
        if (mode == Mode.COLLECT) {
            return collect(list, now);
        }
        if (pickingSource == null) {
            pickingSource = !search.text.toLowerCase(Locale.ROOT).contains("destination");
        }
        String target = pickingSource ? source : destination;
        // A recent station has its own button above the list, which saves typing.
        UiNode recent = root.byId("chip_group_station");
        UiNode chip = recent == null ? null
                : recent.first(n -> n.clickable && stationName(n.text).equals(target));
        if (chip != null && !pickingSource.equals(chipTriedForSource)) {
            Action tap = act("chip:" + pickingSource,
                    new Action(Action.Type.TAP, chip, null), now);
            if (tap.type == Action.Type.TAP) {
                chipTriedForSource = pickingSource;
                chipTappedAt = now;
                stationChosenAt = now;
                sourceChosen = pickingSource;
            }
            return tap;
        }
        if (chipTappedAt >= 0 && now - chipTappedAt < CHIP_WAIT) {
            return waiting();
        }
        UiNode row = list.first(n -> n.id.equals("text") && stationName(n.text).equals(target));
        if (row != null) {
            Action tap =
                    act("station:" + pickingSource, new Action(Action.Type.TAP, row, null), now);
            if (tap.type == Action.Type.TAP) {
                stationChosenAt = now;
                sourceChosen = pickingSource;
            }
            return tap;
        }
        if (!normal(search.text).equals(target)) {
            return act("search:" + target,
                    new Action(Action.Type.SET_TEXT, search, target), now);
        }
        return stuck(now, "Station not found: " + target);
    }

    private Action collect(UiNode list, long now) {
        int before = stations.size();
        for (UiNode row : list.all(n -> n.id.equals("text") && !n.text.trim().isEmpty())) {
            stations.put(stationName(row.text), row.text.trim());
        }
        if (stations.isEmpty()) {
            return stuck(now, "No station names found.");
        }
        if (stations.size() > before) {
            staleScrolls = 0;
            lastProgress = now;
        } else if (++staleScrolls >= 3) {
            return done("Saved " + stations.size() + " stations. Return to MetroBook.");
        }
        lastAction = now;
        return new Action(Action.Type.SCROLL, list, null);
    }

    private Action bookingScreen(UiNode root, long now) {
        UiNode from = root.byId("sourceStationView");
        UiNode to = root.byId("destinationStationView");
        // The Train Time screen uses the same box names as the booking screen.
        boolean timeTable = root.byId("timetable_root_layout") != null;
        if (from == null || to == null || timeTable && mode != Mode.TRAIN_TIMES
                || !timeTable && mode == Mode.TRAIN_TIMES) {
            return null;
        }
        if (mode == Mode.COLLECT) {
            return act("open-source", new Action(Action.Type.TAP, from, null), now);
        }
        String shownFrom = stationName(from.text);
        String shownTo = stationName(to.text);
        boolean fromOk = shownFrom.equals(source);
        boolean toOk = shownTo.equals(destination);
        if (!fromOk || !toOk) {
            // The box just filled can take a moment to show its new name.
            if (stationChosenAt >= 0 && now - stationChosenAt < FIELD_SETTLE
                    && !(sourceChosen ? fromOk : toOk)) {
                return waiting();
            }
            UiNode swap = root.byId("change_direction");
            if (swap != null && shownFrom.equals(destination) && shownTo.equals(source)) {
                return act("swap", new Action(Action.Type.TAP, swap, null), now);
            }
            // If the wanted source is sitting in the destination box, change that box first.
            boolean pickSource = !fromOk && (toOk || !shownTo.equals(source));
            Action touch = new Action(Action.Type.TAP, pickSource ? from : to, null);
            touch.gesture = true;
            Action tap = act("open:" + pickSource, touch, now);
            if (tap.type == Action.Type.TAP) {
                pickingSource = pickSource;
            }
            return tap;
        }
        UiNode noTrain = root.first(n -> n.id.equals("user_message")
                && n.text.toLowerCase(Locale.ROOT).contains("no train"));
        if (noTrain != null) {
            // A message left over from the previous choice gets a moment to clear.
            if (noTrainAt < 0) {
                noTrainAt = now;
            }
            return now - noTrainAt < MESSAGE_SETTLE ? waiting() : fail(noTrain.text.trim()
                    + " (" + source + " to " + destination + ")");
        }
        noTrainAt = -1;
        return mode == Mode.BOOK ? pay(root, now) : showTimes(root, now);
    }

    private Action showTimes(UiNode root, long now) {
        if (routeShownAt < 0) {
            routeShownAt = now;
        }
        List<UiNode> header = root.all(n -> n.id.equals("stn_name"));
        boolean listed = header.size() >= 2
                && stationName(header.get(0).text).equals(source)
                && stationName(header.get(1).text).equals(destination)
                && root.byId("trnTimeRecyclerView") != null;
        // A short wait first, in case a sign-in pop-up is about to appear.
        if (listed && now - routeShownAt >= DONE_SETTLE) {
            return done("Train times: " + source + " to " + destination + ".");
        }
        // There may be no trains to list, for example late at night.
        if (now - routeShownAt > TIMES_WAIT) {
            return done("Route filled in. Check the Train Time screen.");
        }
        return waiting();
    }

    private Action pay(UiNode root, long now) {
        UiNode fromName = root.byId("srcStnName");
        UiNode toName = root.byId("destStnName");
        UiNode price = root.byId("fareCostText");
        UiNode button = root.byId("bottom_right_view");
        if (fromName == null || toName == null || price == null || button == null
                || !stationName(fromName.text).equals(source)
                || !stationName(toName.text).equals(destination)
                || !normal(button.text).equals("PAY TO BOOK")) {
            return stuck(now, "The fare for this route did not appear.");
        }
        UiNode quantity = root.byId("quantityView");
        UiNode count = quantity == null ? null
                : quantity.first(n -> n.text.trim().matches("\\d+"));
        if (count == null) {
            return stuck(now, "Could not read the ticket count.");
        }
        int shown = Integer.parseInt(count.text.trim());
        if (shown != passengers) {
            if (awaitingPayment) {
                return fail("The passenger count changed after Pay to Book.");
            }
            return changeCount(quantity, shown, now);
        }
        // The fare is updated shortly after the count.
        if (countTappedAt >= 0 && now - countTappedAt < FARE_SETTLE) {
            return waiting();
        }
        if (awaitingPayment) {
            if (now - payAt > PAY_WAIT) {
                return fail("Pay to Book did not open the payment page.");
            }
            return waiting();
        }
        if (payTaps >= MAX_PAY_TAPS) {
            return fail("Pay to Book was tried " + MAX_PAY_TAPS + " times.");
        }
        BigDecimal amount = money(price.text);
        if (amount == null) {
            return stuck(now, "Could not read the fare.");
        }
        UiNode toPay = root.byId("bottom_left_view");
        BigDecimal total = toPay == null ? null : money(toPay.text);
        if (total != null && total.compareTo(amount) != 0) {
            return stuck(now, "The fare and the amount to pay do not match.");
        }
        Action tap = act("pay", new Action(Action.Type.TAP, button, null), now);
        if (tap.type == Action.Type.TAP) {
            fare = amount;
            awaitingPayment = true;
            payAt = now;
            payTaps++;
        }
        return tap;
    }

    /** Presses + or - once; the count on screen is read again before the next press. */
    private Action changeCount(UiNode quantity, int shown, long now) {
        String sign = shown < passengers ? "+" : "-";
        UiNode button = quantity.first(n -> n.text.trim().equals(sign));
        if (button == null) {
            return stuck(now, "The " + sign + " button is missing.");
        }
        if (countTaps >= MAX_COUNT_TAPS) {
            return fail("Could not set " + passengers + " passengers.");
        }
        Action tap = act("count:" + shown, new Action(Action.Type.TAP, button, null), now);
        if (tap.type == Action.Type.TAP) {
            countTaps++;
            countTappedAt = now;
        }
        return tap;
    }

    private Action balance(UiNode root, long now) {
        // The home screen has an arrow with the same id, so the button's text is checked too.
        UiNode button = root.first(n -> n.id.equals("check_balance")
                && normal(n.text).equals("CHECK BALANCE"));
        UiNode number = root.first(n -> n.id.equals("card_number") && n.editable);
        if (balanceAt >= 0) {
            if (now - balanceAt < BALANCE_SETTLE) {
                return waiting();
            }
            UiNode label = root.byId("card_label");
            UiNode amount = root.byId("card_balance");
            if (label != null && amount != null && label.text.trim().equals(card)) {
                // Only the end of the card number is kept in the saved result.
                return done("Balance for card ending "
                        + card.substring(Math.max(0, card.length() - 4)) + ": "
                        + amount.text.trim());
            }
            return now - balanceAt < BALANCE_WAIT ? waiting()
                    : done("Check balance was tapped. Read the result in the metro app.");
        }
        if (button != null && number != null) {
            if (!number.text.replaceAll("\\D", "").equals(card)) {
                return changeForm("balance card", Action.Type.SET_TEXT, number, card, now);
            }
            if (formChangedAt >= 0 && now - formChangedAt < FARE_SETTLE) {
                return waiting();
            }
            Action tap = act("check balance", new Action(Action.Type.TAP, button, null), now);
            if (tap.type == Action.Type.TAP) {
                balanceAt = now;
            }
            return tap;
        }
        UiNode open = root.byId("cardBalanceCardView");
        return open == null ? null
                : act("balance", new Action(Action.Type.TAP, open, null), now);
    }

    private Action topUpForm(UiNode root, long now) {
        UiNode number = root.byId("cardno");
        UiNode confirm = root.byId("confcardno");
        if (number == null || confirm == null) {
            return null;
        }
        // An empty box shows its hint, which has no digits.
        String shown = number.text.replaceAll("\\D", "");
        String repeated = confirm.text.replaceAll("\\D", "");
        if (card.isEmpty()) {
            if (shown.isEmpty() && repeated.isEmpty()) {
                List<UiNode> saved = root.all(n -> n.id.equals("card_number"));
                if (saved.size() > 1) {
                    return fail("Several cards are saved. Enter the card number in MetroBook.");
                }
                if (saved.isEmpty()) {
                    return stuck(now, "No saved card. Enter the card number in MetroBook.");
                }
                return changeForm("saved", Action.Type.TAP, saved.get(0), null, now);
            }
            if (shown.isEmpty() || !shown.equals(repeated)) {
                return stuck(now, "The two card number boxes do not match.");
            }
        } else if (!shown.equals(card) || !repeated.equals(card)) {
            UiNode saved = root.first(n -> n.id.equals("card_number")
                    && n.text.trim().equals(card));
            if (saved != null && !savedCardTried) {
                Action tap = changeForm("saved", Action.Type.TAP, saved, null, now);
                savedCardTried = tap.type == Action.Type.TAP;
                return tap;
            }
            if (!savedCardTried) {
                Action search = findSavedCard(root, now);
                if (search != null) {
                    return search;
                }
            }
            return !shown.equals(card)
                    ? changeForm("card", Action.Type.SET_TEXT, number, card, now)
                    : changeForm("card again", Action.Type.SET_TEXT, confirm, card, now);
        }
        UiNode mobile = root.byId("mobileno");
        if (mobile != null && mobile.text.replaceAll("\\D", "").isEmpty()) {
            return changeForm("mobile", Action.Type.SET_TEXT, mobile, phone, now);
        }
        UiNode chip = root.byId("chip_" + topUpAmount);
        if (chip == null) {
            return stuck(now, "The amount button is missing.");
        }
        if (!chip.checked) {
            return changeForm("amount", Action.Type.TAP, chip, null, now);
        }
        // The amount to pay is updated shortly after a change.
        if (formChangedAt >= 0 && now - formChangedAt < FARE_SETTLE) {
            return waiting();
        }
        UiNode toPay = root.byId("bottom_left_view");
        UiNode proceed = root.byId("bottom_right_view");
        BigDecimal total = toPay == null ? null : money(toPay.text);
        if (proceed == null || !normal(proceed.text).equals("PROCEED") || total == null
                || total.compareTo(BigDecimal.valueOf(topUpAmount)) != 0) {
            return stuck(now, "The payment button for this amount did not appear.");
        }
        if (awaitingPayment) {
            if (now - payAt > PAY_WAIT) {
                return fail("Proceed did not open the payment page.");
            }
            return waiting();
        }
        if (payTaps >= MAX_PAY_TAPS) {
            return fail("Proceed was tried " + MAX_PAY_TAPS + " times.");
        }
        Action tap = act("proceed", new Action(Action.Type.TAP, proceed, null), now);
        if (tap.type == Action.Type.TAP) {
            fare = total;
            awaitingPayment = true;
            payAt = now;
            payTaps++;
        }
        return tap;
    }

    /**
     * Gives the saved cards time to load, then scrolls their row sideways while new ones appear.
     * Returns null once there is nowhere left to look.
     */
    private Action findSavedCard(UiNode root, long now) {
        if (cardsAwaitedSince < 0) {
            cardsAwaitedSince = now;
        }
        if (now - cardsAwaitedSince < CARDS_WAIT) {
            return waiting();
        }
        UiNode list = root.byId("cardRecyclerView");
        if (list == null || cardScrolls >= MAX_CARD_SCROLLS) {
            return null;
        }
        boolean found = false;
        for (UiNode number : list.all(n -> n.id.equals("card_number"))) {
            found |= cardsSeen.add(number.text.trim());
        }
        if (!found) {
            return null;
        }
        cardScrolls++;
        lastAction = now;
        lastProgress = now;
        return new Action(Action.Type.SCROLL, list, null);
    }

    private Action changeForm(String key, Action.Type type, UiNode node, String value, long now) {
        Action action = act(key, new Action(type, node, value), now);
        if (action.type == type) {
            formChangedAt = now;
        }
        return action;
    }

    private Action home(UiNode root, long now) {
        UiNode book = root.byId("book_ticket_card");
        if (book == null) {
            return null;
        }
        // The balance check can be off screen on the home page; the top-up page also has it.
        if (mode == Mode.TOP_UP || mode == Mode.BALANCE) {
            UiNode topUp = root.byId("topup_card_card");
            return topUp == null ? stuck(now, "Topup Card is not on the home screen.")
                    : act("topup", new Action(Action.Type.TAP, topUp, null), now);
        }
        if (mode != Mode.TRAIN_TIMES) {
            return act("book", new Action(Action.Type.TAP, book, null), now);
        }
        UiNode label = root.first(n -> n.id.equals("feature_label")
                && normal(n.text).equals("TRAIN TIME"));
        if (label == null) {
            return stuck(now, "Train Time is not on the home screen.");
        }
        // The label has no click action of its own, so it is touched on screen.
        Action touch = new Action(Action.Type.TAP, label, null);
        touch.gesture = true;
        return act("times", touch, now);
    }

    /** The steps from the home screen to a filled-in route. */
    private boolean quick(String key) {
        return mode != Mode.COLLECT && (key.equals("book") || key.equals("times")
                || key.equals("swap") || key.startsWith("open:")
                || key.startsWith("station:") || key.startsWith("search:")
                || key.startsWith("chip:") || key.startsWith("upi-"));
    }

    /** Spaces out repeats of the same action and gives up after a few. */
    private Action act(String key, Action action, long now) {
        if (key.equals(lastKey)) {
            boolean box = mode != Mode.COLLECT && key.startsWith("open:");
            long gap = box ? BOX_REPEAT_GAP : quick(key) ? QUICK_REPEAT_GAP : REPEAT_GAP;
            if (now - lastAction < gap) {
                return waiting();
            }
            if (++repeats >= (box ? BOX_REPEATS : 3)) {
                return fail("The screen did not respond (" + key + ").");
            }
            action.gesture = true;
        } else {
            repeats = 0;
        }
        lastKey = key;
        lastAction = now;
        lastProgress = now;
        return action;
    }

    private Action stuck(long now, String reason) {
        return now - lastProgress > STUCK ? fail(reason) : waiting();
    }

    private Action done(String message) {
        finished = true;
        return new Action(Action.Type.DONE, null, message);
    }

    private Action fail(String message) {
        finished = true;
        Action action = new Action(Action.Type.FAIL, null, message);
        action.record = true;
        return action;
    }

    private static Action waiting() {
        return new Action(Action.Type.WAIT, null, null);
    }

    private static boolean isTappable(UiNode node) {
        for (UiNode n = node; n != null; n = n.parent) {
            if (n.clickable) {
                return true;
            }
        }
        return false;
    }

    private static BigDecimal money(String text) {
        Matcher m = NUMBER.matcher(text.replace(",", ""));
        return m.find() ? new BigDecimal(m.group()) : null;
    }

    /**
     * The station list can show a second line under a name, such as "TOLLYGUNGE" under
     * "MAHANAYAK UTTAM KUMAR". Only the first line is the name used on the fare screen.
     */
    public static String stationName(String shown) {
        return normal(shown.trim().split("\n", 2)[0]);
    }

    public static String normal(String name) {
        return name.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }
}
