package canteen;

import canteen.LoginService.Role;
import canteen.Order.Cart;
import canteen.OrderService.MenuItem;
import canteen.Order.Item;
import canteen.Order.Status;
import canteen.OrderService.BoardRow;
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
import java.awt.event.KeyListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * The customer window for any university member (student, teacher or employee): Place Order and Track Order only.
 * Place Order lets a PWD customer type a PWD ID to join the priority queue. Track Order shows the status
 * board of every active order (no names, IDs or items of other people), so a customer can see the queue and know
 * when their own order is Ready for Pickup.
 * Closing the window logs the customer out. The service checks the role on every call, so staff
 * functions cannot be reached from this window even by calling the service directly.
 * OrderPanel (Place Order tab) and TrackPanel (Track Order tab) are nested classes of this file.
 */
public class CustomerFrame extends JFrame implements ActionListener {
    private final QuickDine app;
    private final OrderPanel orderPanel;
    private final TrackPanel trackPanel;
    private final JTabbedPane tabs = new JTabbedPane();
    private final JLabel lblMode = new JLabel(" ");
    private final JButton btnLogout = UiStyle.button("Log Out");

    public CustomerFrame(QuickDine app, OrderService service) {
        super("QuickDine - Customer");
        this.app = app;
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setSize(1120, 740);
        setMinimumSize(new Dimension(1000, 680));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        orderPanel = new OrderPanel(service, this);
        trackPanel = new TrackPanel(service);
        tabs.setFont(UiStyle.BOLD);
        tabs.addTab("Place Order", orderPanel);
        tabs.addTab("Track Order", trackPanel);
        tabs.addChangeListener(e -> trackPanel.refresh());   // reload My Orders whenever the tab opens

        btnLogout.addActionListener(this);
        add(UiStyle.header("Customer", lblMode, btnLogout), BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                logout();
            }
        });
    }

    /** Opens the window for one logged-in university member. */
    public void open(String userId, Role role) {
        lblMode.setText("University ID: " + userId);
        orderPanel.startSession(userId);
        trackPanel.startSession(userId);
        tabs.setSelectedIndex(0);
        setVisible(true);
    }

    public void close() {
        orderPanel.startSession(null);
        trackPanel.startSession(null);
        setVisible(false);
    }

    public void logout() {
        app.onLogout();
    }

    public void refreshTrack() {
        trackPanel.refresh();
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        int answer = JOptionPane.showConfirmDialog(this, "Log out of QuickDine?", "Log Out", JOptionPane.YES_NO_OPTION);
        if (answer == JOptionPane.YES_OPTION) {
            logout();
        }
    }

    static class OrderPanel extends JPanel implements ActionListener {
        private final OrderService service;
        private final CustomerFrame frame;
        private final Cart cart = new Cart();
        private String userId;                               // the logged-in member (shown only; the service reads the session)

        // one "Add to Cart" button and one quantity box per menu item (same index as the menu)
        private final CustomArrayList<JButton> addButtons = new CustomArrayList<JButton>();
        private final CustomArrayList<JComboBox<Integer>> quantityBoxes = new CustomArrayList<JComboBox<Integer>>();

        private final DefaultTableModel cartModel = new DefaultTableModel(new String[]{"Item", "Qty", "Price", "Subtotal"}, 0);
        private final JTable cartTable = UiStyle.table(cartModel);
        private final JLabel lblTotal = new JLabel("Total: PHP 0");
        private final JLabel lblOrderingAs = new JLabel(" ");
        private final JLabel lblMessage = new JLabel(" ");
        private final JButton btnRemove = UiStyle.button("Remove Selected");
        private final JButton btnClear = UiStyle.button("Clear Cart");
        private final JButton btnPlace = UiStyle.primaryButton("Place Order");
        private final JCheckBox chkPwd = new JCheckBox("I am a PWD - use the priority queue (PWD ID like 03-5402-013-0000001)");
        private final JTextField txtPwd = new JTextField(16);

        public OrderPanel(OrderService service, CustomerFrame frame) {
            this.service = service;
            this.frame = frame;
            setLayout(new BorderLayout(16, 12));
            setBackground(Color.WHITE);
            setBorder(new EmptyBorder(16, 18, 12, 18));
            add(UiStyle.title("Place Order"), BorderLayout.NORTH);
            add(buildMenuGrid(), BorderLayout.CENTER);
            add(buildCartPanel(), BorderLayout.EAST);
            lblMessage.setFont(UiStyle.BOLD);
            add(lblMessage, BorderLayout.SOUTH);
        }

        private JScrollPane buildMenuGrid() {
            JPanel grid = new JPanel(new GridLayout(0, 2, 12, 12));
            grid.setBackground(Color.WHITE);
            CustomArrayList<MenuItem> menu = service.getMenu();
            for (int i = 0; i < menu.size(); i++) {
                grid.add(buildMenuCard(menu.get(i)));
            }
            JScrollPane scroll = new JScrollPane(grid);
            scroll.setBorder(null);
            return scroll;
        }

        private JPanel buildMenuCard(MenuItem item) {
            JPanel card = UiStyle.card();
            card.setLayout(new BorderLayout(6, 6));
            JLabel name = new JLabel(item.name());
            name.setFont(new Font("SansSerif", Font.BOLD, 16));
            JLabel price = new JLabel("PHP " + item.price());
            price.setFont(UiStyle.BOLD);
            price.setForeground(UiStyle.ACCENT);

            // a drop-down list of 1 to 20: the customer cannot type an invalid quantity
            JComboBox<Integer> quantity = new JComboBox<Integer>();
            for (int q = Item.MIN_QUANTITY; q <= Item.MAX_QUANTITY; q++) {
                quantity.addItem(q);
            }
            JButton add = UiStyle.button("Add to Cart");
            add.addActionListener(this);
            addButtons.add(add);
            quantityBoxes.add(quantity);

            JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            bottom.setOpaque(false);
            bottom.add(new JLabel("Qty:"));
            bottom.add(quantity);
            bottom.add(add);
            JPanel text = new JPanel(new GridLayout(2, 1));
            text.setOpaque(false);
            text.add(name);
            text.add(price);
            card.add(text, BorderLayout.CENTER);
            card.add(bottom, BorderLayout.SOUTH);
            return card;
        }

        private JPanel buildCartPanel() {
            JPanel panel = new JPanel(new BorderLayout(8, 8));
            panel.setBackground(Color.WHITE);
            panel.setBorder(UiStyle.titled("Cart"));
            panel.setPreferredSize(new Dimension(410, 0));
            panel.add(new JScrollPane(cartTable), BorderLayout.CENTER);

            btnRemove.addActionListener(this);
            btnClear.addActionListener(this);
            btnPlace.addActionListener(this);
            lblTotal.setFont(new Font("SansSerif", Font.BOLD, 18));
            lblTotal.setForeground(UiStyle.NAVY);
            lblOrderingAs.setFont(UiStyle.BOLD);

            JPanel cartButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            cartButtons.setOpaque(false);
            cartButtons.add(btnRemove);
            cartButtons.add(btnClear);
            chkPwd.setOpaque(false);
            chkPwd.setFont(UiStyle.BOLD);
            chkPwd.addActionListener(this);
            txtPwd.setFont(UiStyle.PLAIN);
            txtPwd.setEnabled(false);
            txtPwd.addKeyListener(new KeyAdapter() {                  // typing check: letters, digits and hyphen only
                @Override
                public void keyTyped(KeyEvent e) {
                    char c = e.getKeyChar();
                    if (c == KeyEvent.VK_BACK_SPACE || c == KeyEvent.VK_DELETE || c == KeyEvent.VK_ENTER) {
                        return;
                    }
                    boolean full = txtPwd.getText().length() >= InputValidator.MAX_PWD_ID_LENGTH;
                    if (!InputValidator.isAllowedPwdIdCharacter(c) || full) {
                        e.consume();
                        Toolkit.getDefaultToolkit().beep();
                    } else {
                        e.setKeyChar(Character.toUpperCase(c));
                    }
                }
            });
            JPanel pwdRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            pwdRow.setOpaque(false);
            pwdRow.add(new JLabel("PWD ID:"));
            txtPwd.setToolTipText("Format RR-PPMM-BBB-NNNNNNN, for example 03-5402-013-0000001");
            pwdRow.add(txtPwd);
            JPanel south = new JPanel(new GridLayout(0, 1, 0, 6));
            south.setOpaque(false);
            south.add(cartButtons);
            south.add(lblTotal);
            south.add(lblOrderingAs);
            south.add(chkPwd);
            south.add(pwdRow);
            south.add(btnPlace);
            panel.add(south, BorderLayout.SOUTH);
            return panel;
        }

        /** Called at log-in (with the ID) and at log-out (null): empties the cart and the message. */
        public void startSession(String userId) {
            this.userId = userId;
            cart.clear();
            refreshCart();
            lblMessage.setText(" ");
            lblOrderingAs.setText(userId == null ? " " : "Ordering as ID " + userId);
            resetPwd();
        }

        private void resetPwd() {
            chkPwd.setSelected(false);
            txtPwd.setText("");
            txtPwd.setEnabled(false);
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            Object source = e.getSource();
            if (source == btnRemove) {
                removeSelected();
            } else if (source == btnClear) {
                clearCart();
            } else if (source == btnPlace) {
                placeOrder();
            } else if (source == chkPwd) {
                txtPwd.setEnabled(chkPwd.isSelected());
                if (chkPwd.isSelected()) {
                    txtPwd.requestFocusInWindow();
                } else {
                    txtPwd.setText("");
                }
            } else {
                for (int i = 0; i < addButtons.size(); i++) {     // one of the "Add to Cart" buttons: find which
                    if (source == addButtons.get(i)) {
                        addToCart(i);
                    }
                }
            }
        }

        private void addToCart(int menuIndex) {
            MenuItem item = service.getMenu().get(menuIndex);
            JComboBox<Integer> box = quantityBoxes.get(menuIndex);
            int quantity = (Integer) box.getSelectedItem();
            try {
                cart.addItem(item, quantity);
                box.setSelectedIndex(0);
                refreshCart();
                UiStyle.message(lblMessage, "Added " + quantity + " x " + item.name() + " to the cart.", false);
            } catch (IllegalArgumentException ex) {
                UiStyle.message(lblMessage, ex.getMessage(), true);
            }
        }

        private void removeSelected() {
            try {
                cart.removeItem(cartTable.getSelectedRow());      // -1 when nothing is selected
                refreshCart();
                UiStyle.message(lblMessage, "Item removed from the cart.", false);
            } catch (IllegalArgumentException ex) {
                UiStyle.message(lblMessage, ex.getMessage(), true);
            }
        }

        private void clearCart() {
            if (cart.isEmpty()) {
                UiStyle.message(lblMessage, "The cart is already empty.", true);
                return;
            }
            cart.clear();
            refreshCart();
            UiStyle.message(lblMessage, "Cart cleared.", false);
        }

        private void placeOrder() {
            try {
                if (userId == null) {
                    throw new IllegalStateException("Please log in first.");
                }
                if (cart.isEmpty()) {
                    throw new IllegalArgumentException("The cart is empty. Add at least one item first.");
                }
                String pwdId = chkPwd.isSelected() ? InputValidator.validatePwdId(txtPwd.getText()) : null;
                int answer = JOptionPane.showConfirmDialog(this,
                        "ID:  " + userId + "\nQueue:  " + (pwdId == null ? "Regular" : "Priority (PWD ID " + pwdId + ")")
                                + "\nItems:  " + cartSummary() + "\nTotal:  PHP " + cart.getTotal()
                                + "\n\nPlace this order?", "Review Order", JOptionPane.YES_NO_OPTION);
                if (answer != JOptionPane.YES_OPTION) {
                    UiStyle.message(lblMessage, "Order not placed. You can still change the cart.", false);
                    return;
                }
                // registry add + enqueue into the right queue + hash table put all happen inside OrderService
                Order order = service.placeOrder(cart, pwdId);
                int position = service.getQueuePosition(order);
                cart.clear();
                refreshCart();
                resetPwd();
                frame.refreshTrack();
                UiStyle.message(lblMessage, "Order " + order.getOrderId() + " placed. Follow it on the Track Order tab.", false);

                String[] options = {"Log Out", "Stay Logged In"};
                int choice = JOptionPane.showOptionDialog(this,
                        "Order ID:  " + order.getOrderId() + "\nItems:  " + order.getItemSummary()
                                + "\nTotal:  PHP " + order.getTotal() + "\nQueue:  " + order.getLane() + "\nQueue position:  " + position
                                + "\n\nClaim your food when the status is Ready for Pickup.\n"
                                + "This computer is shared. Log out now?",
                        "Order Placed", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE,
                        null, options, options[0]);
                if (choice != 1) {                                // "Log Out", or the dialog was closed
                    frame.logout();
                }
            } catch (IllegalArgumentException | IllegalStateException ex) {
                UiStyle.message(lblMessage, ex.getMessage(), true);
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Cannot place order", JOptionPane.WARNING_MESSAGE);
            }
        }

        private String cartSummary() {
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < cart.size(); i++) {
                if (i > 0) {
                    text.append(", ");
                }
                text.append(cart.get(i).itemName()).append(" x").append(cart.get(i).quantity());
            }
            return text.toString();
        }

        private void refreshCart() {
            cartModel.setRowCount(0);
            for (int i = 0; i < cart.size(); i++) {
                Item line = cart.get(i);
                cartModel.addRow(new Object[]{line.itemName(), line.quantity(), line.unitPrice(), line.lineTotal()});
            }
            lblTotal.setText("Total: PHP " + cart.getTotal());
        }
    }

    static class TrackPanel extends JPanel implements ActionListener, KeyListener, ListSelectionListener {
        private final OrderService service;
        private String userId;
        private String shownId;                                    // Order ID on show in the status card, or null
        private boolean updating;                                  // true while the board is reloaded by the program

        private final JTextField txtOrderId = new JTextField(12);
        private final JButton btnTrack = UiStyle.primaryButton("Track Order");
        private final JButton btnRefresh = UiStyle.button("Refresh");
        private final JLabel lblMessage = new JLabel(" ");
        private final JLabel lblOrderId = new JLabel("-");
        private final JLabel lblStatus = new JLabel("-");
        private final JLabel lblLane = new JLabel("-");
        private final JLabel lblQueue = new JLabel("-");
        private final JLabel lblTotal = new JLabel("-");
        private final JLabel lblNotice = new JLabel(" ");
        private final JScrollPane itemsScroll;
        private final DefaultTableModel itemsModel = new DefaultTableModel(new String[]{"Item", "Qty", "Price", "Subtotal"}, 0);
        private final DefaultTableModel boardModel = new DefaultTableModel(
                new String[]{"Order ID", "Queue", "Position", "Status", "Yours"}, 0);
        private final JTable boardTable = UiStyle.table(boardModel);

        public TrackPanel(OrderService service) {
            this.service = service;
            setLayout(new BorderLayout(12, 12));
            setBackground(Color.WHITE);
            setBorder(new EmptyBorder(16, 18, 12, 18));

            JPanel north = new JPanel(new BorderLayout(0, 10));
            north.setOpaque(false);
            north.add(UiStyle.title("Track Order"), BorderLayout.NORTH);
            north.add(buildSearchRow(), BorderLayout.CENTER);
            add(north, BorderLayout.NORTH);

            itemsScroll = new JScrollPane(UiStyle.table(itemsModel));
            itemsScroll.setBorder(UiStyle.titled("Items"));
            JPanel top = new JPanel(new GridLayout(1, 2, 12, 0));
            top.setOpaque(false);
            top.setPreferredSize(new Dimension(0, 250));
            top.add(buildStatusCard());
            top.add(itemsScroll);

            boardTable.getSelectionModel().addListSelectionListener(this);
            boardTable.getColumnModel().getColumn(2).setMaxWidth(90);
            boardTable.getColumnModel().getColumn(4).setMaxWidth(80);
            JScrollPane boardScroll = new JScrollPane(boardTable);
            boardScroll.setBorder(UiStyle.titled("All Orders in the Queue (click one to see its status)"));

            JPanel center = new JPanel(new BorderLayout(0, 12));
            center.setOpaque(false);
            center.add(top, BorderLayout.NORTH);
            center.add(boardScroll, BorderLayout.CENTER);
            add(center, BorderLayout.CENTER);

            lblMessage.setFont(UiStyle.BOLD);
            add(lblMessage, BorderLayout.SOUTH);

            // the status of an order changes when staff update it, so the board reloads every 3 seconds
            new Timer(3000, e -> {
                if (userId != null && isShowing()) {
                    refresh();
                }
            }).start();
        }

        private JPanel buildSearchRow() {
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            row.setOpaque(false);
            JLabel label = new JLabel("Order ID:");
            label.setFont(UiStyle.BOLD);
            txtOrderId.setFont(UiStyle.PLAIN);
            txtOrderId.addKeyListener(this);
            txtOrderId.addActionListener(this);                   // Enter also tracks
            btnTrack.addActionListener(this);
            btnRefresh.addActionListener(this);
            JLabel hint = new JLabel("   Type your Order ID (for example 1003 or QD-1003), or click an order below.");
            hint.setForeground(UiStyle.MUTED);
            hint.setFont(UiStyle.SMALL);
            row.add(label);
            row.add(txtOrderId);
            row.add(btnTrack);
            row.add(btnRefresh);
            row.add(hint);
            return row;
        }

        private JPanel buildStatusCard() {
            JPanel details = new JPanel(new GridLayout(5, 2, 8, 8));
            details.setOpaque(false);
            addDetail(details, "Order ID:", lblOrderId);
            addDetail(details, "Status:", lblStatus);
            addDetail(details, "Queue:", lblLane);
            addDetail(details, "Queue Position:", lblQueue);
            addDetail(details, "Total:", lblTotal);
            lblStatus.setFont(new Font("SansSerif", Font.BOLD, 18));
            lblNotice.setFont(UiStyle.BOLD);

            JPanel card = new JPanel(new BorderLayout(0, 8));
            card.setBackground(Color.WHITE);
            card.setBorder(BorderFactory.createCompoundBorder(UiStyle.titled("Order Status"), new EmptyBorder(4, 10, 8, 10)));
            card.add(details, BorderLayout.CENTER);
            card.add(lblNotice, BorderLayout.SOUTH);
            return card;
        }

        private void addDetail(JPanel panel, String caption, JLabel value) {
            JLabel c = new JLabel(caption);
            c.setFont(UiStyle.BOLD);
            value.setFont(UiStyle.PLAIN);
            panel.add(c);
            panel.add(value);
        }

        /** Called at log-in (with the ID) and log-out (null): clears everything. */
        public void startSession(String userId) {
            this.userId = userId;
            this.shownId = null;
            txtOrderId.setText("");
            lblMessage.setText(" ");
            showNothing();
            refresh();
        }

        /** Track Order button, Refresh button or Enter key. */
        @Override
        public void actionPerformed(ActionEvent e) {
            if (userId == null) {
                return;
            }
            if (e.getSource() == btnRefresh) {
                refresh();
                UiStyle.message(lblMessage, "The queue was reloaded.", false);
                return;
            }
            try {
                BoardRow row = service.trackOrder(txtOrderId.getText());   // hash table lookup of any active order
                if (row == null) {
                    shownId = null;
                    showNothing();
                    boardTable.clearSelection();
                    UiStyle.message(lblMessage, "No active order with that Order ID. It may already be claimed, cancelled or cleared.", true);
                } else {
                    shownId = row.orderId();
                    txtOrderId.setText(row.orderId());
                    show(row);
                    selectInBoard(row.orderId());
                    UiStyle.message(lblMessage, row.orderId() + " is " + row.status().label() + ".", false);
                }
            } catch (IllegalArgumentException ex) {
                shownId = null;
                showNothing();
                boardTable.clearSelection();
                UiStyle.message(lblMessage, ex.getMessage(), true);
            }
        }

        /** Clicking a row of the board shows that order's status. */
        @Override
        public void valueChanged(ListSelectionEvent e) {
            int row = boardTable.getSelectedRow();
            if (updating || e.getValueIsAdjusting() || row < 0) {
                return;
            }
            BoardRow board = service.trackOrder((String) boardModel.getValueAt(row, 0));
            if (board != null) {
                shownId = board.orderId();
                txtOrderId.setText(board.orderId());
                show(board);
                lblMessage.setText(" ");
            }
        }

        /** Reloads the whole queue board and the order on show. */
        public void refresh() {
            updating = true;
            boardModel.setRowCount(0);
            if (userId != null) {
                CustomArrayList<BoardRow> board = service.getQueueBoard();
                for (int i = 0; i < board.size(); i++) {
                    BoardRow r = board.get(i);
                    boardModel.addRow(new Object[]{r.orderId(), r.lane(), r.position() > 0 ? String.valueOf(r.position()) : "-",
                            r.status().label(), r.mine() ? "Yours" : ""});
                }
            }
            updating = false;
            if (userId != null && shownId != null) {
                BoardRow row = service.trackOrder(shownId);
                if (row == null) {
                    shownId = null;
                    showNothing();
                } else {
                    show(row);
                    selectInBoard(shownId);
                }
            }
        }

        private void selectInBoard(String orderId) {
            updating = true;
            for (int r = 0; r < boardModel.getRowCount(); r++) {
                if (orderId.equals(boardModel.getValueAt(r, 0))) {
                    boardTable.setRowSelectionInterval(r, r);
                    boardTable.scrollRectToVisible(boardTable.getCellRect(r, 0, true));
                    break;
                }
            }
            updating = false;
        }

        /** Status card for any order. Items and total appear only when the order belongs to this customer. */
        private void show(BoardRow row) {
            lblOrderId.setText(row.orderId() + (row.mine() ? "  (yours)" : ""));
            lblStatus.setText(row.status().label());
            lblStatus.setForeground(UiStyle.statusColor(row.status()));
            lblLane.setText(row.lane());
            lblQueue.setText(row.position() > 0 ? row.position() + " (" + (row.position() - 1) + " order(s) ahead in this queue)"
                    : "Not waiting in a queue");
            lblNotice.setText("<html>" + noticeFor(row) + "</html>");
            lblNotice.setForeground(row.status() == Status.READY && row.mine() ? new Color(0, 110, 40) : Color.BLACK);
            itemsModel.setRowCount(0);
            Order own = row.mine() ? service.findOrderOfUser(row.orderId()) : null;
            if (own == null) {
                lblTotal.setText("(private)");
                itemsScroll.setBorder(UiStyle.titled("Items (only the owner can see them)"));
                return;
            }
            lblTotal.setText("PHP " + own.getTotal());
            itemsScroll.setBorder(UiStyle.titled("Items"));
            for (int i = 0; i < own.getItems().size(); i++) {
                Item line = own.getItems().get(i);
                itemsModel.addRow(new Object[]{line.itemName(), line.quantity(), line.unitPrice(), line.lineTotal()});
            }
        }

        private static String noticeFor(BoardRow row) {
            String who = row.mine() ? "Your order" : "This order";
            switch (row.status()) {
                case PENDING:
                    return who + " is waiting in the " + row.lane() + " queue. It is not being prepared yet.";
                case PREPARING:
                    return who + " is being prepared. Please wait.";
                case READY:
                    return row.mine() ? "Your order is READY FOR PICKUP. Please go to the counter and show your ID."
                            : "This order is ready for pickup.";
                case CLAIMED:
                    return who + " was already claimed.";
                default:
                    return who + " was cancelled.";
            }
        }

        private void showNothing() {
            JLabel[] labels = {lblOrderId, lblTotal, lblQueue, lblStatus, lblLane};
            for (int i = 0; i < labels.length; i++) {
                labels[i].setText("-");
                labels[i].setForeground(Color.BLACK);
            }
            lblNotice.setText(" ");
            itemsModel.setRowCount(0);
            itemsScroll.setBorder(UiStyle.titled("Items"));
        }

        // ------------------------------------------------------------------ typing check for the Order ID field

        @Override
        public void keyTyped(KeyEvent e) {
            char c = e.getKeyChar();
            if (c == KeyEvent.VK_BACK_SPACE || c == KeyEvent.VK_DELETE || c == KeyEvent.VK_ENTER) {
                return;
            }
            boolean full = txtOrderId.getText().length() >= InputValidator.MAX_ORDER_ID_LENGTH;
            if (!InputValidator.isAllowedOrderIdCharacter(c) || full) {
                e.consume();
                Toolkit.getDefaultToolkit().beep();
            } else {
                e.setKeyChar(Character.toUpperCase(c));           // q becomes Q, d becomes D
            }
        }

        @Override
        public void keyPressed(KeyEvent e) {
        }

        @Override
        public void keyReleased(KeyEvent e) {
        }
    }
}
