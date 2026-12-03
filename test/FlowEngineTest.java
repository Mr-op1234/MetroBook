import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import local.metrobook.core.Action;
import local.metrobook.core.FlowEngine;
import local.metrobook.core.Order;
import local.metrobook.core.Rules;
import local.metrobook.core.ServiceList;
import local.metrobook.core.Stations;
import local.metrobook.core.UiNode;
import local.metrobook.core.UpiApp;

/**
 * Runs the booking logic against simplified copies of the screens read from the phone.
 * The session-expiry screens are guesses, because they have not been read yet.
 */
public class FlowEngineTest {
    static final String METRO = FlowEngine.METRO;
    static final String GPAY = "com.google.android.apps.nbu.paisa.user";
    static final String A = "MAHANAYAK UTTAM KUMAR";
    static final String B = "RABINDRA SAROBAR";
    static final String PHONE = "9000000000";

    static int passed;
    static long now;
    static FlowEngine engine;

    static UiNode node(String id, String text, UiNode... children) {
        UiNode n = new UiNode();
        n.id = id;
        n.text = text;
        for (UiNode child : children) {
            n.add(child);
        }
        return n;
    }

    static UiNode tappable(String id, String text) {
        UiNode n = node(id, text);
        n.clickable = true;
        return n;
    }

    static UiNode described(String desc) {
        UiNode n = tappable("", "");
        n.desc = desc;
        return n;
    }

    static UiNode home() {
        return node("", "", tappable("book_ticket_card", ""));
    }

    static UiNode booking(String from, String to) {
        return node("", "", tappable("sourceStationView", from),
                tappable("destinationStationView", to), tappable("change_direction", ""));
    }

    static UiNode fare(String from, String to, String count) {
        return booking(from, to)
                .add(node("quantityView", "", tappable("", "-"), tappable("", count),
                        tappable("", "+")))
                .add(node("srcStnName", from))
                .add(node("destStnName", to))
                .add(node("fareCostText", "₹ 4.75/-"))
                .add(tappable("bottom_right_view", "Pay to Book"));
    }

    static UiNode payment(String amount) {
        return node("", "", described("scn_paymentpagescreen"), node("", "Amount: " + amount),
                described("pi_upi_gpay"), described("pi_upi_bhim_app"));
    }

    static UiNode login(String phone) {
        UiNode user = tappable("user_id", phone);
        user.editable = true;
        UiNode password = tappable("password", "");
        password.editable = true;
        password.password = true;
        return node("", "", user, password, tappable("btnLogin", "Sign in"));
    }

    static UiNode picker(String search, String... names) {
        UiNode list = node("stationListView", "");
        for (String name : names) {
            list.add(tappable("", "").add(node("text", name)));
        }
        return node("", "", node("search_src_text", search), list);
    }

    static void reset() {
        now = 0;
        engine = FlowEngine.booking(PHONE, A, B, 0);
    }

    static Action step(UiNode screen) {
        return step(METRO, screen, 1_000);
    }

    static Action step(String app, UiNode screen, long after) {
        now += after;
        return engine.next(app, screen, now);
    }

    static void check(boolean condition, String what) {
        if (!condition) {
            throw new AssertionError(what);
        }
        passed++;
    }

    static void expect(Action action, Action.Type type, String id, String what) {
        check(action.type == type
                        && (id == null || action.node != null && (action.node.id.equals(id)
                        || action.node.desc.equals(id) || action.node.text.equals(id))),
                what + " -> got " + action.type + " " + action.value);
    }

    public static void main(String[] args) {
        signedInBooking();
        loginFirst();
        sessionExpiry();
        safetyStops();
        stations();
        trainTimes();
        noTrain();
        passengers();
        topUp();
        balance();
        signInEverywhere();
        inputRules();
        upiApps();
        upiMissing();
        anyUpiApp();
        serviceList();
        quickStations();
        ordering();
        System.out.println("All " + passed + " checks passed.");
    }

    static void signedInBooking() {
        reset();
        expect(step(home()), Action.Type.TAP, "book_ticket_card", "opens booking");
        expect(step(booking("Source Station", "Destination Station")),
                Action.Type.TAP, "sourceStationView", "opens source list");
        Action search = step(picker("Source Station", "DUMDUM"));
        expect(search, Action.Type.SET_TEXT, "search_src_text", "searches source");
        check(search.value.equals(A), "searches for the source name");
        expect(step(picker(A, A)), Action.Type.TAP, A, "picks source");
        expect(step(booking(A, "Destination Station")),
                Action.Type.TAP, "destinationStationView", "opens destination list");
        expect(step(picker("Destination Station", B + " EXTRA", B)),
                Action.Type.TAP, B, "picks the exact destination");
        expect(step(fare(A, B, "1")), Action.Type.TAP, "bottom_right_view", "pays to book");
        expect(step(fare(A, B, "1")), Action.Type.WAIT, null, "does not tap pay twice");
        expect(step(payment("₹4.75")), Action.Type.TAP, "pi_upi_gpay", "taps GPay");
        expect(step(payment("₹4.75")), Action.Type.WAIT, null, "taps GPay only once");
        expect(step(GPAY, null, 1_000), Action.Type.DONE, null, "stops at GPay");
        expect(step(payment("₹4.75")), Action.Type.WAIT, null, "stays stopped");

        // As read from the phone: a second line sits under some names.
        reset();
        step(booking("Source Station", "Destination Station"));
        String twoLines = A + "\nTOLLYGUNGE";
        expect(step(picker(A, twoLines)), Action.Type.TAP, twoLines,
                "picks a station that shows a second line");

        reset();
        expect(step(booking(B, A)), Action.Type.TAP, "change_direction", "swaps a reversed route");
        reset();
        expect(step(booking("CENTRAL", A)), Action.Type.TAP, "destinationStationView",
                "moves the wanted source out of the destination box first");
    }

    static void loginFirst() {
        reset();
        expect(step(login(PHONE)), Action.Type.FILL_PASSWORD, "password", "fills password");
        expect(step(login(PHONE)), Action.Type.TAP, "btnLogin", "signs in");
        expect(step(login(PHONE)), Action.Type.WAIT, null, "waits for sign in");
        expect(step(home()), Action.Type.TAP, "book_ticket_card", "continues after login");
        expect(step(login(PHONE)), Action.Type.WAIT, null, "no second login attempt");
        expect(step(METRO, login(PHONE), 21_000), Action.Type.FAIL, null, "gives up on login");

        reset();
        Action phone = step(login("Mobile Number"));
        expect(phone, Action.Type.SET_TEXT, "user_id", "fills an empty phone box");
        check(phone.value.equals(PHONE), "uses the saved phone number");

        reset();
        expect(step(login("8111111111")), Action.Type.FAIL, null, "refuses another account");
    }

    static void sessionExpiry() {
        reset();
        expect(step(fare(A, B, "1")), Action.Type.TAP, "bottom_right_view", "first pay");
        UiNode popup = login(PHONE).add(node("", "Your session has expired. Please login."));
        expect(step(popup), Action.Type.FILL_PASSWORD, "password", "fills the pop-up");
        expect(step(popup), Action.Type.TAP, "btnLogin", "signs in from the pop-up");
        UiNode error = fare(A, B, "1").add(tappable("", "Retry"));
        expect(step(error), Action.Type.WAIT, null, "lets the screen settle");
        expect(step(METRO, error, 3_000), Action.Type.TAP, "Retry", "taps Retry");
        expect(step(fare(A, B, "1")), Action.Type.TAP, "bottom_right_view", "pays again");
        expect(step(payment("₹4.75")), Action.Type.TAP, "pi_upi_gpay", "reaches GPay");

        reset();
        UiNode prompt = node("", "", node("", "Session expired"), tappable("", "Login"));
        expect(step(prompt), Action.Type.TAP, "Login", "opens login from a prompt");
    }

    static void safetyStops() {
        reset();
        expect(step(payment("₹4.75")), Action.Type.FAIL, null, "ignores an old payment page");
        reset();
        step(fare(A, B, "1"));
        expect(step(payment("₹47.50")), Action.Type.FAIL, null, "rejects a wrong amount");
        reset();
        expect(step(fare(A, B, "2")), Action.Type.TAP, "-", "lowers an extra passenger");
        reset();
        expect(step(GPAY, null, 1_000), Action.Type.WAIT, null, "does nothing in other apps");
        expect(step(GPAY, null, 31_000), Action.Type.FAIL, null, "times out in other apps");
        reset();
        expect(step(METRO, node("", ""), 31_000), Action.Type.FAIL, null, "unknown screen");
        reset();
        expect(step(home()), Action.Type.TAP, "book_ticket_card", "first tap");
        Action again = step(METRO, home(), 5_000);
        check(again.type == Action.Type.TAP && again.gesture, "retries with a touch");
        step(METRO, home(), 5_000);
        expect(step(METRO, home(), 5_000), Action.Type.FAIL, null, "stops repeating");
    }

    static void stations() {
        now = 0;
        engine = FlowEngine.stationCollector(PHONE, 0);
        expect(step(home()), Action.Type.TAP, "book_ticket_card", "collector opens booking");
        expect(step(booking(A, B)), Action.Type.TAP, "sourceStationView", "collector opens list");
        expect(step(picker("Source Station", "A", "B")), Action.Type.SCROLL, null, "scrolls");
        expect(step(picker("Source Station", "B\nOLD NAME", "C")), Action.Type.SCROLL, null,
                "scrolls on");
        step(picker("Source Station", "C"));
        step(picker("Source Station", "C"));
        expect(step(picker("Source Station", "C")), Action.Type.DONE, null, "finishes at the end");
        check(engine.stations().size() == 3, "keeps each station once");
        check(engine.stations().get(1).equals("B\nOLD NAME"), "keeps the second line");
        check(Stations.BUILT_IN.length == 55, "has every station read from the phone");
    }

    static UiNode timeTable(String from, String to) {
        return booking(from, to).add(node("timetable_root_layout", ""));
    }

    static void trainTimes() {
        now = 0;
        engine = FlowEngine.trainTimes("", A, B, 0);
        UiNode label = node("feature_label", "Train \nTime");
        Action open = step(home().add(label));
        expect(open, Action.Type.TAP, "feature_label", "opens Train Time");
        check(open.gesture, "touches the Train Time label");
        expect(step(timeTable("Source Station", "Destination Station")),
                Action.Type.TAP, "sourceStationView", "opens the source list");
        expect(step(picker("Source Station", A + "\nTOLLYGUNGE")),
                Action.Type.TAP, null, "picks the source");
        expect(step(timeTable(A, "Destination Station")),
                Action.Type.TAP, "destinationStationView", "opens the destination list");
        expect(step(picker("Destination Station", B)), Action.Type.TAP, B, "picks it");
        expect(step(timeTable(A, B)), Action.Type.WAIT, null, "waits for the times");
        UiNode listed = timeTable(A, B).add(node("stn_name", A)).add(node("stn_name", B))
                .add(node("trnTimeRecyclerView", ""));
        expect(step(listed), Action.Type.WAIT, null, "watches for a sign-in pop-up");
        expect(step(METRO, listed, 2_000), Action.Type.DONE, null, "stops at the train times");

        now = 0;
        engine = FlowEngine.trainTimes("", A, B, 0);
        step(timeTable(A, B));
        expect(step(METRO, timeTable(A, B), 7_000), Action.Type.DONE, null, "no trains listed");

        now = 0;
        engine = FlowEngine.trainTimes("", A, B, 0);
        expect(step(login("")), Action.Type.FAIL, null, "needs an account to sign in");

        reset();
        expect(step(timeTable(A, B)), Action.Type.WAIT, null, "booking ignores Train Time");
    }

    /** The top-up screen as read from the phone, with a made-up card number. */
    static UiNode topUpScreen(String number, String repeated, int chosen, boolean saved) {
        UiNode screen = node("recharge_card_relative_layout", "",
                tappable("cardno", number.isEmpty() ? "Metro Card No" : number),
                tappable("confcardno",
                        repeated.isEmpty() ? "Confirm Metro Card No" : repeated),
                tappable("mobileno", PHONE),
                tappable("cardBalanceCardView", ""));
        for (int amount : new int[] {100, 200, 300, 500, 1000}) {
            UiNode chip = tappable("chip_" + amount, "₹" + amount);
            chip.checked = amount == chosen;
            screen.add(chip);
        }
        if (saved) {
            screen.add(tappable("save_card_view", "").add(node("card_number", CARD)));
        }
        if (!number.isEmpty() && number.equals(repeated)) {
            screen.add(node("bottom_left_view", "To Pay\n₹ " + chosen + ".00/-"))
                    .add(tappable("bottom_right_view", "Proceed"));
        }
        return screen;
    }

    static final String CARD = "000000001";

    static UiNode homeWithCards() {
        return home().add(tappable("topup_card_card", ""));
    }

    static void topUp() {
        now = 0;
        engine = FlowEngine.topUp(PHONE, CARD, 300, 0);
        expect(step(homeWithCards()), Action.Type.TAP, "topup_card_card", "opens Topup Card");
        expect(step(topUpScreen("", "", 100, false)), Action.Type.WAIT, null,
                "gives saved cards time to load");
        Action first = step(METRO, topUpScreen("", "", 100, false), 2_000);
        expect(first, Action.Type.SET_TEXT, "cardno", "types the card number");
        check(first.value.equals(CARD), "types the saved number");
        expect(step(topUpScreen(CARD, "", 100, false)),
                Action.Type.SET_TEXT, "confcardno", "confirms the number");
        expect(step(topUpScreen(CARD, CARD, 100, false)),
                Action.Type.TAP, "chip_300", "chooses the amount");
        expect(step(topUpScreen(CARD, CARD, 300, false)), Action.Type.WAIT, null, "settles");
        expect(step(topUpScreen(CARD, CARD, 300, false)),
                Action.Type.TAP, "bottom_right_view", "proceeds");
        expect(step(topUpScreen(CARD, CARD, 300, false)), Action.Type.WAIT, null, "once only");
        expect(step(payment("₹300.00")), Action.Type.TAP, "pi_upi_gpay", "reaches GPay");

        now = 0;
        engine = FlowEngine.topUp(PHONE, CARD, 100, 0);
        UiNode others = topUpScreen("", "", 100, false)
                .add(node("cardRecyclerView", "", node("card_number", "111111111")));
        step(others);
        expect(step(METRO, others, 2_000), Action.Type.SCROLL, null,
                "scrolls to look for the card");
        UiNode mine = topUpScreen("", "", 100, false).add(node("cardRecyclerView", "",
                tappable("save_card_view", "").add(node("card_number", CARD))));
        expect(step(mine), Action.Type.TAP, "card_number", "taps it once found");

        now = 0;
        engine = FlowEngine.topUp(PHONE, CARD, 100, 0);
        step(others);
        step(METRO, others, 2_000);
        expect(step(others), Action.Type.SET_TEXT, "cardno", "types it if it is not saved");

        now = 0;
        engine = FlowEngine.topUp(PHONE, "", 100, 0);
        expect(step(topUpScreen(CARD, CARD, 100, true)),
                Action.Type.TAP, "bottom_right_view", "uses a pre-filled card at once");

        now = 0;
        engine = FlowEngine.topUp(PHONE, "", 100, 0);
        expect(step(topUpScreen("", "", 100, true)),
                Action.Type.TAP, "card_number", "taps the only saved card");

        now = 0;
        engine = FlowEngine.topUp(PHONE, CARD, 100, 0);
        expect(step(topUpScreen("999999999", "999999999", 100, true)),
                Action.Type.TAP, "card_number", "replaces a different pre-filled card");
        expect(step(topUpScreen("999999999", "999999999", 100, true)),
                Action.Type.SET_TEXT, "cardno", "types it if tapping did not fill it");

        now = 0;
        engine = FlowEngine.topUp(PHONE, "", 100, 0);
        expect(step(METRO, topUpScreen("", "", 100, false), 31_000),
                Action.Type.FAIL, null, "stops with no card at all");

        now = 0;
        engine = FlowEngine.topUp(PHONE, CARD, 1000, 0);
        step(topUpScreen(CARD, CARD, 1000, false));
        expect(step(payment("₹100.00")), Action.Type.FAIL, null, "rejects a wrong top-up");
    }

    /** The balance pop-up as read from the phone, with a made-up card number. */
    static UiNode balanceSheet(String number, boolean result) {
        UiNode box = tappable("card_number", number);
        box.editable = true;
        UiNode sheet = node("design_bottom_sheet", "", box,
                tappable("check_balance", "Check balance"));
        if (result) {
            sheet.add(node("card_label", number)).add(node("card_balance", "₹ 22.00/-"));
        }
        return sheet;
    }

    static void balance() {
        now = 0;
        engine = FlowEngine.balanceCheck(PHONE, CARD, 0);
        // The home screen has an arrow that shares the button's id.
        UiNode home = homeWithCards().add(tappable("cardBalanceCardView", "")
                .add(node("check_balance", "")));
        expect(step(home), Action.Type.TAP, "cardBalanceCardView", "opens the balance check");
        Action type = step(balanceSheet("999999999", true));
        expect(type, Action.Type.SET_TEXT, "card_number", "enters the card number");
        check(type.value.equals(CARD), "enters the chosen card");
        expect(step(balanceSheet(CARD, false)), Action.Type.WAIT, null, "lets the box settle");
        expect(step(balanceSheet(CARD, false)),
                Action.Type.TAP, "check_balance", "taps Check balance");
        expect(step(balanceSheet(CARD, true)), Action.Type.WAIT, null, "waits for the result");
        Action result = step(METRO, balanceSheet(CARD, true), 4_000);
        expect(result, Action.Type.DONE, null, "stops with the result");
        check(result.value.equals("Balance for card ending 0001: ₹ 22.00/-"),
                "reports the balance without the full number");

        now = 0;
        engine = FlowEngine.balanceCheck(PHONE, CARD, 0);
        expect(step(homeWithCards()), Action.Type.TAP, "topup_card_card",
                "goes through Topup Card if the check is off screen");

        // A sign-in pop-up after Check balance is handled, then the check is repeated.
        now = 0;
        engine = FlowEngine.balanceCheck(PHONE, CARD, 0);
        step(balanceSheet(CARD, false));
        expect(step(login(PHONE)), Action.Type.FILL_PASSWORD, "password", "signs in mid-check");
        expect(step(login(PHONE)), Action.Type.TAP, "btnLogin", "submits");
        expect(step(balanceSheet(CARD, false)),
                Action.Type.TAP, "check_balance", "checks again after signing in");
    }

    static void signInEverywhere() {
        FlowEngine[] engines = {
            FlowEngine.booking(PHONE, A, B, 1, 0),
            FlowEngine.trainTimes(PHONE, A, B, 0),
            FlowEngine.topUp(PHONE, CARD, 100, 0),
            FlowEngine.balanceCheck(PHONE, CARD, 0),
            FlowEngine.stationCollector(PHONE, 0),
        };
        for (FlowEngine each : engines) {
            now = 0;
            engine = each;
            expect(step(login(PHONE)), Action.Type.FILL_PASSWORD, "password",
                    "every feature fills the password");
            expect(step(login(PHONE)), Action.Type.TAP, "btnLogin", "every feature signs in");
        }

        // A sign-in pop-up that arrives just as the train times appear.
        now = 0;
        engine = FlowEngine.trainTimes(PHONE, A, B, 0);
        UiNode listed = timeTable(A, B).add(node("stn_name", A)).add(node("stn_name", B))
                .add(node("trnTimeRecyclerView", ""));
        step(listed);
        expect(step(listed.add(login(PHONE))), Action.Type.FILL_PASSWORD, "password",
                "signs in before finishing Train Time");

        UiNode box = tappable("popupPassword", "");
        box.editable = true;
        box.password = true;
        UiNode popup = node("", "", box, tappable("", "Login Now"));
        check(FlowEngine.asksForSignIn(popup), "sees a pop-up with other names");
        UiNode named = node("", "", box(), tappable("popup_login_button", "Continue"));
        check(FlowEngine.asksForSignIn(named), "sees a pop-up with a named button");
        reset();
        step(named);
        expect(step(named), Action.Type.TAP, "popup_login_button", "taps that button");
        check(FlowEngine.asksForSignIn(node("", "", node("", "Please login again"))),
                "sees a plain notice");
        check(FlowEngine.asksForSignIn(node("", "", node("", "Your session has timed out"))),
                "sees a timeout notice");
        check(!FlowEngine.asksForSignIn(node("", "", box(), box())), "ignores a sign-up form");
        check(!FlowEngine.asksForSignIn(payment("₹4.75")
                .add(node("", "Remaining Time : 04:45"))), "ignores the payment timer");
        check(!FlowEngine.asksForSignIn(home()), "ignores the home screen");
    }

    static void inputRules() {
        check(Rules.passwordProblem("abcdefghij") == null, "allows ten characters");
        check(Rules.passwordProblem("abcdefghijk") != null, "rejects eleven characters");
        check(Rules.passwordProblem("") != null, "rejects an empty password");
        check(Rules.cardProblem(CARD) == null, "allows nine digits");
        check(Rules.cardProblem("00000001") != null, "rejects eight digits");
        check(Rules.cardProblem("0000000001") != null, "rejects ten digits");
        check(Rules.cardProblem("00000000a") != null, "rejects letters");
        check(Rules.cardProblem("") != null, "rejects an empty card number");
        check(Rules.stationProblem(A, A) == null, "allows a listed station");
        check(Rules.stationProblem("Nowhere", "").contains("Nowhere"),
                "names the unlisted station");
        check(Rules.stationProblem(" ", "") != null, "rejects an empty station");
        int refused = 0;
        try {
            FlowEngine.topUp(PHONE, "123456", 100, 0);
        } catch (IllegalArgumentException e) {
            refused++;
        }
        try {
            FlowEngine.balanceCheck(PHONE, "1234567890", 0);
        } catch (IllegalArgumentException e) {
            refused++;
        }
        check(refused == 2, "never starts a run with a wrong card length");
    }

    /** A UPI tile as read from the payment page. */
    static UiNode tile(String desc, String name) {
        return described(desc).add(node("", name));
    }

    static UiNode upiPage(UiNode... tiles) {
        UiNode row = node("", "");
        row.desc = "con_scroll_view";
        for (UiNode each : tiles) {
            row.add(each);
        }
        UiNode section = node("", "", row);
        section.desc = "con_upiapps";
        return node("", "", described("scn_paymentpagescreen"), node("", "Amount: ₹4.75"),
                section);
    }

    static void startPaying(UpiApp app) {
        now = 0;
        engine = FlowEngine.booking(PHONE, A, B, 1, 0).payWith(app);
        step(fare(A, B, "1"));
    }

    static void upiApps() {
        UiNode gpay = tile("pi_upi_gpay", "GPay");
        UiNode bhim = tile("pi_upi_bhim_app", "BHIM App");
        startPaying(new UpiApp("in.org.npci.upiapp", "BHIM"));
        expect(step(upiPage(gpay, bhim)), Action.Type.TAP, "pi_upi_bhim_app", "chooses BHIM");
        expect(step(GPAY, null, 1_000), Action.Type.DONE, null, "stops once BHIM opens");

        startPaying(UpiApp.GOOGLE_PAY);
        expect(step(upiPage(bhim, gpay)), Action.Type.TAP, "pi_upi_gpay", "chooses Google Pay");

        startPaying(new UpiApp("com.phonepe.app", "PhonePe"));
        expect(step(upiPage(gpay, tile("pi_upi_phonepe", "PhonePe"))),
                Action.Type.TAP, "pi_upi_phonepe", "chooses PhonePe");

        startPaying(new UpiApp("com.example.bank", "My Bank UPI"));
        expect(step(upiPage(gpay, tile("pi_upi_mybank", "My Bank"))),
                Action.Type.TAP, "pi_upi_mybank", "matches another app by its name");

        startPaying(new UpiApp("com.whatsapp", "WhatsApp"));
        expect(step(upiPage(gpay, tile("pi_upi_whatsapp", "WhatsApp"))),
                Action.Type.TAP, "pi_upi_whatsapp", "chooses WhatsApp");

        startPaying(new UpiApp("com.phonepe.app", "PhonePe"));
        expect(step(upiPage(gpay, bhim)), Action.Type.SCROLL, null, "scrolls to find it");
        expect(step(upiPage(tile("pi_upi_phonepe", "PhonePe"))), Action.Type.TAP,
                "pi_upi_phonepe", "taps it once found");
    }

    static void upiMissing() {
        UiNode gpay = tile("pi_upi_gpay", "GPay");
        startPaying(new UpiApp("net.one97.paytm", "Paytm"));
        step(upiPage(gpay));
        expect(step(METRO, upiPage(gpay), 500), Action.Type.WAIT, null,
                "waits for more tiles");
        Action stop = step(METRO, upiPage(gpay), 6_000);
        expect(stop, Action.Type.FAIL, null, "never picks a different app");
        check(stop.value.startsWith("Paytm is not listed"), "names the missing app");

        startPaying(new UpiApp("com.example.bank", "Bank"));
        step(upiPage(tile("pi_upi_other", "Bank of Somewhere")));
        expect(step(METRO, upiPage(tile("pi_upi_other", "Bank of Somewhere")), 7_000),
                Action.Type.FAIL, null, "ignores a similar name");
    }

    /** The payment page's "Any UPI app" block, before and after it is tapped. */
    static UiNode anyBlock(boolean expanded, UiNode... tiles) {
        UiNode block = node("", "", described("clk_select"));
        block.desc = "flb_pay_by_any_upi_app";
        if (expanded) {
            block.add(tappable("", "").add(node("", "proceed to pay")));
        }
        return upiPage(tiles).add(block);
    }

    /** Android's list as read from the phone. A null suggestion gives the plain list. */
    static UiNode chooserScreen(String suggested, boolean onceEnabled, String... apps) {
        UiNode once = tappable("button_once", "Just once");
        once.enabled = onceEnabled;
        UiNode screen = node("", "", once, tappable("button_always", "Always"));
        if (suggested != null) {
            screen.add(node("title", "Open with " + suggested));
        }
        UiNode list = node("resolver_list", "");
        for (String app : apps) {
            list.add(tappable("", "").add(node("text1", app)));
        }
        return screen.add(list);
    }

    static void openChooser(UpiApp app) {
        UiNode gpay = tile("pi_upi_gpay", "GPay");
        startPaying(app);
        step(anyBlock(false, gpay));
        step(METRO, anyBlock(false, gpay), 500);
        expect(step(METRO, anyBlock(false, gpay), 6_000),
                Action.Type.TAP, "clk_select", "opens Any UPI app");
        expect(step(anyBlock(true, gpay)), Action.Type.TAP, "proceed to pay", "proceeds");
        check(engine.wantsScreenOf("android"), "now reads the Android list");
        check(!engine.wantsScreenOf(GPAY), "never reads a payment app");
    }

    static void anyUpiApp() {
        UpiApp whatsApp = new UpiApp("com.whatsapp", "WhatsApp");
        openChooser(whatsApp);
        Action once = step("android",
                chooserScreen("WhatsApp", true, "PhonePe", "GPay"), 1_000);
        expect(once, Action.Type.TAP, "button_once", "taps Just once for the suggested app");
        check(once.handover, "Just once hands over");
        expect(step("com.whatsapp", null, 1_000), Action.Type.DONE, null, "then stops");

        openChooser(new UpiApp("com.phonepe.app", "PhonePe"));
        Action row = step("android",
                chooserScreen("WhatsApp", true, "PhonePe", "GPay"), 1_000);
        expect(row, Action.Type.TAP, "PhonePe", "taps another app, not the suggestion");
        check(row.handover, "that row opens the app");

        openChooser(whatsApp);
        Action select = step("android",
                chooserScreen(null, false, "PhonePe", "WhatsApp"), 1_000);
        expect(select, Action.Type.TAP, "WhatsApp", "selects it in a plain list");
        check(!select.handover, "selecting is not yet a handover");
        expect(step("android", chooserScreen(null, true, "PhonePe", "WhatsApp"), 1_000),
                Action.Type.TAP, "button_once", "confirms with Just once");

        openChooser(whatsApp);
        expect(step("android", chooserScreen("PhonePe", true, "GPay"), 1_000),
                Action.Type.SCROLL, null, "looks further down");
        Action missing = step("android", chooserScreen("PhonePe", true, "GPay"), 7_000);
        expect(missing, Action.Type.FAIL, null, "never confirms a different app");

        openChooser(whatsApp);
        expect(step("com.oem.chooser", null, 1_000), Action.Type.WAIT, null,
                "taps nothing in an unknown list");
        expect(step("com.oem.chooser", null, 9_000), Action.Type.DONE, null,
                "leaves it to the user");

        startPaying(whatsApp);
        expect(step("android", chooserScreen("WhatsApp", true), 1_000), Action.Type.WAIT,
                null, "ignores a list it did not open");

        reset();
        step(fare(A, B, "1"));
        check(step(payment("₹4.75")).handover, "a payment tile hands over");
    }

    static void serviceList() {
        String mine = "local.metrobook/local.metrobook.MetroService";
        String other = "com.other/com.other.Service";
        check(ServiceList.with(null, mine).equals(mine), "adds to an empty list");
        check(ServiceList.with(other, mine).equals(other + ":" + mine), "keeps other apps");
        check(ServiceList.with(mine + ":" + other, mine).equals(other + ":" + mine),
                "adds only once");
        check(ServiceList.without(other + ":" + mine, mine).equals(other), "removes only ours");
        check(ServiceList.without("local.metrobook/.MetroService", mine).isEmpty(),
                "recognises the short form");
        check(ServiceList.without("", mine).isEmpty(), "handles an empty list");
    }

    static void quickStations() {
        reset();
        expect(step(home()), Action.Type.TAP, "book_ticket_card", "opens booking");
        Action first = step(METRO, booking("Source Station", "Destination Station"), 350);
        expect(first, Action.Type.TAP, "sourceStationView", "opens the source list quickly");
        check(first.gesture, "touches the station box on the first try");
        expect(step(METRO, picker("Source Station", "DUMDUM"), 350),
                Action.Type.SET_TEXT, "search_src_text", "types quickly");
        expect(step(METRO, picker(A, A), 350), Action.Type.TAP, A, "picks quickly");
        expect(step(METRO, booking("Source Station", "Destination Station"), 400),
                Action.Type.WAIT, null, "does not reopen a box that is still updating");
        expect(step(METRO, booking(A, "Destination Station"), 400),
                Action.Type.TAP, "destinationStationView", "moves on once it shows");

        reset();
        step(booking("Source Station", "Destination Station"));
        Action again = step(METRO, booking("Source Station", "Destination Station"), 1_600);
        check(again.type == Action.Type.TAP && again.gesture,
                "retries an ignored tap after a short wait");

        // A box that is not ready yet is touched again at short intervals.
        reset();
        UiNode empty = booking("Source Station", "Destination Station");
        step(empty);
        expect(step(METRO, empty, 200), Action.Type.WAIT, null, "does not hammer the box");
        Action soon = step(METRO, empty, 100);
        check(soon.type == Action.Type.TAP && soon.gesture, "touches it again soon");
        for (int i = 0; i < 16; i++) {
            expect(step(METRO, empty, 500), Action.Type.TAP, "sourceStationView", "keeps trying");
        }
        expect(step(METRO, empty, 500), Action.Type.FAIL, null, "gives up in the end");

        // A recent-station button is tapped instead of typing.
        reset();
        step(booking("Source Station", "Destination Station"));
        UiNode recent = node("chip_group_station", "", tappable("", A));
        UiNode withChip = picker("Source Station", "DUMDUM").add(recent);
        expect(step(METRO, withChip, 200), Action.Type.TAP, A, "uses the recent button");
        expect(step(METRO, withChip, 200), Action.Type.WAIT, null, "lets the list close");
        expect(step(METRO, withChip, 700), Action.Type.SET_TEXT, "search_src_text",
                "types the name if the button did nothing");

        // The unlisted-app route, with the short waits.
        startPaying(new UpiApp("com.whatsapp", "WhatsApp"));
        UiNode gpay = tile("pi_upi_gpay", "GPay");
        step(anyBlock(false, gpay));
        expect(step(METRO, anyBlock(false, gpay), 1_300),
                Action.Type.TAP, "clk_select", "moves to Any UPI app soon");
        expect(step(METRO, anyBlock(true, gpay), 350),
                Action.Type.TAP, "proceed to pay", "proceeds quickly");
        expect(step("android", chooserScreen("WhatsApp", true), 350),
                Action.Type.TAP, "button_once", "confirms quickly");

        reset();
        step(fare(A, B, "1"));
        expect(step(METRO, payment("₹4.75"), 400), Action.Type.WAIT, null,
                "keeps the longer wait around payment");
    }

    static void ordering() {
        List<String> used = Arrays.asList("Office", "home", "College", "Office");
        check(Order.tags(used, new ArrayList<>()).equals(
                Arrays.asList("College", "home", "Office")), "alphabetical until arranged");
        check(Order.tags(used, Arrays.asList("office", "Gone", "College")).equals(
                Arrays.asList("Office", "College", "home")), "keeps the arranged order");
        List<String> list = new ArrayList<>(Arrays.asList("a", "b", "c"));
        check(Order.move(list, 2, -1) && list.equals(Arrays.asList("a", "c", "b")), "moves up");
        check(!Order.move(list, 0, -1) && !Order.move(list, 2, 1), "stops at the ends");
        check(Order.neighbour(used, 3, -1) == 0, "skips items under other tags");
        check(Order.neighbour(used, 0, 1) == 3, "finds the next under the tag");
        check(Order.neighbour(used, 0, -1) == -1, "first under its tag cannot go up");
    }

    static UiNode box() {
        UiNode box = tappable("", "");
        box.editable = true;
        box.password = true;
        return box;
    }

    /** The fare screen with a total, as read from the phone with four passengers. */
    static UiNode fare(int count, String total, String toPay) {
        UiNode screen = fare(A, B, String.valueOf(count));
        screen.byId("fareCostText").text = "₹ " + total + "/-";
        return screen.add(node("bottom_left_view", "To Pay\n₹ " + toPay + "/-"));
    }

    static void passengers() {
        now = 0;
        engine = FlowEngine.booking(PHONE, A, B, 4, 0);
        expect(step(fare(1, "4.75", "4.75")), Action.Type.TAP, "+", "adds the second");
        expect(step(fare(2, "9.50", "9.50")), Action.Type.TAP, "+", "adds the third");
        expect(step(fare(3, "14.25", "14.25")), Action.Type.TAP, "+", "adds the fourth");
        expect(step(fare(4, "19.00", "19.00")), Action.Type.WAIT, null, "lets the fare update");
        expect(step(fare(4, "19.00", "14.25")), Action.Type.WAIT, null, "totals must agree");
        expect(step(fare(4, "19.00", "19.00")), Action.Type.TAP, "bottom_right_view",
                "books four");
        expect(step(payment("₹19.00")), Action.Type.TAP, "pi_upi_gpay", "pays the total");

        now = 0;
        engine = FlowEngine.booking(PHONE, A, B, 2, 0);
        expect(step(fare(4, "19.00", "19.00")), Action.Type.TAP, "-", "lowers to three");
        expect(step(fare(3, "14.25", "14.25")), Action.Type.TAP, "-", "lowers to two");

        now = 0;
        engine = FlowEngine.booking(PHONE, A, B, 3, 0);
        step(fare(1, "4.75", "4.75"));
        step(METRO, fare(1, "4.75", "4.75"), 5_000);
        step(METRO, fare(1, "4.75", "4.75"), 5_000);
        expect(step(METRO, fare(1, "4.75", "4.75"), 5_000), Action.Type.FAIL, null,
                "stops if + does nothing");

        boolean rejected = false;
        try {
            FlowEngine.booking(PHONE, A, B, 5, 0);
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        check(rejected, "rejects five passengers");
    }

    /** As read from the phone: the message sits on the booking screen, over the home screen. */
    static void noTrain() {
        String message = "There is no train between the Source and destination";
        reset();
        UiNode error = booking(A, B).add(node("user_message", message)).add(home());
        expect(step(error), Action.Type.WAIT, null, "lets the message settle");
        Action stop = step(METRO, error, 2_500);
        expect(stop, Action.Type.FAIL, null, "stops when there is no train");
        check(stop.value.startsWith(message), "shows the metro app's message");
        expect(step(error), Action.Type.WAIT, null, "does nothing after stopping");

        reset();
        UiNode old = booking("CENTRAL", B).add(node("user_message", message));
        expect(step(old), Action.Type.TAP, "sourceStationView",
                "changes the route despite an old message");

        now = 0;
        engine = FlowEngine.trainTimes("", A, B, 0);
        UiNode times = timeTable(A, B).add(node("user_message", message));
        step(times);
        expect(step(METRO, times, 2_500), Action.Type.FAIL, null, "also stops Train Time");
    }
}
