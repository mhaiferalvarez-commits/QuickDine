package canteen;

import canteen.Order.Cart;
import canteen.Order.Status;

/**
 * The order logic. It owns the data structures and keeps them in step:
 *   menu + registry - CustomArrayList (all active orders, in the sequence they were placed)
 *   regularQueue    - CustomQueue     (singly linked list: pending regular orders, FIFO)
 *   priorityQueue   - CustomQueue     (singly linked list: pending PWD orders, FIFO) - separate from the regular queue
 *   index           - HashTable       (Order ID -> Order, separate chaining)
 * Both queues work at the same time. Inside each queue the first order that was submitted is the first one
 * served, whatever the customer's condition.
 * The service validates every input and checks the caller's role (through Session) BEFORE it changes a
 * data structure, so the role restriction does not depend on which window is open.
 * Orders live in memory only; only log-in accounts are stored in the database.
 */
public class OrderService {

    /** Who is logged in. LoginService implements it; a test can supply its own. */
    public interface Session {
        boolean isStaff();
        boolean isCustomer();
        String getCurrentUser();
    }

    /** One food item on the menu. */
    public record MenuItem(String name, int price) {
    }

    /**
     * One line of the queue board that every customer may see: no ID, items or PWD ID of anybody.
     * position is the place inside the order's own queue (0 when the order is no longer waiting).
     */
    public record BoardRow(String orderId, String lane, int position, Status status, boolean mine) {
    }

    public static final int MAX_UNCLAIMED_ORDERS = 3;

    private final Session session;                       // null when the account database could not be opened
    private final CustomArrayList<MenuItem> menu = new CustomArrayList<>();
    private final CustomArrayList<Order> registry = new CustomArrayList<>();
    private final CustomQueue<Order> regularQueue = new CustomQueue<>();
    private final CustomQueue<Order> priorityQueue = new CustomQueue<>();
    private final HashTable<Order> index = new HashTable<>();
    private int orderCounter = 1000;                     // first Order ID is QD-1001; resets when the program restarts

    public OrderService(Session session) {
        this.session = session;
        menu.add(new MenuItem("Chicken Meal", 85));
        menu.add(new MenuItem("Pork Adobo Meal", 80));
        menu.add(new MenuItem("Burger", 55));
        menu.add(new MenuItem("Spaghetti", 60));
        menu.add(new MenuItem("Fried Rice", 45));
        menu.add(new MenuItem("Siomai (4 pcs)", 40));
        menu.add(new MenuItem("Iced Tea", 25));
        menu.add(new MenuItem("Bottled Water", 20));
    }

    // ------------------------------------------------------------------ role checks

    private void requireStaff() {
        if (session == null || !session.isStaff()) {
            throw new IllegalStateException("Only a logged-in staff member can do this.");
        }
    }

    private void requireCustomer() {
        if (session == null || !session.isCustomer()) {
            throw new IllegalStateException("Only a logged-in university member can do this.");
        }
    }

    // ------------------------------------------------------------------ placing and processing

    /**
     * Customer: places the cart as a new order under the logged-in customer's own ID.
     * With a PWD ID the order joins the priority queue, without one it joins the regular queue.
     * Registry add + enqueue + hash table put.
     */
    public Order placeOrder(Cart cart, String pwdId) {
        requireCustomer();
        String userId = session.getCurrentUser();
        if (cart == null || cart.isEmpty()) {
            throw new IllegalArgumentException("The cart is empty. Add at least one item first.");
        }
        String pwd = (pwdId == null || pwdId.trim().isEmpty()) ? null : InputValidator.validatePwdId(pwdId);
        if (countUnclaimed(userId) >= MAX_UNCLAIMED_ORDERS) {
            throw new IllegalStateException("You already have " + MAX_UNCLAIMED_ORDERS
                    + " unclaimed orders. Claim one first before ordering again.");
        }
        orderCounter++;
        Order order = new Order(InputValidator.ORDER_ID_PREFIX + orderCounter, userId, pwd, cart);
        registry.add(order);
        laneOf(order).enqueue(order);
        index.put(order.getOrderId(), order);
        return order;
    }

    /** Staff: dequeues the order at the front of the PRIORITY queue and marks it Preparing. */
    public Order serveNextPriorityOrder() {
        requireStaff();
        return serveFrom(priorityQueue, "priority");
    }

    /** Staff: dequeues the order at the front of the REGULAR queue and marks it Preparing. */
    public Order serveNextRegularOrder() {
        requireStaff();
        return serveFrom(regularQueue, "regular");
    }

    private Order serveFrom(CustomQueue<Order> queue, String laneName) {
        Order order = queue.dequeue();
        if (order == null) {
            throw new IllegalStateException("The " + laneName + " queue is empty. There is no pending order to serve.");
        }
        order.setStatus(Status.PREPARING);
        return order;
    }

    /** Staff: Preparing -> Ready for Pickup. */
    public Order markReady(String orderId) {
        requireStaff();
        Order order = requireOrder(orderId);
        if (order.getStatus() != Status.PREPARING) {
            throw new IllegalStateException("Only a Preparing order can be marked Ready for Pickup.");
        }
        order.setStatus(Status.READY);
        return order;
    }

    /** Staff: Ready for Pickup -> Claimed. */
    public Order markClaimed(String orderId) {
        requireStaff();
        Order order = requireOrder(orderId);
        if (order.getStatus() != Status.READY) {
            throw new IllegalStateException("Only a Ready for Pickup order can be marked Claimed.");
        }
        order.setStatus(Status.CLAIMED);
        return order;
    }

    /** Staff: a Pending order is unlinked from its own queue and becomes Cancelled. */
    public Order cancelOrder(String orderId) {
        requireStaff();
        Order order = requireOrder(orderId);
        if (order.getStatus() != Status.PENDING) {
            throw new IllegalStateException("Only a Pending order can be cancelled.");
        }
        laneOf(order).remove(order);
        order.setStatus(Status.CANCELLED);
        return order;
    }

    /** Staff: removes Claimed and Cancelled orders from the registry and the hash table. Returns how many. */
    public int clearFinishedOrders() {
        requireStaff();
        int removed = 0;
        for (int i = registry.size() - 1; i >= 0; i--) {
            Order order = registry.get(i);
            if (order.isFinished()) {
                registry.removeAt(i);
                index.remove(order.getOrderId());
                removed++;
            }
        }
        return removed;
    }

    private CustomQueue<Order> laneOf(Order order) {
        return order.isPriority() ? priorityQueue : regularQueue;
    }

    // ------------------------------------------------------------------ searching (by Order ID only)

    /** Staff: hash table lookup of any active order. Returns null when no active order has that Order ID. */
    public Order findOrder(String orderId) {
        requireStaff();
        return lookup(orderId);
    }

    /** Customer: hash table lookup, limited to the logged-in customer's own orders (null otherwise). */
    public Order findOrderOfUser(String orderId) {
        requireCustomer();
        Order order = lookup(orderId);
        if (order == null || !order.getUserId().equals(session.getCurrentUser())) {
            return null;
        }
        return order;
    }

    /** Customer: the status board of every active order (own orders are marked mine). Shows no private data. */
    public CustomArrayList<BoardRow> getQueueBoard() {
        requireCustomer();
        CustomArrayList<BoardRow> board = new CustomArrayList<>();
        for (int i = 0; i < registry.size(); i++) {
            board.add(rowOf(registry.get(i)));
        }
        return board;
    }

    /** Customer: hash table lookup of ONE active order's board row, own or not. Null if there is no such order. */
    public BoardRow trackOrder(String orderId) {
        requireCustomer();
        Order order = lookup(orderId);
        return order == null ? null : rowOf(order);
    }

    private BoardRow rowOf(Order order) {
        return new BoardRow(order.getOrderId(), order.getLane(), getQueuePosition(order), order.getStatus(),
                order.getUserId().equals(session.getCurrentUser()));
    }

    private Order lookup(String orderId) {
        return index.get(InputValidator.validateOrderId(orderId));
    }

    private Order requireOrder(String orderId) {
        Order order = lookup(orderId);
        if (order == null) {
            throw new IllegalArgumentException("No active order with Order ID " + orderId.trim().toUpperCase() + ".");
        }
        return order;
    }

    // ------------------------------------------------------------------ information for the screens

    /** Position inside the order's own queue: 1 = next to be served in that queue, 0 = not queued. */
    public int getQueuePosition(Order order) {
        return laneOf(order).indexOf(order) + 1;
    }

    /** Staff: the pending orders of one queue, front first. */
    public CustomArrayList<Order> getPendingOrders(boolean priority) {
        requireStaff();
        return (priority ? priorityQueue : regularQueue).toList();
    }

    /** Staff: every active order in the sequence it was placed. */
    public CustomArrayList<Order> getRegistry() {
        requireStaff();
        return registry;
    }

    /** Customer: all active orders of the logged-in customer. */
    public CustomArrayList<Order> getOrdersOfUser() {
        requireCustomer();
        String userId = session.getCurrentUser();
        CustomArrayList<Order> mine = new CustomArrayList<>();
        for (int i = 0; i < registry.size(); i++) {
            if (registry.get(i).getUserId().equals(userId)) {
                mine.add(registry.get(i));
            }
        }
        return mine;
    }

    private int countUnclaimed(String userId) {
        int count = 0;
        for (int i = 0; i < registry.size(); i++) {
            Order order = registry.get(i);
            if (order.getUserId().equals(userId) && order.isUnclaimed()) {
                count++;
            }
        }
        return count;
    }

    public int countByStatus(Status status) {
        requireStaff();
        int count = 0;
        for (int i = 0; i < registry.size(); i++) {
            if (registry.get(i).getStatus() == status) {
                count++;
            }
        }
        return count;
    }

    public CustomArrayList<MenuItem> getMenu() {
        return menu;
    }
}
