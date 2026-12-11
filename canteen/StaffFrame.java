package canteen;

import canteen.LoginService.Role;
import canteen.Order.Status;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.SQLException;

/**
 * The staff window: Staff Panel and Accounts tabs. It opens only after a correct staff log-in.
 * Staff Panel: two separate FIFO queues (priority for PWD, regular) that work at the same time, each with its
 * own Serve Next button, all active orders, status counters, and order-status buttons.
 * Accounts: members register themselves from the log-in screen; staff approve or reject each request after checking the ID card, and reset passwords.
 * StaffPanel and AccountsPanel are nested classes of this file. Every staff action is also role-checked
 * inside OrderService and LoginService, not only by this window being separate.
 */
public class StaffFrame extends JFrame implements ActionListener {
    private final QuickDine app;
    private final StaffPanel staffPanel;
    private final AccountsPanel accountsPanel;
    private final JTabbedPane tabs = new JTabbedPane();
    private final JLabel lblMode = new JLabel(" ");
    private final JButton btnLogout = UiStyle.button("Log Out");

    public StaffFrame(QuickDine app, OrderService service, LoginService loginService) {
        super("QuickDine - Staff");
        this.app = app;
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setSize(1240, 780);
        setMinimumSize(new Dimension(1120, 720));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        staffPanel = new StaffPanel(service);
        accountsPanel = new AccountsPanel(loginService);
        tabs.setFont(UiStyle.BOLD);
        tabs.addTab("Staff Panel", staffPanel);
        tabs.addTab("Member Accounts", accountsPanel);
        tabs.addChangeListener(e -> refreshAll());

        btnLogout.addActionListener(this);
        add(UiStyle.header("Staff", lblMode, btnLogout), BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                app.onLogout();
            }
        });
    }

    public void open(String username) {
        lblMode.setText("Staff: " + username);
        tabs.setSelectedIndex(0);
        refreshAll();
        setVisible(true);
    }

    public void close() {
        staffPanel.clearMessage();
        accountsPanel.clearMessage();
        setVisible(false);
    }

    private void refreshAll() {
        staffPanel.refresh();
        accountsPanel.refresh();
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        int answer = JOptionPane.showConfirmDialog(this, "Log out of QuickDine?", "Log Out", JOptionPane.YES_NO_OPTION);
        if (answer == JOptionPane.YES_OPTION) {
            app.onLogout();
        }
    }

    static class StaffPanel extends JPanel implements ActionListener {
        private final OrderService service;

        private final JLabel[] counters = new JLabel[Status.values().length];
        private final DefaultTableModel priorityModel = new DefaultTableModel(new String[]{"#", "Order ID", "ID", "PWD ID", "Items"}, 0);
        private final DefaultTableModel regularModel = new DefaultTableModel(new String[]{"#", "Order ID", "ID", "Items"}, 0);
        private final DefaultTableModel ordersModel = new DefaultTableModel(
                new String[]{"Order ID", "ID", "Queue", "PWD ID", "Items", "Total", "Status"}, 0);
        private final JTable ordersTable = UiStyle.table(ordersModel);
        private final JLabel lblNextPriority = new JLabel(" ");
        private final JLabel lblNextRegular = new JLabel(" ");
        private final JLabel lblMessage = new JLabel(" ");
        private final JLabel lblFilter = new JLabel(" ");
        private String filterId;                         // when set, the Active Orders table shows only this Order ID

        private final JTextField txtSearch = new JTextField(10);
        private final JButton btnSearch = UiStyle.button("Find Order ID");
        private final JButton btnShowAll = UiStyle.button("Show All");
        private final JButton btnServePriority = UiStyle.primaryButton("Serve Next Priority Order");
        private final JButton btnServeRegular = UiStyle.primaryButton("Serve Next Regular Order");
        private final JButton btnReady = UiStyle.button("Mark Ready");
        private final JButton btnClaimed = UiStyle.button("Mark Claimed");
        private final JButton btnCancel = UiStyle.button("Cancel Order");
        private final JButton btnClear = UiStyle.button("Clear Finished");

        public StaffPanel(OrderService service) {
            this.service = service;
            setLayout(new BorderLayout(12, 12));
            setBackground(Color.WHITE);
            setBorder(new EmptyBorder(16, 18, 12, 18));

            JPanel north = new JPanel(new BorderLayout(0, 10));
            north.setOpaque(false);
            north.add(UiStyle.title("Staff Panel"), BorderLayout.NORTH);
            north.add(buildCounters(), BorderLayout.CENTER);
            add(north, BorderLayout.NORTH);

            JPanel center = new JPanel(new BorderLayout(14, 0));
            center.setOpaque(false);
            JPanel queues = new JPanel(new GridLayout(2, 1, 0, 8));   // two separate queues, both active at the same time
            queues.setOpaque(false);
            queues.setPreferredSize(new Dimension(440, 0));
            queues.add(buildQueueSide("Priority Queue - PWD (FIFO: front at the top)", priorityModel, lblNextPriority, btnServePriority));
            queues.add(buildQueueSide("Regular Queue (FIFO: front at the top)", regularModel, lblNextRegular, btnServeRegular));
            center.add(queues, BorderLayout.WEST);
            center.add(buildOrdersSide(), BorderLayout.CENTER);
            add(center, BorderLayout.CENTER);

            lblMessage.setFont(UiStyle.BOLD);
            add(lblMessage, BorderLayout.SOUTH);
        }

        private JPanel buildCounters() {
            JPanel row = new JPanel(new GridLayout(1, counters.length, 10, 0));
            row.setOpaque(false);
            Status[] statuses = Status.values();
            for (int i = 0; i < statuses.length; i++) {
                JPanel tile = UiStyle.card();
                tile.setLayout(new BorderLayout());
                counters[i] = new JLabel("0", SwingConstants.CENTER);
                counters[i].setFont(new Font("SansSerif", Font.BOLD, 24));
                counters[i].setForeground(UiStyle.statusColor(statuses[i]));
                JLabel caption = new JLabel(statuses[i].label(), SwingConstants.CENTER);
                caption.setFont(UiStyle.BOLD);
                tile.add(counters[i], BorderLayout.CENTER);
                tile.add(caption, BorderLayout.SOUTH);
                row.add(tile);
            }
            return row;
        }

        /** One queue: its table (front at the top), the next order to serve and its own Serve button. */
        private JPanel buildQueueSide(String title, DefaultTableModel model, JLabel lblNext, JButton btnServe) {
            JPanel side = new JPanel(new BorderLayout(6, 6));
            side.setBackground(Color.WHITE);
            side.setBorder(UiStyle.titled(title));
            JTable queueTable = UiStyle.table(model);
            queueTable.getColumnModel().getColumn(0).setMaxWidth(40);
            queueTable.setRowSelectionAllowed(false);
            side.add(new JScrollPane(queueTable), BorderLayout.CENTER);

            lblNext.setFont(UiStyle.PLAIN);
            btnServe.addActionListener(this);
            JPanel south = new JPanel(new BorderLayout(6, 6));
            south.setOpaque(false);
            south.add(lblNext, BorderLayout.NORTH);
            south.add(btnServe, BorderLayout.SOUTH);
            side.add(south, BorderLayout.SOUTH);
            return side;
        }

        private JPanel buildOrdersSide() {
            JPanel side = new JPanel(new BorderLayout(6, 6));
            side.setBackground(Color.WHITE);
            side.setBorder(UiStyle.titled("Active Orders (select one)"));

            // search row: Order ID typing check = only Q, D, digits and "-" are accepted
            txtSearch.setFont(UiStyle.PLAIN);
            txtSearch.addActionListener(this);
            txtSearch.addKeyListener(new KeyAdapter() {
                @Override
                public void keyTyped(KeyEvent e) {
                    char c = e.getKeyChar();
                    if (c == KeyEvent.VK_BACK_SPACE || c == KeyEvent.VK_DELETE || c == KeyEvent.VK_ENTER) {
                        return;
                    }
                    boolean full = txtSearch.getText().length() >= InputValidator.MAX_ORDER_ID_LENGTH;
                    if (!InputValidator.isAllowedOrderIdCharacter(c) || full) {
                        e.consume();
                        Toolkit.getDefaultToolkit().beep();
                    } else {
                        e.setKeyChar(Character.toUpperCase(c));
                    }
                }
            });
            btnSearch.addActionListener(this);
            btnShowAll.addActionListener(this);
            lblFilter.setFont(UiStyle.SMALL);
            lblFilter.setForeground(UiStyle.MUTED);
            JPanel searchRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            searchRow.setOpaque(false);
            searchRow.add(new JLabel("Order ID:"));
            searchRow.add(txtSearch);
            searchRow.add(btnSearch);
            searchRow.add(btnShowAll);
            searchRow.add(lblFilter);
            side.add(searchRow, BorderLayout.NORTH);

            int[] widths = {70, 85, 85, 110, 160, 60, 110};
            for (int i = 0; i < widths.length; i++) {
                ordersTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            }
            side.add(new JScrollPane(ordersTable), BorderLayout.CENTER);

            btnReady.addActionListener(this);
            btnClaimed.addActionListener(this);
            btnCancel.addActionListener(this);
            btnClear.addActionListener(this);
            JPanel buttons = new JPanel(new GridLayout(2, 2, 6, 6));
            buttons.setOpaque(false);
            buttons.add(btnReady);
            buttons.add(btnClaimed);
            buttons.add(btnCancel);
            buttons.add(btnClear);
            side.add(buttons, BorderLayout.SOUTH);
            return side;
        }

        // ------------------------------------------------------------------ buttons

        @Override
        public void actionPerformed(ActionEvent e) {
            Object source = e.getSource();
            try {
                if (source == btnServePriority || source == btnServeRegular) {
                    Order order = source == btnServePriority ? service.serveNextPriorityOrder() : service.serveNextRegularOrder();
                    showSuccess(order.getOrderId() + " (ID " + order.getUserId() + ", " + order.getLane()
                            + ") was removed from the front of its queue and is now Preparing.");
                } else if (source == btnClear) {
                    int removed = service.clearFinishedOrders();
                    if (removed == 0) {
                        UiStyle.message(lblMessage, "There are no Claimed or Cancelled orders to clear.", true);
                    } else {
                        showSuccess(removed + " finished order(s) removed from the list.");
                    }
                } else if (source == btnSearch || source == txtSearch) {
                    searchOrder();
                } else if (source == btnShowAll) {
                    clearFilter();
                } else {
                    String orderId = selectedOrderId();
                    if (orderId == null) {
                        UiStyle.message(lblMessage, "Please select an order in the Active Orders table first.", true);
                        return;
                    }
                    if (source == btnReady) {
                        Order order = service.markReady(orderId);
                        showSuccess(order.getOrderId() + " is now " + order.getStatus().label() + ".");
                    } else if (source == btnClaimed) {
                        Order order = service.markClaimed(orderId);
                        showSuccess(order.getOrderId() + " is now " + order.getStatus().label()
                                + (order.isPriority() ? ". Check the PWD ID card: " + order.getPwdId() : "."));
                    } else if (source == btnCancel) {
                        int answer = JOptionPane.showConfirmDialog(this, "Cancel order " + orderId + "?",
                                "Confirm cancellation", JOptionPane.YES_NO_OPTION);
                        if (answer == JOptionPane.YES_OPTION) {
                            Order order = service.cancelOrder(orderId);
                            showSuccess(order.getOrderId() + " is now " + order.getStatus().label() + ".");
                        }
                    }
                }
            } catch (IllegalArgumentException | IllegalStateException ex) {
                UiStyle.message(lblMessage, ex.getMessage(), true);
            }
        }

        /**
         * Order ID search: hash table lookup. The Active Orders table then shows ONLY the order with that Order ID
         * (typing 1003 means QD-1003). An empty search, or Show All, brings every order back.
         */
        private void searchOrder() {
            if (txtSearch.getText().trim().isEmpty()) {
                clearFilter();
                return;
            }
            String id;
            try {
                id = InputValidator.validateOrderId(txtSearch.getText());
            } catch (IllegalArgumentException ex) {
                ordersTable.clearSelection();                              // no row stays highlighted by mistake
                UiStyle.message(lblMessage, ex.getMessage(), true);
                return;
            }
            filterId = id;
            txtSearch.setText(id);
            refresh();
            Order order = service.findOrder(id);
            if (order == null) {
                UiStyle.message(lblMessage, "No active order with Order ID " + id + ".", true);
            } else {
                selectRow(id);
                UiStyle.message(lblMessage, order + "  |  " + order.getLane() + "  |  Total PHP " + order.getTotal(), false);
            }
        }

        private void clearFilter() {
            filterId = null;
            txtSearch.setText("");
            refresh();
            UiStyle.message(lblMessage, "Showing all active orders.", false);
        }

        private void selectRow(String orderId) {
            for (int row = 0; row < ordersModel.getRowCount(); row++) {
                if (orderId.equals(ordersModel.getValueAt(row, 0))) {
                    ordersTable.setRowSelectionInterval(row, row);
                    ordersTable.scrollRectToVisible(ordersTable.getCellRect(row, 0, true));
                    return;
                }
            }
        }

        private String selectedOrderId() {
            int row = ordersTable.getSelectedRow();
            return row < 0 ? null : (String) ordersModel.getValueAt(row, 0);
        }

        private void showSuccess(String text) {
            refresh();
            UiStyle.message(lblMessage, text, false);
        }

        public void clearMessage() {
            lblMessage.setText(" ");
            txtSearch.setText("");
            filterId = null;
            ordersTable.clearSelection();
        }

        /** Reloads both queue tables, the orders table and the counters; keeps the selected row when it still exists. */
        public void refresh() {
            String keepSelected = selectedOrderId();

            Status[] statuses = Status.values();
            for (int i = 0; i < statuses.length; i++) {
                counters[i].setText(String.valueOf(service.countByStatus(statuses[i])));
            }

            priorityModel.setRowCount(0);
            CustomArrayList<Order> priority = service.getPendingOrders(true);   // traversal of the priority queue
            for (int i = 0; i < priority.size(); i++) {
                Order o = priority.get(i);
                priorityModel.addRow(new Object[]{i + 1, o.getOrderId(), o.getUserId(), o.getPwdId(), o.getItemSummary()});
            }
            lblNextPriority.setText(priority.isEmpty() ? "Next to serve: none (priority queue is empty)"
                    : "Next to serve: " + priority.get(0).getOrderId() + "   |   Waiting: " + priority.size());

            regularModel.setRowCount(0);
            CustomArrayList<Order> regular = service.getPendingOrders(false);   // traversal of the regular queue
            for (int i = 0; i < regular.size(); i++) {
                Order o = regular.get(i);
                regularModel.addRow(new Object[]{i + 1, o.getOrderId(), o.getUserId(), o.getItemSummary()});
            }
            lblNextRegular.setText(regular.isEmpty() ? "Next to serve: none (regular queue is empty)"
                    : "Next to serve: " + regular.get(0).getOrderId() + "   |   Waiting: " + regular.size());

            ordersModel.setRowCount(0);
            CustomArrayList<Order> all = service.getRegistry();
            lblFilter.setText(filterId == null ? " " : "Showing only " + filterId);
            for (int i = 0; i < all.size(); i++) {
                Order o = all.get(i);
                if (filterId != null && !filterId.equals(o.getOrderId())) {
                    continue;                                              // an exact Order ID match only
                }
                ordersModel.addRow(new Object[]{o.getOrderId(), o.getUserId(), o.isPriority() ? "Priority" : "Regular",
                        o.isPriority() ? o.getPwdId() : "-", o.getItemSummary(), "PHP " + o.getTotal(), o.getStatus().label()});
            }
            if (keepSelected != null) {
                selectRow(keepSelected);
            }
        }
    }

    static class AccountsPanel extends JPanel implements ActionListener, ListSelectionListener {
        private final LoginService loginService;

        private final JTextField txtId = new JTextField(14);
        private final JPasswordField txtPassword = new JPasswordField(14);
        private final JPasswordField txtConfirm = new JPasswordField(14);
        private final JButton btnApprove = UiStyle.primaryButton("Approve Selected");
        private final JButton btnReject = UiStyle.button("Reject Selected");
        private final JButton btnReset = UiStyle.button("Reset Password");
        private final JLabel lblMessage = new JLabel(" ");
        private final JLabel lblCount = new JLabel(" ");
        private final DefaultTableModel membersModel = new DefaultTableModel(new String[]{"#", "University ID", "Status"}, 0);
        private final JTable membersTable = UiStyle.table(membersModel);

        public AccountsPanel(LoginService loginService) {
            this.loginService = loginService;
            setLayout(new BorderLayout(14, 12));
            setBackground(Color.WHITE);
            setBorder(new EmptyBorder(16, 18, 12, 18));
            add(UiStyle.title("University Member Accounts"), BorderLayout.NORTH);

            // list of registrations (pending first) with Approve / Reject
            JPanel listSide = new JPanel(new BorderLayout(6, 6));
            listSide.setBackground(Color.WHITE);
            listSide.setBorder(UiStyle.titled("Registrations (select one)"));
            membersTable.getColumnModel().getColumn(0).setMaxWidth(50);
            membersTable.getSelectionModel().addListSelectionListener(this);
            listSide.add(new JScrollPane(membersTable), BorderLayout.CENTER);
            JPanel south = new JPanel(new BorderLayout(6, 6));
            south.setOpaque(false);
            lblCount.setFont(UiStyle.PLAIN);
            JPanel buttons = new JPanel(new GridLayout(1, 2, 6, 0));
            buttons.setOpaque(false);
            buttons.add(btnApprove);
            buttons.add(btnReject);
            btnApprove.addActionListener(this);
            btnReject.addActionListener(this);
            south.add(lblCount, BorderLayout.NORTH);
            south.add(buttons, BorderLayout.SOUTH);
            listSide.add(south, BorderLayout.SOUTH);
            add(listSide, BorderLayout.CENTER);

            // reset a forgotten password
            JPanel form = new JPanel(new GridLayout(0, 1, 0, 8));
            form.setBackground(Color.WHITE);
            form.setBorder(BorderFactory.createCompoundBorder(UiStyle.titled("Reset a member's password"),
                    new EmptyBorder(8, 12, 8, 12)));
            txtId.setFont(UiStyle.PLAIN);
            txtId.addKeyListener(new KeyAdapter() {                  // typing check: digits only, max 12
                @Override
                public void keyTyped(KeyEvent e) {
                    char c = e.getKeyChar();
                    if (c == KeyEvent.VK_BACK_SPACE || c == KeyEvent.VK_DELETE) {
                        return;
                    }
                    boolean full = txtId.getText().length() >= InputValidator.MAX_ID_LENGTH;
                    if (!InputValidator.isAllowedIdCharacter(c) || full) {
                        e.consume();
                        Toolkit.getDefaultToolkit().beep();
                    }
                }
            });
            btnReset.addActionListener(this);
            JLabel help = new JLabel("<html>Anyone in the university can register from the log-in screen. A new registration is "
                    + "Pending until you check the person's ID card and press Approve. Reject deletes the request. "
                    + "A pending or unregistered ID cannot log in or order.</html>");
            help.setFont(UiStyle.SMALL);
            help.setForeground(UiStyle.MUTED);
            form.add(help);
            form.add(new JLabel("University ID (select a row or type it)"));
            form.add(txtId);
            form.add(new JLabel("New password (" + InputValidator.MIN_PASSWORD_LENGTH + " to "
                    + InputValidator.MAX_PASSWORD_LENGTH + " characters)"));
            form.add(txtPassword);
            form.add(new JLabel("Confirm new password"));
            form.add(txtConfirm);
            form.add(btnReset);
            JPanel formWrap = new JPanel(new BorderLayout());
            formWrap.setOpaque(false);
            formWrap.setPreferredSize(new Dimension(400, 0));
            formWrap.add(form, BorderLayout.NORTH);
            add(formWrap, BorderLayout.WEST);

            lblMessage.setFont(UiStyle.BOLD);
            add(lblMessage, BorderLayout.SOUTH);
        }

        private String selectedId() {
            int row = membersTable.getSelectedRow();
            return row < 0 ? null : (String) membersModel.getValueAt(row, 1);
        }

        @Override
        public void valueChanged(ListSelectionEvent e) {
            String id = selectedId();
            if (!e.getValueIsAdjusting() && id != null) {
                txtId.setText(id);
            }
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            try {
                if (e.getSource() == btnApprove || e.getSource() == btnReject) {
                    String id = selectedId();
                    if (id == null) {
                        UiStyle.message(lblMessage, "Please select a registration in the table first.", true);
                        return;
                    }
                    if (e.getSource() == btnApprove) {
                        loginService.approve(id);
                        refresh();
                        UiStyle.message(lblMessage, "ID " + id + " is approved and can now log in.", false);
                    } else {
                        loginService.reject(id);
                        refresh();
                        UiStyle.message(lblMessage, "The registration of ID " + id + " was rejected and deleted.", false);
                    }
                } else if (e.getSource() == btnReset) {
                    String saved = loginService.resetMemberPassword(txtId.getText(),
                            new String(txtPassword.getPassword()), new String(txtConfirm.getPassword()));
                    clearForm();
                    UiStyle.message(lblMessage, "The password of ID " + saved + " was changed.", false);
                }
            } catch (IllegalArgumentException | IllegalStateException ex) {
                UiStyle.message(lblMessage, ex.getMessage(), true);
            } catch (SQLException ex) {
                UiStyle.message(lblMessage, "Database error: " + ex.getMessage(), true);
            }
        }

        private void clearForm() {
            txtId.setText("");
            txtPassword.setText("");
            txtConfirm.setText("");
        }

        /** Reloads the registrations from the database, pending first. */
        public void refresh() {
            membersModel.setRowCount(0);
            if (loginService == null || !loginService.isStaff()) {
                lblCount.setText(" ");
                return;
            }
            try {
                CustomArrayList<LoginService.Account> members = loginService.getMembers();
                int pending = 0;
                for (int i = 0; i < members.size(); i++) {
                    LoginService.Account a = members.get(i);
                    membersModel.addRow(new Object[]{i + 1, a.username(), a.approval().label()});
                    if (a.approval() == LoginService.Approval.PENDING) {
                        pending++;
                    }
                }
                lblCount.setText("Waiting for approval: " + pending + "   |   Approved: " + (members.size() - pending));
            } catch (SQLException ex) {
                UiStyle.message(lblMessage, "Database error: " + ex.getMessage(), true);
            }
        }

        public void clearMessage() {
            lblMessage.setText(" ");
            clearForm();
        }
    }
}
