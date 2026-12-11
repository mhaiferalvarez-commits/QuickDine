package canteen;

import canteen.LoginService.Role;
import javax.swing.*;
import java.sql.SQLException;

/**
 * Program start. Two separate windows share one OrderService:
 *   CustomerFrame - any university member (place orders, see the queue board and track orders; a PWD ID joins the priority queue)
 *   StaffFrame    - canteen staff (priority and regular queues, order status, member accounts (approve registrations))
 * Nobody sees either window before the log-in check; the log-in decides which window opens.
 * This is a single-computer prototype: both windows run in one Java process and share the in-memory orders.
 */
public class QuickDine {
    public static final String DATABASE_FILE = "quickdine.db";

    private final LoginService loginService;             // null if the database could not be opened
    private final LoginFrame loginFrame;
    private final CustomerFrame customerFrame;
    private final StaffFrame staffFrame;

    public QuickDine(OrderService service, LoginService loginService, String startupProblem) {
        this.loginService = loginService;
        this.loginFrame = new LoginFrame(this, loginService);
        this.customerFrame = new CustomerFrame(this, service);
        this.staffFrame = new StaffFrame(this, service, loginService);
        if (startupProblem != null) {
            loginFrame.showProblem(startupProblem);
        }
    }

    public void start() {
        loginFrame.setVisible(true);
        loginFrame.focusUser();
    }

    /** Called by the log-in window after a correct log-in: opens the window of that role. */
    public void onLoginSuccess() {
        loginFrame.setVisible(false);
        if (loginService.isStaff()) {
            staffFrame.open(loginService.getCurrentUser());
        } else {
            customerFrame.open(loginService.getCurrentUser(), loginService.getCurrentRole());
        }
    }

    /** Called by either window: logs out and goes back to the log-in window. */
    public void onLogout() {
        if (loginService != null) {
            loginService.logout();
        }
        customerFrame.close();
        staffFrame.close();
        loginFrame.clearFields();
        loginFrame.setVisible(true);
        loginFrame.focusUser();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            LoginService loginService = null;
            String problem = null;
            try {
                loginService = new LoginService(DATABASE_FILE);
                System.out.println("First run? Default staff account: " + LoginService.DEFAULT_STAFF_USERNAME
                        + " / " + LoginService.DEFAULT_STAFF_PASSWORD);
            } catch (SQLException | LinkageError ex) {       // LinkageError: a jar the driver needs is missing
                ex.printStackTrace();                        // full details in the console
                problem = "The account database could not be opened: " + ex.getMessage()
                        + " (Is the sqlite-jdbc jar on the class path?)";
            }
            new QuickDine(new OrderService(loginService), loginService, problem).start();
        });
    }
}
