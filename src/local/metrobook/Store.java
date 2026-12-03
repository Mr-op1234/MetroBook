package local.metrobook;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import local.metrobook.core.FlowEngine;
import local.metrobook.core.Stations;
import local.metrobook.core.UpiApp;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Everything MetroBook saves. The phone number, password and metro cards are encrypted. */
final class Store {
    private static final String KEY_ALIAS = "metrobook";
    private static final String CARDS = "cards";

    static final class Card {
        String tag;
        String number;
        /** The amount last chosen for this card. */
        int amount = FlowEngine.TOP_UP_AMOUNTS.get(0);
        /** Null to use the default UPI app. */
        UpiApp upi;

        Card(String tag, String number) {
            this.tag = tag;
            this.number = number;
        }
    }

    static final class Route {
        String tag;
        String source;
        String destination;
        int passengers = 1;
        /** Null to use the default UPI app. */
        UpiApp upi;

        Route(String tag, String source, String destination) {
            this.tag = tag;
            this.source = source;
            this.destination = destination;
        }
    }

    private final SharedPreferences prefs;

    Store(Context context) {
        prefs = context.getSharedPreferences("metrobook", Context.MODE_PRIVATE);
    }

    boolean hasAccount() {
        return !phone().isEmpty() && !password().isEmpty();
    }

    String phone() {
        return decrypt(prefs.getString("phone", ""));
    }

    String password() {
        return decrypt(prefs.getString("password", ""));
    }

    void setPhone(String phone) throws GeneralSecurityException {
        prefs.edit().putString("phone", encrypt(phone)).apply();
    }

    void setPassword(String password) throws GeneralSecurityException {
        prefs.edit().putString("password", encrypt(password)).apply();
    }

    List<Card> cards() {
        List<Card> cards = new ArrayList<>();
        if (!prefs.contains(CARDS)) {
            // Versions before 1.7 saved a single card without a tag.
            String old = decrypt(prefs.getString("card", ""));
            if (!old.isEmpty()) {
                Card card = new Card("Favourite", old);
                card.amount = metroCardAmount();
                cards.add(card);
            }
            return cards;
        }
        String saved = decrypt(prefs.getString(CARDS, ""));
        if (saved.isEmpty()) {
            return cards;
        }
        try {
            JSONArray array = new JSONArray(saved);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                Card card = new Card(o.getString("tag"), o.getString("number"));
                card.amount = validAmount(o.optInt("amount"));
                card.upi = readUpi(o);
                cards.add(card);
            }
        } catch (JSONException e) {
            throw new IllegalStateException("Saved cards are damaged", e);
        }
        return cards;
    }

    void setCards(List<Card> cards) throws GeneralSecurityException {
        JSONArray array = new JSONArray();
        try {
            for (Card card : cards) {
                array.put(writeUpi(new JSONObject().put("tag", card.tag)
                        .put("number", card.number).put("amount", card.amount), card.upi));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        prefs.edit().remove("card").putString(CARDS, encrypt(array.toString())).apply();
    }

    /** The amount last chosen for the card that is already in the metro app. */
    int metroCardAmount() {
        return validAmount(prefs.getInt("topUpAmount", 0));
    }

    void setMetroCardAmount(int amount) {
        prefs.edit().putInt("topUpAmount", amount).apply();
    }

    private static int validAmount(int amount) {
        return FlowEngine.TOP_UP_AMOUNTS.contains(amount)
                ? amount : FlowEngine.TOP_UP_AMOUNTS.get(0);
    }

    void forgetAccount() {
        prefs.edit().remove("phone").remove("password").apply();
    }

    List<Route> routes() {
        List<Route> routes = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString("routes", "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                Route route = new Route(o.getString("tag"), o.getString("source"),
                        o.getString("destination"));
                route.passengers = Math.max(1,
                        Math.min(FlowEngine.MAX_PASSENGERS, o.optInt("passengers", 1)));
                route.upi = readUpi(o);
                routes.add(route);
            }
        } catch (JSONException e) {
            throw new IllegalStateException("Saved routes are damaged", e);
        }
        return routes;
    }

    void setRoutes(List<Route> routes) {
        JSONArray array = new JSONArray();
        try {
            for (Route route : routes) {
                array.put(writeUpi(new JSONObject().put("tag", route.tag)
                        .put("source", route.source).put("destination", route.destination)
                        .put("passengers", route.passengers), route.upi));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        prefs.edit().putString("routes", array.toString()).apply();
    }

    /** The UPI app chosen with "Add UPI option", or null if none has been chosen. */
    UpiApp chosenDefaultUpi() {
        String packageName = prefs.getString("upiPackage", "");
        return packageName.isEmpty() ? null
                : new UpiApp(packageName, prefs.getString("upiLabel", packageName));
    }

    /** The app used where a route or card has none of its own. */
    UpiApp defaultUpi() {
        UpiApp chosen = chosenDefaultUpi();
        return chosen == null ? UpiApp.GOOGLE_PAY : chosen;
    }

    void setDefaultUpi(UpiApp app) {
        prefs.edit().putString("upiPackage", app.packageName)
                .putString("upiLabel", app.label).apply();
    }

    private static UpiApp readUpi(JSONObject o) {
        String packageName = o.optString("upiPackage");
        return packageName.isEmpty() ? null
                : new UpiApp(packageName, o.optString("upiLabel", packageName));
    }

    private static JSONObject writeUpi(JSONObject o, UpiApp app) throws JSONException {
        if (app != null) {
            o.put("upiPackage", app.packageName).put("upiLabel", app.label);
        }
        return o;
    }

    private static final String STATIONS = "stationList";

    /** Each station as the metro app shows it: the built-in list until it is updated. */
    List<String> stations() {
        String saved = prefs.getString(STATIONS, "");
        if (saved.isEmpty()) {
            return Arrays.asList(Stations.BUILT_IN);
        }
        List<String> entries = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(saved);
            for (int i = 0; i < array.length(); i++) {
                entries.add(array.getString(i));
            }
        } catch (JSONException e) {
            return Arrays.asList(Stations.BUILT_IN);
        }
        return entries;
    }

    void setStations(Collection<String> entries) {
        prefs.edit().remove("stations").remove("stationNames")
                .putString(STATIONS, new JSONArray(entries).toString()).apply();
    }

    /** The station name for typed text, which may be either line. Empty if there is none. */
    String findStation(String typed) {
        String wanted = FlowEngine.normal(typed);
        for (String entry : stations()) {
            for (String line : entry.split("\n")) {
                if (FlowEngine.normal(line).equals(wanted)) {
                    return FlowEngine.stationName(entry);
                }
            }
        }
        return "";
    }

    /** Whether a drop-down list on the dashboard is open. */
    boolean isOpen(String list) {
        return prefs.getBoolean("open." + list, false);
    }

    void setOpen(String list, boolean open) {
        prefs.edit().putBoolean("open." + list, open).apply();
    }

    /** The user's order for the tags of a dashboard list. Empty if never rearranged. */
    List<String> tagOrder(String list) {
        List<String> tags = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString("tagOrder." + list, "[]"));
            for (int i = 0; i < array.length(); i++) {
                tags.add(array.getString(i));
            }
        } catch (JSONException e) {
            tags.clear();
        }
        return tags;
    }

    void setTagOrder(String list, List<String> tags) {
        prefs.edit().putString("tagOrder." + list, new JSONArray(tags).toString()).apply();
    }

    String lastResult() {
        return prefs.getString("lastResult", "");
    }

    void setLastResult(String result) {
        prefs.edit().putString("lastResult", result).apply();
    }

    String details() {
        return prefs.getString("details", "");
    }

    void setDetails(String details) {
        prefs.edit().putString("details", details).apply();
    }

    private static SecretKey key() throws GeneralSecurityException {
        try {
            KeyStore keystore = KeyStore.getInstance("AndroidKeyStore");
            keystore.load(null);
            if (keystore.containsAlias(KEY_ALIAS)) {
                return (SecretKey) keystore.getKey(KEY_ALIAS, null);
            }
        } catch (java.io.IOException e) {
            throw new GeneralSecurityException(e);
        }
        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    private static String encrypt(String plain) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] data = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":"
                + Base64.encodeToString(data, Base64.NO_WRAP);
    }

    /** Returns an empty string if nothing is saved or it can no longer be decrypted. */
    private static String decrypt(String saved) {
        String[] parts = saved.split(":");
        if (parts.length != 2) {
            return "";
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(),
                    new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            return new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)),
                    StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            return "";
        }
    }
}
