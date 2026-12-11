package canteen;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Accounts, log-in and the "who is logged in" session. It also holds the account database (SQLite, one file,
 * quickdine.db, needs the sqlite-jdbc jar). The database stores log-in accounts only, never orders.
 * Account rule: anyone in the university (student, teacher, or any employee) can ask for an account from the
 * log-in screen with their ID and a password they choose. The account is PENDING until canteen staff check the
 * person's ID card and approve it. A pending or unregistered ID cannot log in, and a rejected request is deleted.
 * Staff accounts are not self-registered: one is created at the first start.
 * Table users(username, salt, password_hash, role, approval)
 *   username      University ID / staff username, stored as TEXT so leading zeros are kept
 *   password_hash SHA-256 of salt + password (the password itself is never stored)
 *   role          MEMBER (a university member who orders food) or STAFF
 *   approval      PENDING or APPROVED
 */
public class LoginService implements OrderService.Session, AutoCloseable {

    /** MEMBER = anybody in the university who orders food; STAFF = canteen staff who run the Staff Panel. */
    public enum Role {
        MEMBER("University Member"),
        STAFF("Canteen Staff");

        private final String label;

        Role(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** True for the role that uses the customer window. */
        public boolean isCustomer() {
            return this != STAFF;
        }
    }

    /** Where a registration stands. */
    public enum Approval {
        PENDING("Pending approval"),
        APPROVED("Approved");

        private final String label;

        Approval(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** One row of the users table. */
    public record Account(String username, String salt, String passwordHash, Role role, Approval approval) {
    }

    public static final String DEFAULT_STAFF_USERNAME = "staff";
    public static final String DEFAULT_STAFF_PASSWORD = "Staff2026!";   // prototype only: change it before real use

    private final Connection connection;
    private Account current;                             // null when nobody is logged in

    public LoginService(String databaseFile) throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile);
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS users ("
                    + "username TEXT PRIMARY KEY, "
                    + "salt TEXT NOT NULL, "
                    + "password_hash TEXT NOT NULL, "
                    + "role TEXT NOT NULL CHECK (role IN ('MEMBER','STAFF')), "
                    + "approval TEXT NOT NULL CHECK (approval IN ('PENDING','APPROVED')))");
        }
        if (countByRole(Role.STAFF) == 0) {              // first run: create one staff account
            String salt = newSalt();
            insert(new Account(DEFAULT_STAFF_USERNAME, salt, hash(salt, DEFAULT_STAFF_PASSWORD),
                    Role.STAFF, Approval.APPROVED));
        }
    }

    // ------------------------------------------------------------------ registration (anybody) and log in / out

    /**
     * A university member asks for an account. The request is saved as PENDING and cannot log in until
     * staff approve it. One account per ID. Returns the saved ID.
     */
    public String register(String id, String password, String confirm) throws SQLException {
        String cleanId = InputValidator.validateUserId(id);
        InputValidator.validateNewPassword(password, confirm);
        Account existing = find(cleanId);
        if (existing != null) {
            throw new IllegalStateException(existing.approval() == Approval.PENDING
                    ? "A registration for ID " + cleanId + " is already waiting for staff approval."
                    : "ID " + cleanId + " is already registered. Please log in.");
        }
        String salt = newSalt();
        insert(new Account(cleanId, salt, hash(salt, password), Role.MEMBER, Approval.PENDING));
        return cleanId;
    }

    /**
     * Log-in for the chosen role. Returns false for a wrong password. Throws IllegalArgumentException for badly
     * formed input and IllegalStateException when the ID is not registered or still waits for staff approval.
     */
    public boolean login(Role role, String username, String password) throws SQLException {
        String name;
        if (role == Role.STAFF) {
            name = InputValidator.validateUsername(username);
            if (password == null || password.isEmpty()) {
                throw new IllegalArgumentException("The password cannot be empty.");
            }
        } else {
            name = InputValidator.validateUserId(username);
            InputValidator.validatePassword(password);
        }

        Account account = find(name);
        if (account == null) {
            if (role.isCustomer()) {
                throw new IllegalStateException("ID " + name + " is not registered. Click Register to ask for an account.");
            }
            return false;
        }
        if (account.role() != role) {
            return false;
        }
        byte[] expected = account.passwordHash().getBytes(StandardCharsets.UTF_8);
        byte[] actual = hash(account.salt(), password).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            return false;
        }
        if (account.approval() == Approval.PENDING) {    // checked after the password, so only the owner learns it
            throw new IllegalStateException("Your registration is waiting for staff approval. "
                    + "Please go to the canteen staff with your ID card.");
        }
        current = account;
        return true;
    }

    public void logout() {
        current = null;
    }

    @Override public boolean isStaff() { return current != null && current.role() == Role.STAFF; }
    @Override public boolean isCustomer() { return current != null && current.role().isCustomer(); }
    @Override public String getCurrentUser() { return current == null ? null : current.username(); }
    public boolean isLoggedIn() { return current != null; }
    public Role getCurrentRole() { return current == null ? null : current.role(); }

    // ------------------------------------------------------------------ staff only: approve requests, manage members

    /** Staff: every member account, pending requests first, loaded into a CustomArrayList. */
    public CustomArrayList<Account> getMembers() throws SQLException {
        requireStaff();
        CustomArrayList<Account> list = new CustomArrayList<>();
        String sql = "SELECT username, salt, password_hash, role, approval FROM users "
                + "WHERE role = 'MEMBER' ORDER BY approval DESC, username";
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                list.add(readAccount(rows));
            }
        }
        return list;
    }

    /** Staff approves a pending registration after checking the person's ID card. Returns the ID. */
    public String approve(String id) throws SQLException {
        requireStaff();
        String cleanId = requirePending(id);
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE users SET approval = 'APPROVED' WHERE username = ? AND role = 'MEMBER'")) {
            statement.setString(1, cleanId);
            statement.executeUpdate();
        }
        return cleanId;
    }

    /** Staff rejects a pending registration; the request is deleted so the person can register again. */
    public String reject(String id) throws SQLException {
        requireStaff();
        String cleanId = requirePending(id);
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM users WHERE username = ? AND role = 'MEMBER' AND approval = 'PENDING'")) {
            statement.setString(1, cleanId);
            statement.executeUpdate();
        }
        return cleanId;
    }

    private String requirePending(String id) throws SQLException {
        String cleanId = InputValidator.validateUserId(id);
        Account account = find(cleanId);
        if (account == null || account.role() != Role.MEMBER || account.approval() != Approval.PENDING) {
            throw new IllegalStateException("There is no pending registration for ID " + cleanId + ".");
        }
        return cleanId;
    }

    /** Staff resets a forgotten password of a registered member. Returns the ID. */
    public String resetMemberPassword(String id, String password, String confirm) throws SQLException {
        requireStaff();
        String cleanId = InputValidator.validateUserId(id);
        InputValidator.validateNewPassword(password, confirm);
        Account account = find(cleanId);
        if (account == null || account.role() != Role.MEMBER) {
            throw new IllegalStateException("No registered member has ID " + cleanId + ".");
        }
        String salt = newSalt();
        String sql = "UPDATE users SET salt = ?, password_hash = ? WHERE username = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, salt);
            statement.setString(2, hash(salt, password));
            statement.setString(3, cleanId);
            statement.executeUpdate();
        }
        return cleanId;
    }

    private void requireStaff() {
        if (!isStaff()) {
            throw new IllegalStateException("Only a logged-in staff member can do this.");
        }
    }

    // ------------------------------------------------------------------ database (PreparedStatement: input is never glued into the SQL)

    private Account find(String username) throws SQLException {
        String sql = "SELECT username, salt, password_hash, role, approval FROM users WHERE username = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? readAccount(rows) : null;
            }
        }
    }

    private static Account readAccount(ResultSet rows) throws SQLException {
        return new Account(rows.getString(1), rows.getString(2), rows.getString(3),
                Role.valueOf(rows.getString(4)), Approval.valueOf(rows.getString(5)));
    }

    private void insert(Account account) throws SQLException {
        String sql = "INSERT INTO users (username, salt, password_hash, role, approval) VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, account.username());
            statement.setString(2, account.salt());
            statement.setString(3, account.passwordHash());
            statement.setString(4, account.role().name());
            statement.setString(5, account.approval().name());
            statement.executeUpdate();
        }
    }

    private int countByRole(Role role) throws SQLException {
        String sql = "SELECT COUNT(*) FROM users WHERE role = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, role.name());
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }

    // ------------------------------------------------------------------ password hashing (one round of SHA-256 with a salt)

    private static String newSalt() {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        return toHex(bytes);
    }

    private static String hash(String salt, String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return toHex(digest.digest((salt + password).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available.", ex);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < bytes.length; i++) {
            text.append(String.format("%02x", bytes[i]));
        }
        return text.toString();
    }
}
