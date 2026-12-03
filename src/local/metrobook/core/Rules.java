package local.metrobook.core;

/**
 * Limits on what the user can enter. Each check returns the message to show, or null if the value
 * is acceptable.
 */
public final class Rules {
    public static final int MAX_PASSWORD_LENGTH = 10;
    public static final int CARD_NUMBER_LENGTH = 9;

    private Rules() {
    }

    public static String passwordProblem(String password) {
        if (password.isEmpty()) {
            return "Enter your password";
        }
        if (password.length() > MAX_PASSWORD_LENGTH) {
            return "Password can be at most " + MAX_PASSWORD_LENGTH + " characters";
        }
        return null;
    }

    public static String cardProblem(String number) {
        if (number.isEmpty()) {
            return "Enter the metro card number";
        }
        if (!number.matches("[0-9]+")) {
            return "Card number can contain digits only";
        }
        if (number.length() != CARD_NUMBER_LENGTH) {
            return "Card number must be exactly " + CARD_NUMBER_LENGTH + " digits (you entered "
                    + number.length() + ")";
        }
        return null;
    }

    /**
     * @param typed what the user entered
     * @param found the listed station it matched, or empty if it matched none
     */
    public static String stationProblem(String typed, String found) {
        if (typed.trim().isEmpty()) {
            return "Enter a station";
        }
        if (found.isEmpty()) {
            return "\"" + typed.trim() + "\" is not a listed station. Pick one from the list";
        }
        return null;
    }
}
