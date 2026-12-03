package local.metrobook.core;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A UPI app on the phone, and how to recognise its tile on the metro app's payment page. */
public final class UpiApp {
    public static final UpiApp GOOGLE_PAY =
            new UpiApp("com.google.android.apps.nbu.paisa.user", "Google Pay");

    /** Names a payment page may use that differ from the name of the installed app. */
    private static final Map<String, List<String>> OTHER_NAMES = new HashMap<>();

    static {
        names(GOOGLE_PAY.packageName, "GPay", "Google Pay", "Tez");
        names("in.org.npci.upiapp", "BHIM");
        names("com.phonepe.app", "PhonePe");
        names("net.one97.paytm", "Paytm");
        names("in.amazon.mShop.android.shopping", "Amazon Pay", "Amazon");
        names("com.dreamplug.androidapp", "CRED");
        names("com.whatsapp", "WhatsApp", "WhatsApp Pay");
    }

    public final String packageName;
    public final String label;

    public UpiApp(String packageName, String label) {
        this.packageName = packageName;
        this.label = label;
    }

    /**
     * @param shownName   the text under the tile, such as "BHIM App"
     * @param description the tile's content description, such as "pi_upi_bhim_app"
     */
    boolean matches(String shownName, String description) {
        String shown = simple(shownName);
        String code = simple(description.replaceFirst("^pi_upi_", ""));
        List<String> known = OTHER_NAMES.get(packageName);
        if (known != null) {
            return known.contains(shown) || known.contains(code);
        }
        // Other apps must match their own name exactly, so that a similar app is not chosen.
        String own = simple(label);
        return !own.isEmpty() && (own.equals(shown) || own.equals(code));
    }

    private static void names(String packageName, String... names) {
        String[] simplified = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            simplified[i] = simple(names[i]);
        }
        OTHER_NAMES.put(packageName, Arrays.asList(simplified));
    }

    /** Lower case letters and digits only, without a trailing "app" or "upi". */
    private static String simple(String name) {
        String plain = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        String trimmed = plain.replaceAll("(app|upi)+$", "");
        return trimmed.isEmpty() ? plain : trimmed;
    }
}
