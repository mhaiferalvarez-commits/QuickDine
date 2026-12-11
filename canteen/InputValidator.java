package canteen;

/**
 * Input validation: blocks invalid characters while typing and checks the complete value on submit.
 */
public final class InputValidator {
    public static final int MIN_ID_LENGTH = 6;           // University ID (student or employee number): 6 to 12 digits
    public static final int MAX_ID_LENGTH = 12;
    public static final int MIN_PASSWORD_LENGTH = 8;
    public static final int MAX_PASSWORD_LENGTH = 30;
    public static final int MIN_USERNAME_LENGTH = 3;     // staff username
    public static final int MAX_USERNAME_LENGTH = 20;
    public static final String ORDER_ID_PREFIX = "QD-";  // Order ID looks like QD-1001
    public static final int MAX_ORDER_ID_LENGTH = 12;
    public static final int MAX_PWD_ID_LENGTH = 19;      // RR-PPMM-BBB-NNNNNNN: 16 digits + 3 hyphens

    private InputValidator() {
    }

    // ------------------------------------------------------------------ while typing

    public static boolean isAllowedIdCharacter(char c) {
        return c >= '0' && c <= '9';
    }

    public static boolean isAllowedUsernameCharacter(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
    }

    public static boolean isAllowedOrderIdCharacter(char c) {
        return (c >= '0' && c <= '9') || c == '-' || c == 'q' || c == 'Q' || c == 'd' || c == 'D';
    }

    public static boolean isAllowedPwdIdCharacter(char c) {
        return (c >= '0' && c <= '9') || c == '-';
    }

    // ------------------------------------------------------------------ on submit (each returns the cleaned value)

    /** University ID of a student, teacher or employee: digits only, 6 to 12 of them. Kept as text so leading zeros stay. */
    public static String validateUserId(String text) {
        String id = text == null ? "" : text.trim();
        if (id.isEmpty()) {
            throw new IllegalArgumentException("The ID cannot be empty.");
        }
        for (int i = 0; i < id.length(); i++) {
            if (!isAllowedIdCharacter(id.charAt(i))) {
                throw new IllegalArgumentException("The ID must contain digits only.");
            }
        }
        if (id.length() < MIN_ID_LENGTH || id.length() > MAX_ID_LENGTH) {
            throw new IllegalArgumentException("The ID must be " + MIN_ID_LENGTH + " to " + MAX_ID_LENGTH + " digits long.");
        }
        return id;
    }

    public static String validateUsername(String text) {
        String name = text == null ? "" : text.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("The username cannot be empty.");
        }
        for (int i = 0; i < name.length(); i++) {
            if (!isAllowedUsernameCharacter(name.charAt(i))) {
                throw new IllegalArgumentException("The username may contain letters, digits and underscore only.");
            }
        }
        if (name.length() < MIN_USERNAME_LENGTH || name.length() > MAX_USERNAME_LENGTH) {
            throw new IllegalArgumentException("The username must be " + MIN_USERNAME_LENGTH + " to "
                    + MAX_USERNAME_LENGTH + " characters long.");
        }
        return name;
    }

    /** A password: 8 to 30 characters, no spaces. */
    public static void validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH || password.length() > MAX_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("The password must be " + MIN_PASSWORD_LENGTH + " to "
                    + MAX_PASSWORD_LENGTH + " characters long.");
        }
        for (int i = 0; i < password.length(); i++) {
            if (Character.isWhitespace(password.charAt(i))) {
                throw new IllegalArgumentException("The password cannot contain spaces.");
            }
        }
    }

    /** A new password typed twice (used when staff reset a password). */
    public static void validateNewPassword(String password, String confirm) {
        validatePassword(password);
        if (!password.equals(confirm)) {
            throw new IllegalArgumentException("The two passwords do not match.");
        }
    }

    /** Order ID such as QD-1001. Returns it in capital letters. */
    public static String validateOrderId(String text) {
        String id = text == null ? "" : text.trim().toUpperCase();
        if (id.isEmpty()) {
            throw new IllegalArgumentException("Please enter an Order ID.");
        }
        boolean digitsOnly = true;                       // typing just 1003 means QD-1003
        for (int i = 0; i < id.length(); i++) {
            if (id.charAt(i) < '0' || id.charAt(i) > '9') {
                digitsOnly = false;
            }
        }
        if (digitsOnly) {
            id = ORDER_ID_PREFIX + id;
        }
        if (!id.startsWith(ORDER_ID_PREFIX) || id.length() < ORDER_ID_PREFIX.length() + 4
                || id.length() > MAX_ORDER_ID_LENGTH) {
            throw new IllegalArgumentException("An Order ID looks like QD-1001 (typing just 1001 also works).");
        }
        for (int i = ORDER_ID_PREFIX.length(); i < id.length(); i++) {
            if (id.charAt(i) < '0' || id.charAt(i) > '9') {
                throw new IllegalArgumentException("An Order ID looks like QD-1001 (typing just 1001 also works).");
            }
        }
        return id;
    }

    /**
     * PWD ID typed to join the priority queue. The official format is RR-PPMM-BBB-NNNNNNN (region, province and
     * municipality, barangay, and a 7-digit sequential number), for example 03-5402-013-0000001. Some local
     * governments issue a 5-digit sequential number, so that variant is accepted too. The hyphens may be left out.
     * Only the format is checked: QuickDine cannot confirm that the ID is genuine or belongs to the person, so staff
     * check the PWD ID card when the order is claimed. Returns the ID with hyphens.
     */
    public static String validatePwdId(String text) {
        String id = text == null ? "" : text.trim();
        if (id.isEmpty()) {
            throw new IllegalArgumentException("Please enter the PWD ID.");
        }
        String digits = id.replace("-", "");
        for (int i = 0; i < digits.length(); i++) {
            if (digits.charAt(i) < '0' || digits.charAt(i) > '9') {
                throw new IllegalArgumentException("The PWD ID may contain digits and hyphens only.");
            }
        }
        if (digits.length() != 14 && digits.length() != 16) {        // 9 code digits + 5 or 7 sequential digits
            throw new IllegalArgumentException("A PWD ID looks like 03-5402-013-0000001 (RR-PPMM-BBB-NNNNNNN).");
        }
        if (id.contains("-")) {                                       // hyphens, if typed, must be in the right places
            String[] parts = id.split("-", -1);
            boolean shapeOk = parts.length == 4 && parts[0].length() == 2 && parts[1].length() == 4
                    && parts[2].length() == 3 && (parts[3].length() == 5 || parts[3].length() == 7);
            if (!shapeOk) {
                throw new IllegalArgumentException("A PWD ID looks like 03-5402-013-0000001 (RR-PPMM-BBB-NNNNNNN).");
            }
            return id;
        }
        return digits.substring(0, 2) + "-" + digits.substring(2, 6) + "-" + digits.substring(6, 9)
                + "-" + digits.substring(9);
    }
}
