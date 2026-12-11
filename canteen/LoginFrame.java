package canteen;

import canteen.LoginService.Role;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.sql.SQLException;

/**
 * The log-in window, shown when nobody is logged in. Any university member (student, teacher or employee)
 * logs in with the university ID; canteen staff log in with a username. A new member taps Register, and
 * the account works only after canteen staff approve it. The account is checked against the database.
 */
public class LoginFrame extends JFrame implements ActionListener {
    private final QuickDine app;
    private final LoginService loginService;             // null if the database could not be opened

    private final JRadioButton rbMember = new JRadioButton("University Member", true);
    private final JRadioButton rbStaff = new JRadioButton("Canteen Staff");
    private final JLabel lblUser = new JLabel("University ID");
    private final JTextField txtUser = new JTextField(16);
    private final JPasswordField txtPassword = new JPasswordField(16);
    private final JButton btnLogin = UiStyle.primaryButton("Log In");
    private final JButton btnRegister = UiStyle.button("Register (new member)");
    private final JLabel lblMessage = new JLabel(" ");
    private String startupProblem;                       // the real reason the database did not open

    public LoginFrame(QuickDine app, LoginService loginService) {
        super("QuickDine - Log In");
        this.app = app;
        this.loginService = loginService;
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(560, 640);
        setLocationRelativeTo(null);
        getContentPane().setBackground(Color.WHITE);
        setLayout(new GridBagLayout());                  // centres the card

        JPanel card = new JPanel(new GridLayout(0, 1, 0, 8));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiStyle.LINE), new EmptyBorder(20, 28, 20, 28)));
        card.setPreferredSize(new Dimension(440, 500));

        JLabel note = new JLabel("<html>Everyone in the university can use QuickDine: students, teachers and all employees. New here? Click Register. Canteen staff must approve your account before you can log in.</html>");
        note.setFont(UiStyle.SMALL);
        note.setForeground(UiStyle.MUTED);

        ButtonGroup group = new ButtonGroup();           // only one role can be selected
        JRadioButton[] roles = {rbMember, rbStaff};
        JPanel roleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        roleRow.setOpaque(false);
        roleRow.add(new JLabel("Log in as:"));
        for (int i = 0; i < roles.length; i++) {
            group.add(roles[i]);
            roles[i].setOpaque(false);
            roles[i].setFont(UiStyle.BOLD);
            roles[i].addActionListener(this);
            roleRow.add(roles[i]);
        }

        JLabel lblPass = new JLabel("Password");
        lblPass.setFont(UiStyle.BOLD);
        lblUser.setFont(UiStyle.BOLD);
        txtUser.setFont(UiStyle.PLAIN);
        txtPassword.setFont(UiStyle.PLAIN);
        lblMessage.setFont(UiStyle.SMALL);
        btnLogin.addActionListener(this);
        btnRegister.addActionListener(this);
        txtPassword.addActionListener(this);             // Enter in the password field logs in

        // typing check: an ID accepts digits only (max 12); a staff username accepts letters, digits, underscore
        txtUser.addKeyListener(new KeyAdapter() {
            @Override
            public void keyTyped(KeyEvent e) {
                char c = e.getKeyChar();
                if (c == KeyEvent.VK_BACK_SPACE || c == KeyEvent.VK_DELETE || c == KeyEvent.VK_ENTER) {
                    return;
                }
                boolean staff = rbStaff.isSelected();
                boolean allowed = staff ? InputValidator.isAllowedUsernameCharacter(c)
                        : InputValidator.isAllowedIdCharacter(c);
                int max = staff ? InputValidator.MAX_USERNAME_LENGTH : InputValidator.MAX_ID_LENGTH;
                if (!allowed || txtUser.getText().length() >= max) {
                    e.consume();
                    Toolkit.getDefaultToolkit().beep();
                }
            }
        });

        card.add(UiStyle.title("Log In"));
        card.add(note);
        card.add(roleRow);
        card.add(lblUser);
        card.add(txtUser);
        card.add(lblPass);
        card.add(txtPassword);
        card.add(btnLogin);
        card.add(btnRegister);
        card.add(lblMessage);
        add(card);
    }

    private Role selectedRole() {
        return rbStaff.isSelected() ? Role.STAFF : Role.MEMBER;
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        Object source = e.getSource();
        if (source == rbMember || source == rbStaff) {
            lblUser.setText(selectedRole() == Role.STAFF ? "Staff username" : "University ID");
            txtUser.setText("");
            lblMessage.setText(" ");
            return;
        }
        if (source == btnRegister) {
            showRegisterDialog();
            return;
        }
        // Log In button or Enter key
        if (loginService == null) {
            UiStyle.message(lblMessage, startupProblem != null ? "<html>" + startupProblem + "</html>"
                    : "Log-in is unavailable: the account database could not be opened.", true);
            return;
        }
        try {
            boolean ok = loginService.login(selectedRole(), txtUser.getText(), new String(txtPassword.getPassword()));
            if (ok) {
                clearFields();
                app.onLoginSuccess();
            } else {
                txtPassword.setText("");
                UiStyle.message(lblMessage, "Incorrect password for this ID (or wrong account type).", true);
            }
        } catch (IllegalArgumentException | IllegalStateException ex) {
            UiStyle.message(lblMessage, ex.getMessage(), true);
        } catch (SQLException ex) {
            UiStyle.message(lblMessage, "Database error: " + ex.getMessage(), true);
        }
    }

    public void clearFields() {
        txtUser.setText("");
        txtPassword.setText("");
        lblMessage.setText(" ");
        rbMember.setSelected(true);
        lblUser.setText("University ID");
    }

    public void focusUser() {
        txtUser.requestFocusInWindow();
    }

    /** Shows a start-up problem (for example a missing database driver) on the log-in screen. */
    public void showProblem(String text) {
        startupProblem = text;
        UiStyle.message(lblMessage, "<html>" + text + "</html>", true);
    }

    /** Registration form: ID + password. The request is saved as pending until canteen staff approve it. */
    private void showRegisterDialog() {
        if (loginService == null) {
            UiStyle.message(lblMessage, "Registration is unavailable: the account database could not be opened.", true);
            return;
        }
        JDialog dialog = new JDialog(this, "Register - University Member", true);
        JTextField txtId = new JTextField(16);
        JPasswordField txtPass = new JPasswordField(16);
        JPasswordField txtConfirm = new JPasswordField(16);
        JLabel lblError = new JLabel(" ");
        JButton btnSend = UiStyle.primaryButton("Send Registration");
        JButton btnCancel = UiStyle.button("Cancel");

        txtId.addKeyListener(new KeyAdapter() {                  // typing check: digits only, max 12
            @Override
            public void keyTyped(KeyEvent e) {
                char c = e.getKeyChar();
                if (c == KeyEvent.VK_BACK_SPACE || c == KeyEvent.VK_DELETE || c == KeyEvent.VK_ENTER) {
                    return;
                }
                if (!InputValidator.isAllowedIdCharacter(c) || txtId.getText().length() >= InputValidator.MAX_ID_LENGTH) {
                    e.consume();
                    Toolkit.getDefaultToolkit().beep();
                }
            }
        });
        lblError.setFont(UiStyle.SMALL);
        JLabel help = new JLabel("<html>Use your university ID (student number or employee number), "
                + InputValidator.MIN_ID_LENGTH + " to " + InputValidator.MAX_ID_LENGTH + " digits. Choose a password of "
                + InputValidator.MIN_PASSWORD_LENGTH + " to " + InputValidator.MAX_PASSWORD_LENGTH
                + " characters. After you register, bring your ID card to the canteen staff so they can approve your account.</html>");
        help.setFont(UiStyle.SMALL);
        help.setForeground(UiStyle.MUTED);

        JPanel form = new JPanel(new GridLayout(0, 1, 0, 6));
        form.setBorder(new EmptyBorder(16, 20, 10, 20));
        form.add(help);
        form.add(new JLabel("University ID"));
        form.add(txtId);
        form.add(new JLabel("Password"));
        form.add(txtPass);
        form.add(new JLabel("Confirm password"));
        form.add(txtConfirm);
        form.add(lblError);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setBorder(new EmptyBorder(0, 20, 14, 20));
        buttons.add(btnCancel);
        buttons.add(btnSend);

        btnCancel.addActionListener(ev -> dialog.dispose());
        btnSend.addActionListener(ev -> {
            try {
                String saved = loginService.register(txtId.getText(), new String(txtPass.getPassword()),
                        new String(txtConfirm.getPassword()));
                dialog.dispose();
                UiStyle.message(lblMessage, "Registration for ID " + saved + " was sent. Please see the canteen staff "
                        + "with your ID card. You can log in after approval.", false);
            } catch (IllegalArgumentException | IllegalStateException ex) {
                UiStyle.message(lblError, "<html>" + ex.getMessage() + "</html>", true);
            } catch (SQLException ex) {
                UiStyle.message(lblError, "Database error: " + ex.getMessage(), true);
            }
        });
        dialog.add(form, BorderLayout.CENTER);
        dialog.add(buttons, BorderLayout.SOUTH);
        dialog.setSize(440, 430);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }
}
