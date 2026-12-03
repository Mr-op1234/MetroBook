package local.metrobook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import local.metrobook.core.FlowEngine;
import local.metrobook.core.Order;
import local.metrobook.core.Rules;
import local.metrobook.core.UpiApp;

import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * The dashboard shows the account, then drop-down lists of saved routes and metro cards. Other
 * features are in the side menu, and the + button adds a route or a card.
 */
public class MainActivity extends Activity {
    private static final int ACCENT = Color.rgb(11, 92, 173);
    private static final int BORDER = Color.rgb(218, 220, 224);
    /** Colour of secondary text: black, for readability. */
    private static final int MUTED = Color.BLACK;
    private static final String HIDDEN_PASSWORD = "••••••••";
    private static final int MENU_WIDTH_DP = 280;
    private static final String ROUTES = "routes";
    private static final String CARDS = "cards";
    private static final String ADD_UPI = "Add UPI option";
    private static final String CARD_HINT =
            "Metro card number (" + Rules.CARD_NUMBER_LENGTH + " digits)";

    /** Whether this screen is in view; the service stays on while it is. */
    static boolean visible;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Store store;
    private LinearLayout page;
    private View shade;
    private ScrollView menu;
    private boolean menuOpen;
    private boolean passwordShown;
    /** Tiles the user has opened, and the list being rearranged, if any. */
    private final Set<String> expanded = new HashSet<>();
    private String rearranging = "";
    private boolean sentToPlayStore;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new Store(this);
        sentToPlayStore = state != null && state.getBoolean("sentToPlayStore");

        LinearLayout screen = column();
        screen.addView(topBar(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));
        page = column();
        page.setPadding(dp(16), dp(4), dp(16), dp(24));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        screen.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        shade = new View(this);
        shade.setBackgroundColor(Color.argb(110, 0, 0, 0));
        shade.setContentDescription("Close menu");
        shade.setOnClickListener(v -> closeMenu());
        shade.setVisibility(View.GONE);
        menu = sideMenu();
        menu.setVisibility(View.GONE);

        FrameLayout root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        root.addView(screen);
        root.addView(shade);
        root.addView(menu, new FrameLayout.LayoutParams(
                dp(MENU_WIDTH_DP), FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("sentToPlayStore", sentToPlayStore);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (isChangingConfigurations()) {
            return;
        }
        visible = false;
        handler.removeCallbacksAndMessages(null);
        // A run carries on in the metro app and switches the service off when it ends.
        if (MetroService.instance == null || !MetroService.instance.isRunning()) {
            AutoToggle.off(this);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (AutoToggle.allowed(this)) {
            AutoToggle.on(this);
            // The service takes a moment to start.
            handler.postDelayed(this::render, 800);
            handler.postDelayed(this::render, 2_500);
        }
        render();
        if (metroIntent() == null && !sentToPlayStore) {
            sentToPlayStore = true;
            openPlayStore();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // The password is hidden again whenever the app is left.
        passwordShown = false;
        render();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // The service may connect just after this screen is shown.
        if (hasFocus) {
            render();
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (menuOpen) {
            closeMenu();
        } else {
            super.onBackPressed();
        }
    }

    // Top bar, side menu and the + pop-up

    private LinearLayout topBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), 0, dp(4), 0);
        bar.addView(icon(R.drawable.ic_menu, "Open menu", v -> openMenu()));
        TextView title = text("MetroBook", 22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(ACCENT);
        title.setPadding(dp(8), 0, 0, 0);
        bar.addView(title, weighted());
        bar.addView(icon(R.drawable.ic_add, "Add", this::showAddMenu));
        return bar;
    }

    private ScrollView sideMenu() {
        LinearLayout items = column();
        items.setPadding(0, dp(12), 0, dp(12));
        items.addView(menuHeading("Features"));
        items.addView(menuItem("Train Time", this::chooseTrainTimes));
        items.addView(menuHeading("More"));
        items.addView(menuItem("Account", this::editAccount));
        items.addView(menuItem("Update station list", this::updateStations));
        items.addView(menuItem("Last run details", this::showDetails));
        items.addView(menuItem("Accessibility settings", this::openAccessibilitySettings));

        ScrollView panel = new ScrollView(this);
        panel.setBackgroundColor(Color.WHITE);
        panel.setElevation(dp(16));
        // Keeps taps on the panel from reaching the dashboard behind it.
        panel.setClickable(true);
        panel.addView(items);
        return panel;
    }

    private TextView menuHeading(String label) {
        TextView view = heading(label, 14);
        view.setTextColor(MUTED);
        view.setPadding(dp(20), dp(16), dp(20), dp(4));
        return view;
    }

    private TextView menuItem(String label, Runnable action) {
        TextView item = text(label, 17);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setMinHeight(dp(52));
        item.setPadding(dp(20), 0, dp(20), 0);
        item.setBackgroundResource(themeResource(android.R.attr.selectableItemBackground));
        item.setOnClickListener(v -> {
            closeMenu();
            action.run();
        });
        return item;
    }

    private void openMenu() {
        menuOpen = true;
        shade.setVisibility(View.VISIBLE);
        menu.setVisibility(View.VISIBLE);
        menu.setTranslationX(-dp(MENU_WIDTH_DP));
        menu.animate().translationX(0).setDuration(200).withEndAction(null);
    }

    private void closeMenu() {
        menuOpen = false;
        shade.setVisibility(View.GONE);
        menu.animate().translationX(-dp(MENU_WIDTH_DP)).setDuration(200).withEndAction(() -> {
            if (!menuOpen) {
                menu.setVisibility(View.GONE);
            }
        });
    }

    private void showAddMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 1, 0, "Add route");
        popup.getMenu().add(0, 2, 1, "Add metro card");
        popup.getMenu().add(0, 3, 2, ADD_UPI);
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                editRoute(-1);
            } else if (item.getItemId() == 2) {
                addCard();
            } else {
                addUpiOption();
            }
            return true;
        });
        popup.show();
    }

    // Dashboard

    private void render() {
        page.removeAllViews();
        if (metroIntent() == null) {
            page.addView(text("Aamar Kolkata Metro is not installed.", 16));
            page.addView(button("Install from Play Store", v -> openPlayStore()));
        }
        if (AutoToggle.allowed(this)) {
            TextView automatic = text(MetroService.instance == null
                    ? "Switching accessibility on..."
                    : "Accessibility switches on and off automatically.", 13);
            automatic.setTextColor(MUTED);
            page.addView(automatic);
        } else if (MetroService.instance == null) {
            page.addView(text("Turn on MetroBook in Accessibility settings.", 16));
            page.addView(button("Open Accessibility settings",
                    v -> openAccessibilitySettings()));
        }
        if (!store.lastResult().isEmpty()) {
            TextView result = text("Last run: " + store.lastResult(), 14);
            result.setTextColor(MUTED);
            page.addView(result);
        }
        renderAccount();
        renderRoutes();
        renderCards();
    }

    private void renderRoutes() {
        List<Store.Route> routes = store.routes();
        if (!dropDown(ROUTES, "Saved routes", routes.size())) {
            return;
        }
        if (routes.isEmpty()) {
            page.addView(text("No saved routes. Tap + to add one.", 15));
            return;
        }
        List<String> tags = new ArrayList<>();
        for (Store.Route route : routes) {
            tags.add(route.tag);
        }
        renderGroups(ROUTES, tags, index -> routeTile(routes, index), (index, other) -> {
            Collections.swap(routes, index, other);
            store.setRoutes(routes);
        });
    }

    private void renderCards() {
        List<Store.Card> cards = store.cards();
        if (!dropDown(CARDS, "Saved metro cards", cards.size())) {
            return;
        }
        if (cards.isEmpty()) {
            page.addView(text("No saved cards. Tap + to add one.", 15));
            return;
        }
        List<String> tags = new ArrayList<>();
        for (Store.Card card : cards) {
            tags.add(card.tag);
        }
        renderGroups(CARDS, tags, index -> cardTile(cards, index), (index, other) -> {
            Collections.swap(cards, index, other);
            saveCards(cards);
        });
    }

    /**
     * Shows the items under their tags. While rearranging, each tag and item has arrows.
     *
     * @param itemTags the tag of each item, in saved order
     * @param tile     builds the block for the item at a position
     * @param swap     exchanges two items and saves them
     */
    private void renderGroups(String list, List<String> itemTags,
            IntFunction<LinearLayout> tile, BiConsumer<Integer, Integer> swap) {
        boolean arranging = list.equals(rearranging);
        Button toggle = small(arranging ? "Done" : "Rearrange", v -> {
            rearranging = arranging ? "" : list;
            render();
        });
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.END);
        bar.addView(toggle, wrap());
        page.addView(bar);

        List<String> tags = Order.tags(itemTags, store.tagOrder(list));
        for (int t = 0; t < tags.size(); t++) {
            String tag = tags.get(t);
            int position = t;
            LinearLayout header = new LinearLayout(this);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.addView(title(tag, 18), weighted());
            if (arranging) {
                header.addView(arrow(true, "Move tag " + tag + " up", t > 0,
                        () -> moveTag(list, tags, position, -1)));
                header.addView(arrow(false, "Move tag " + tag + " down", t < tags.size() - 1,
                        () -> moveTag(list, tags, position, 1)));
            }
            page.addView(header);
            for (int i = 0; i < itemTags.size(); i++) {
                if (!itemTags.get(i).equalsIgnoreCase(tag)) {
                    continue;
                }
                int index = i;
                LinearLayout box = tile.apply(index);
                if (arranging) {
                    int above = Order.neighbour(itemTags, index, -1);
                    int below = Order.neighbour(itemTags, index, 1);
                    LinearLayout arrows = new LinearLayout(this);
                    arrows.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
                    arrows.addView(label("Move"), wrap());
                    arrows.addView(arrow(true, "Move up", above >= 0, () -> {
                        swap.accept(index, above);
                        render();
                    }));
                    arrows.addView(arrow(false, "Move down", below >= 0, () -> {
                        swap.accept(index, below);
                        render();
                    }));
                    box.addView(arrows);
                }
                page.addView(box, boxLayout());
            }
        }
    }

    private void moveTag(String list, List<String> tags, int position, int step) {
        List<String> order = new ArrayList<>(tags);
        if (Order.move(order, position, step)) {
            store.setTagOrder(list, order);
            render();
        }
    }

    /** Closed, a route shows its stations, passengers, UPI app and the booking buttons. */
    private LinearLayout routeTile(List<Store.Route> routes, int index) {
        Store.Route route = routes.get(index);
        String key = "route:" + route.tag + "|" + route.source + "|" + route.destination;
        boolean open = expanded.contains(key);
        LinearLayout box = box();
        box.addView(tileHeader(route.source + "  →  " + route.destination, key, null));
        if (open) {
            box.addView(passengerRow(routes, route));
        } else {
            box.addView(text("Passengers: " + route.passengers, 14));
        }
        box.addView(upiRow(route.upi, app -> {
            route.upi = app;
            store.setRoutes(routes);
            render();
        }));
        LinearLayout row = new LinearLayout(this);
        row.addView(button("Start",
                v -> book(route.source, route.destination, route.passengers, route.upi)),
                weighted());
        row.addView(button("Return",
                v -> book(route.destination, route.source, route.passengers, route.upi)),
                weighted());
        box.addView(row);
        if (open) {
            LinearLayout more = new LinearLayout(this);
            more.addView(button("Train Time",
                    v -> trainTimes(route.source, route.destination)), weighted());
            more.addView(button("Edit", v -> editRoute(index)), weighted());
            box.addView(more);
        }
        return box;
    }

    /** Closed, a card shows its number, UPI app and the balance buttons. */
    private LinearLayout cardTile(List<Store.Card> cards, int index) {
        Store.Card card = cards.get(index);
        String key = "card:" + card.number;
        boolean open = expanded.contains(key);
        LinearLayout box = box();
        box.addView(tileHeader(card.number, key, () -> checkBalance(card.number)));
        box.addView(upiRow(card.upi, app -> {
            card.upi = app;
            saveCards(cards);
            render();
        }));
        LinearLayout row = new LinearLayout(this);
        row.addView(button("Add Balance", v -> addBalance(index)), weighted());
        row.addView(button("Check Balance", v -> checkBalance(card.number)), weighted());
        box.addView(row);
        if (open) {
            TextView hint = text("You can also tap the card number to check its balance.", 13);
            hint.setTextColor(MUTED);
            box.addView(hint);
            box.addView(button("Edit", v -> editCard(index)));
        }
        return box;
    }

    /**
     * A tile's bold title with the arrow that opens or closes it. Tapping the title does the same
     * unless it has an action of its own.
     */
    private LinearLayout tileHeader(String value, String key, Runnable onTitle) {
        boolean open = expanded.contains(key);
        Runnable toggle = () -> {
            if (!expanded.remove(key)) {
                expanded.add(key);
            }
            render();
        };
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = title(value, 17);
        name.setOnClickListener(v -> (onTitle == null ? toggle : onTitle).run());
        top.addView(name, weighted());
        top.addView(icon(open ? R.drawable.ic_collapse : R.drawable.ic_expand,
                (open ? "Show less for " : "Show more for ") + value, v -> toggle.run()));
        return top;
    }

    private TextView title(String value, int size) {
        TextView view = heading(value, size);
        view.setTextColor(Color.BLACK);
        return view;
    }

    private ImageButton arrow(boolean up, String description, boolean usable, Runnable action) {
        ImageButton button = icon(up ? R.drawable.ic_collapse : R.drawable.ic_expand,
                description, v -> action.run());
        button.setEnabled(usable);
        button.setAlpha(usable ? 1f : 0.25f);
        return button;
    }

    private void renderAccount() {
        page.addView(section("Account"));
        String phone = store.phone();
        String password = store.password();
        LinearLayout box = box();
        box.addView(label("Phone number"));
        box.addView(text(phone.isEmpty() ? "Not saved" : phone, 18));
        box.addView(label("Password"));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        String shown = password.isEmpty() ? "Not saved"
                : passwordShown ? password : HIDDEN_PASSWORD;
        row.addView(text(shown, 18), weighted());
        if (!password.isEmpty()) {
            row.addView(icon(passwordShown ? R.drawable.ic_eye_off : R.drawable.ic_eye,
                    passwordShown ? "Hide password" : "Show password", v -> {
                        passwordShown = !passwordShown;
                        render();
                    }));
        }
        box.addView(row);
        box.addView(button(store.hasAccount() ? "Edit account" : "Add account",
                v -> editAccount()));
        page.addView(box, boxLayout());
    }

    /**
     * A section heading that opens and closes its list when tapped. The choice is remembered.
     * Returns whether the list is open.
     */
    private boolean dropDown(String key, String title, int count) {
        boolean open = store.isOpen(key);
        TextView header = section(title + " (" + count + ")");
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinHeight(dp(56));
        header.setCompoundDrawablesRelativeWithIntrinsicBounds(
                0, 0, open ? R.drawable.ic_collapse : R.drawable.ic_expand, 0);
        header.setContentDescription(title + ", " + count
                + (open ? ", expanded. Tap to close" : ", collapsed. Tap to open"));
        header.setBackgroundResource(themeResource(android.R.attr.selectableItemBackground));
        header.setOnClickListener(v -> {
            store.setOpen(key, !open);
            render();
        });
        page.addView(header);
        return open;
    }

    /** "Passengers  -  N  +", saved with the route. */
    private LinearLayout passengerRow(List<Store.Route> routes, Store.Route route) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(text("Passengers", 14), weighted());
        Button less = button("−", v -> setPassengers(routes, route, route.passengers - 1));
        less.setEnabled(route.passengers > 1);
        less.setContentDescription("Fewer passengers");
        TextView count = text(String.valueOf(route.passengers), 18);
        count.setPadding(dp(16), 0, dp(16), 0);
        Button more = button("+", v -> setPassengers(routes, route, route.passengers + 1));
        more.setEnabled(route.passengers < FlowEngine.MAX_PASSENGERS);
        more.setContentDescription("More passengers");
        row.addView(less, new LinearLayout.LayoutParams(dp(64),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(count);
        row.addView(more, new LinearLayout.LayoutParams(dp(64),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void setPassengers(List<Store.Route> routes, Store.Route route, int passengers) {
        route.passengers = passengers;
        store.setRoutes(routes);
        render();
    }

    /** Suggested tags, followed by any already used for a route or a card. */
    private List<String> tagChoices() {
        Set<String> tags = new LinkedHashSet<>();
        tags.add("Favourite");
        tags.add("Home");
        tags.add("Office");
        for (Store.Route route : store.routes()) {
            tags.add(route.tag);
        }
        for (Store.Card card : store.cards()) {
            tags.add(card.tag);
        }
        return new ArrayList<>(tags);
    }

    // Runs in the metro app

    private Intent metroIntent() {
        return getPackageManager().getLaunchIntentForPackage(FlowEngine.METRO);
    }

    private void openPlayStore() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=" + FlowEngine.METRO))
                    .setPackage("com.android.vending"));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                        "https://play.google.com/store/apps/details?id=" + FlowEngine.METRO)));
            } catch (ActivityNotFoundException none) {
                toast("No app can open the Play Store link.");
            }
        }
    }

    private void openAccessibilitySettings() {
        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    /**
     * Opens the metro app from its first screen, if everything needed is ready. Every feature
     * needs the account, because the metro app can ask for sign-in at any point.
     */
    private void openMetro(Runnable run) {
        Intent metro = metroIntent();
        if (metro == null) {
            openPlayStore();
        } else if (MetroService.instance == null && !AutoToggle.allowed(this)) {
            toast("Turn on MetroBook in Accessibility settings first.");
        } else if (!store.hasAccount()) {
            toast("Add your account first, so MetroBook can sign in.");
            editAccount();
        } else if (Rules.passwordProblem(store.password()) != null) {
            showError(Rules.passwordProblem(store.password()) + ". Edit your account.",
                    "Edit account", this::editAccount);
        } else {
            AutoToggle.on(this);
            startWhenReady(metro, run, 20);
        }
    }

    /** Waits for a service that has just been switched on, then opens the metro app. */
    private void startWhenReady(Intent metro, Runnable run, int triesLeft) {
        if (MetroService.instance != null) {
            startActivity(metro.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            run.run();
        } else if (triesLeft > 0) {
            handler.postDelayed(() -> startWhenReady(metro, run, triesLeft - 1), 200);
        } else {
            showError("The accessibility service did not start. Turn it on by hand.",
                    "Open settings", this::openAccessibilitySettings);
        }
    }

    /** Shows why a saved route cannot be used, and returns false, if a station is unknown. */
    private boolean listedRoute(String source, String destination) {
        for (String station : new String[] {source, destination}) {
            String problem = Rules.stationProblem(station, store.findStation(station));
            if (problem != null) {
                showError(problem + ". Edit this route.", null, null);
                return false;
            }
        }
        return true;
    }

    private boolean validCard(String number) {
        String problem = Rules.cardProblem(number);
        if (problem != null) {
            showError(problem + ". Edit this card.", null, null);
        }
        return problem == null;
    }

    private void book(String source, String destination, int passengers, UpiApp chosen) {
        UpiApp upi = effective(chosen);
        if (listedRoute(source, destination) && upiInstalled(upi)) {
            openMetro(() -> MetroService.instance.startBooking(
                    source, destination, passengers, upi));
        }
    }

    private void trainTimes(String source, String destination) {
        if (listedRoute(source, destination)) {
            openMetro(() -> MetroService.instance.startTrainTimes(source, destination));
        }
    }

    private void checkBalance(String card) {
        if (validCard(card)) {
            openMetro(() -> MetroService.instance.startBalanceCheck(card));
        }
    }

    /** An empty card number means the card already saved in the metro app. */
    private void topUp(String card, int amount, UpiApp chosen) {
        UpiApp upi = effective(chosen);
        if ((card.isEmpty() || validCard(card)) && upiInstalled(upi)) {
            openMetro(() -> MetroService.instance.startTopUp(card, amount, upi));
        }
    }

    private void updateStations() {
        openMetro(() -> MetroService.instance.startStationUpdate());
    }

    // Dialogs

    /** Train times for any route, without saving it. */
    private void chooseTrainTimes() {
        LinearLayout form = form();
        AutoCompleteTextView source = stationPicker(form, "Source station");
        AutoCompleteTextView destination = stationPicker(form, "Destination station");
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Train Time")
                .setView(form)
                .setPositiveButton("Show", null)
                .setNegativeButton("Cancel", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String from = store.findStation(source.getText().toString());
                    String to = store.findStation(destination.getText().toString());
                    if (validStations(source, from, destination, to)) {
                        dialog.dismiss();
                        trainTimes(from, to);
                    }
                }));
        dialog.show();
    }

    private boolean validStations(EditText source, String from, EditText destination, String to) {
        String sourceProblem = Rules.stationProblem(source.getText().toString(), from);
        String destinationProblem =
                Rules.stationProblem(destination.getText().toString(), to);
        if (sourceProblem != null) {
            showFieldError(source, sourceProblem);
        } else if (destinationProblem != null) {
            showFieldError(destination, destinationProblem);
        } else if (from.equals(to)) {
            showFieldError(destination, "Destination must differ from the source");
        } else {
            return true;
        }
        return false;
    }

    /** Saves a new card, tops it up, or both. */
    private void addCard() {
        List<Store.Card> cards = store.cards();
        LinearLayout form = form();
        AutoCompleteTextView tag = picker(form, "Tag", tagChoices());
        EditText number = field(form, CARD_HINT, InputType.TYPE_CLASS_NUMBER);
        TextView hint = text("To top up the card already in the metro app without saving one, "
                + "leave the number blank.", 12);
        hint.setTextColor(MUTED);
        form.addView(hint);
        form.addView(text("Amount to add now", 16));
        RadioGroup amounts = amountChoices(store.metroCardAmount());
        form.addView(amounts);
        // A new card starts with the default app, if one has been chosen.
        UpiApp[] upi = {store.chosenDefaultUpi()};
        addUpiChooser(form, upi);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Add metro card")
                .setView(scroll)
                .setPositiveButton("Add balance", null)
                .setNeutralButton("Save only", null)
                .setNegativeButton("Cancel", null)
                .create();
        // Set after showing, so that invalid input keeps the dialog open.
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                int amount = amounts.getCheckedRadioButtonId();
                String digits = number.getText().toString().trim();
                if (digits.isEmpty()) {
                    store.setMetroCardAmount(amount);
                    dialog.dismiss();
                    topUp("", amount, upi[0]);
                } else if (saveCard(cards, -1, tag, number, amount, upi[0])) {
                    dialog.dismiss();
                    render();
                    topUp(digits, amount, upi[0]);
                }
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                if (saveCard(cards, -1, tag, number, amounts.getCheckedRadioButtonId(),
                        upi[0])) {
                    dialog.dismiss();
                    render();
                }
            });
        });
        dialog.show();
    }

    private void addBalance(int index) {
        List<Store.Card> cards = store.cards();
        Store.Card card = cards.get(index);
        if (!validCard(card.number)) {
            return;
        }
        LinearLayout form = form();
        form.addView(text("Card " + card.number, 16));
        RadioGroup amounts = amountChoices(card.amount);
        form.addView(amounts);
        UpiApp[] upi = {card.upi};
        addUpiChooser(form, upi);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this)
                .setTitle("Add balance: " + card.tag)
                .setView(scroll)
                .setPositiveButton("Continue", (d, w) -> {
                    card.amount = amounts.getCheckedRadioButtonId();
                    card.upi = upi[0];
                    if (saveCards(cards)) {
                        render();
                        topUp(card.number, card.amount, card.upi);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void editCard(int index) {
        List<Store.Card> cards = store.cards();
        Store.Card old = cards.get(index);
        LinearLayout form = form();
        AutoCompleteTextView tag = picker(form, "Tag", tagChoices());
        EditText number = field(form, CARD_HINT, InputType.TYPE_CLASS_NUMBER);
        tag.setText(old.tag, false);
        number.setText(old.number);
        UpiApp[] upi = {old.upi};
        addUpiChooser(form, upi);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Edit metro card")
                .setView(form)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Delete", (d, w) -> {
                    cards.remove(index);
                    saveCards(cards);
                    render();
                })
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    if (saveCard(cards, index, tag, number, old.amount, upi[0])) {
                        dialog.dismiss();
                        render();
                    }
                }));
        dialog.show();
    }

    /** Checks the two boxes and saves the card at the position, or as a new one if it is -1. */
    private boolean saveCard(List<Store.Card> cards, int index, EditText tag, EditText number,
            int amount, UpiApp upi) {
        String name = tag.getText().toString().trim();
        String digits = number.getText().toString().trim();
        boolean duplicate = false;
        for (int i = 0; i < cards.size(); i++) {
            duplicate |= i != index && cards.get(i).number.equals(digits);
        }
        if (name.isEmpty()) {
            showFieldError(tag, "Enter a tag");
        } else if (Rules.cardProblem(digits) != null) {
            showFieldError(number, Rules.cardProblem(digits));
        } else if (duplicate) {
            showFieldError(number, "This card is already saved");
        } else {
            Store.Card card = new Store.Card(name, digits);
            card.amount = amount;
            card.upi = upi;
            if (index < 0) {
                cards.add(card);
            } else {
                cards.set(index, card);
            }
            store.setOpen(CARDS, true);
            return saveCards(cards);
        }
        return false;
    }

    private boolean saveCards(List<Store.Card> cards) {
        try {
            store.setCards(cards);
            return true;
        } catch (GeneralSecurityException e) {
            toast("Could not save securely on this phone.");
            return false;
        }
    }

    private void editAccount() {
        LinearLayout form = form();
        EditText phone = field(form, "10-digit phone number", InputType.TYPE_CLASS_PHONE);
        phone.setText(store.phone());
        boolean saved = !store.password().isEmpty();
        EditText password = field(form,
                saved ? "Password (leave blank to keep)"
                        : "Password (up to " + Rules.MAX_PASSWORD_LENGTH + " characters)",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSaveEnabled(false);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Metro account")
                .setView(form)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Forget", (d, w) -> {
                    store.forgetAccount();
                    passwordShown = false;
                    render();
                })
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String number = phone.getText().toString().trim();
                    String secret = password.getText().toString();
                    // A blank box keeps the saved password, which must still be acceptable.
                    String problem = Rules.passwordProblem(
                            secret.isEmpty() && saved ? store.password() : secret);
                    if (!number.matches("\\d{10}")) {
                        showFieldError(phone, "Phone number must be exactly 10 digits");
                    } else if (problem != null) {
                        showFieldError(password, problem);
                    } else {
                        try {
                            store.setPhone(number);
                            if (!secret.isEmpty()) {
                                store.setPassword(secret);
                            }
                            dialog.dismiss();
                            render();
                        } catch (GeneralSecurityException e) {
                            toast("Could not save securely on this phone.");
                        }
                    }
                }));
        dialog.show();
    }

    private void editRoute(int index) {
        List<Store.Route> routes = store.routes();
        Store.Route old = index < 0 ? null : routes.get(index);
        LinearLayout form = form();
        AutoCompleteTextView tag = picker(form, "Tag", tagChoices());
        AutoCompleteTextView source = stationPicker(form, "Source station");
        AutoCompleteTextView destination = stationPicker(form, "Destination station");
        if (old != null) {
            tag.setText(old.tag, false);
            source.setText(old.source, false);
            destination.setText(old.destination, false);
        }
        UpiApp[] upi = {old == null ? store.chosenDefaultUpi() : old.upi};
        addUpiChooser(form, upi);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(old == null ? "Add route" : "Edit route")
                .setView(scroll)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null);
        if (old != null) {
            builder.setNeutralButton("Delete", (d, w) -> {
                routes.remove(index);
                store.setRoutes(routes);
                render();
            });
        }
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = tag.getText().toString().trim();
                    String from = store.findStation(source.getText().toString());
                    String to = store.findStation(destination.getText().toString());
                    if (name.isEmpty()) {
                        tag.setError("Enter a tag");
                    } else if (validStations(source, from, destination, to)) {
                        Store.Route route = new Store.Route(name, from, to);
                        route.upi = upi[0];
                        if (old == null) {
                            routes.add(route);
                        } else {
                            route.passengers = old.passengers;
                            routes.set(index, route);
                        }
                        store.setRoutes(routes);
                        store.setOpen(ROUTES, true);
                        dialog.dismiss();
                        render();
                    }
                }));
        dialog.show();
    }

    private void showDetails() {
        String details = store.details().isEmpty()
                ? "Nothing recorded in the last run." : store.details();
        TextView view = text(details, 12);
        view.setPadding(dp(20), dp(8), dp(20), dp(8));
        view.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(view);
        new AlertDialog.Builder(this)
                .setTitle("Last run details")
                .setView(scroll)
                .setPositiveButton("Copy", (d, w) -> getSystemService(ClipboardManager.class)
                        .setPrimaryClip(ClipData.newPlainText("MetroBook", details)))
                .setNegativeButton("Close", null)
                .show();
    }

    // UPI apps

    /** The installed apps that can handle a UPI payment, by name. */
    private List<ResolveInfo> installedUpiApps() {
        PackageManager packages = getPackageManager();
        Intent payment = new Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay"));
        Map<String, ResolveInfo> found = new LinkedHashMap<>();
        for (ResolveInfo app : packages.queryIntentActivities(payment, 0)) {
            if (!app.activityInfo.packageName.equals(getPackageName())) {
                found.putIfAbsent(app.activityInfo.packageName, app);
            }
        }
        List<ResolveInfo> apps = new ArrayList<>(found.values());
        apps.sort((a, b) -> appName(a).compareToIgnoreCase(appName(b)));
        return apps;
    }

    private String appName(ResolveInfo app) {
        return app.activityInfo.applicationInfo.loadLabel(getPackageManager()).toString();
    }

    /** Shows the phone's UPI apps, with their icons, and passes on the one tapped. */
    private void chooseUpiApp(Consumer<UpiApp> chosen) {
        List<ResolveInfo> apps = installedUpiApps();
        if (apps.isEmpty()) {
            showError("No UPI app was found on this phone. Install one and set it up first.",
                    null, null);
            return;
        }
        ArrayAdapter<ResolveInfo> list = new ArrayAdapter<ResolveInfo>(this,
                android.R.layout.simple_list_item_1, apps) {
            @Override
            public View getView(int position, View reused, ViewGroup parent) {
                TextView row = (TextView) super.getView(position, reused, parent);
                ResolveInfo app = apps.get(position);
                Drawable icon =
                        app.activityInfo.applicationInfo.loadIcon(getPackageManager());
                icon.setBounds(0, 0, dp(40), dp(40));
                row.setText(appName(app));
                row.setCompoundDrawablesRelative(icon, null, null, null);
                row.setCompoundDrawablePadding(dp(16));
                return row;
            }
        };
        new AlertDialog.Builder(this)
                .setTitle("Choose your UPI app")
                .setAdapter(list, (d, position) -> {
                    ResolveInfo app = apps.get(position);
                    chosen.accept(new UpiApp(app.activityInfo.packageName, appName(app)));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Chooses the app that new routes and cards start with. */
    private void addUpiOption() {
        chooseUpiApp(app -> {
            store.setDefaultUpi(app);
            toast(app.label + " will be used for new routes and metro cards.");
            render();
        });
    }

    private UpiApp effective(UpiApp chosen) {
        return chosen == null ? store.defaultUpi() : chosen;
    }

    private boolean upiInstalled(UpiApp app) {
        for (ResolveInfo installed : installedUpiApps()) {
            if (installed.activityInfo.packageName.equals(app.packageName)) {
                return true;
            }
        }
        showError(app.label + " was not found on this phone. Use Change UPI on this route or "
                + "card, or " + ADD_UPI + " in the + menu.", ADD_UPI, this::addUpiOption);
        return false;
    }

    /** "Pay with ...  [Change UPI]" on a dashboard tile. */
    private LinearLayout upiRow(UpiApp chosen, Consumer<UpiApp> changed) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(text("Pay with " + effective(chosen).label, 14), weighted());
        row.addView(small("Change UPI", v -> chooseUpiApp(changed)), wrap());
        return row;
    }

    /** The UPI choice inside a dialog. The array holds the choice until the dialog saves it. */
    private void addUpiChooser(LinearLayout form, UpiApp[] choice) {
        TextView current = text("", 16);
        Runnable show = () -> current.setText("UPI app: " + effective(choice[0]).label
                + (choice[0] == null ? " (default)" : ""));
        show.run();
        form.addView(current);
        form.addView(button(ADD_UPI, v -> chooseUpiApp(app -> {
            choice[0] = app;
            show.run();
        })));
    }

    // Error messages

    /** Marks the box and also shows the message, which is easy to miss on the box alone. */
    private void showFieldError(EditText box, String message) {
        box.setError(message);
        box.requestFocus();
        toast(message);
    }

    /** An error pop-up, with an optional button that helps to fix it. */
    private void showError(String message, String fixLabel, Runnable fix) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle("Cannot start")
                .setMessage(message)
                .setNegativeButton("Close", null);
        if (fix != null) {
            builder.setPositiveButton(fixLabel, (d, w) -> fix.run());
        }
        builder.show();
    }

    // Building blocks

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout form() {
        LinearLayout layout = column();
        layout.setPadding(dp(20), dp(8), dp(20), 0);
        return layout;
    }

    /** A rounded, outlined block on the dashboard. */
    private LinearLayout box() {
        LinearLayout layout = column();
        layout.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable outline = new GradientDrawable();
        outline.setCornerRadius(dp(12));
        outline.setStroke(dp(1), BORDER);
        layout.setBackground(outline);
        return layout;
    }

    private LinearLayout.LayoutParams boxLayout() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(4), 0, dp(4));
        return params;
    }

    private EditText field(LinearLayout form, String hint, int inputType) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setInputType(inputType);
        form.addView(input);
        return input;
    }

    /** A text box that lists its choices when tapped and filters them while typing. */
    private AutoCompleteTextView picker(LinearLayout form, String hint, List<String> choices) {
        AutoCompleteTextView input = new AutoCompleteTextView(this);
        input.setHint(hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setThreshold(1);
        input.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, choices));
        input.setOnClickListener(v -> input.showDropDown());
        form.addView(input);
        return input;
    }

    private AutoCompleteTextView stationPicker(LinearLayout form, String hint) {
        List<String> choices = new ArrayList<>();
        for (String entry : store.stations()) {
            // The space lets typing the second line find the station too.
            choices.add(entry.replace("\n", "\n "));
        }
        AutoCompleteTextView input = picker(form, hint, choices);
        input.setOnItemClickListener((parent, view, position, id) -> input.setText(
                FlowEngine.stationName((String) parent.getItemAtPosition(position)), false));
        return input;
    }

    private RadioGroup amountChoices(int checked) {
        RadioGroup group = new RadioGroup(this);
        for (int amount : FlowEngine.TOP_UP_AMOUNTS) {
            RadioButton choice = new RadioButton(this);
            choice.setText("₹" + amount);
            // The amount doubles as the view id.
            choice.setId(amount);
            group.addView(choice);
        }
        group.check(checked);
        return group;
    }

    private TextView section(String value) {
        TextView view = heading(value, 20);
        view.setPadding(0, dp(18), 0, dp(4));
        return view;
    }

    private TextView heading(String value, int size) {
        TextView view = text(value, size);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    private TextView label(String value) {
        TextView view = text(value, 13);
        view.setTextColor(MUTED);
        view.setPadding(0, dp(6), 0, 0);
        return view;
    }

    private TextView text(String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(Color.BLACK);
        view.setPadding(0, dp(6), 0, dp(4));
        return view;
    }

    private Button button(String label, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(action);
        return button;
    }

    private Button small(String label, View.OnClickListener action) {
        Button button = button(label, action);
        button.setTextSize(12);
        return button;
    }

    private ImageButton icon(int drawable, String description, View.OnClickListener action) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(drawable);
        button.setContentDescription(description);
        button.setBackgroundResource(
                themeResource(android.R.attr.selectableItemBackgroundBorderless));
        button.setMinimumWidth(dp(48));
        button.setMinimumHeight(dp(48));
        button.setOnClickListener(action);
        return button;
    }

    private int themeResource(int attribute) {
        TypedValue value = new TypedValue();
        getTheme().resolveAttribute(attribute, value, true);
        return value.resourceId;
    }

    private static LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
