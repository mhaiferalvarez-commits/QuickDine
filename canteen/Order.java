package canteen;

import java.time.LocalDateTime;

/**
 * A customer's request for food: Order ID, customer ID, items, total, status, lane and time placed.
 * This file also holds the small types that belong to an order: Status, Item and Cart.
 * Lane: an order with a PWD ID goes to the priority lane, every other order goes to the regular lane.
 * @author Mhaifer Faith F. Alvarez, Dondon B. Sarad, James Chafferson T. Enoc
 * Group: Max Sarap x Dragon Slayer
 */
public class Order {

    /** The five order statuses. */
    public enum Status {
        PENDING("Pending"),
        PREPARING("Preparing"),
        READY("Ready for Pickup"),
        CLAIMED("Claimed"),
        CANCELLED("Cancelled");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** One line of a cart or order: an item, its quantity and its price. */
    public record Item(String itemName, int quantity, int unitPrice) {
        public static final int MIN_QUANTITY = 1;
        public static final int MAX_QUANTITY = 20;

        public Item {
            if (quantity < MIN_QUANTITY || quantity > MAX_QUANTITY) {
                throw new IllegalArgumentException("Quantity must be from " + MIN_QUANTITY + " to " + MAX_QUANTITY + ".");
            }
        }

        public int lineTotal() {
            return quantity * unitPrice;
        }
    }

    /** The temporary list of items a customer picks before placing the order. */
    public static class Cart {
        private final CustomArrayList<Item> lines = new CustomArrayList<>();

        /** Adds the item; adding the same item again adds to its quantity. */
        public void addItem(OrderService.MenuItem item, int quantity) {
            for (int i = 0; i < lines.size(); i++) {
                Item line = lines.get(i);
                if (line.itemName().equals(item.name())) {
                    lines.set(i, new Item(item.name(), line.quantity() + quantity, item.price()));
                    return;
                }
            }
            lines.add(new Item(item.name(), quantity, item.price()));
        }

        public void removeItem(int index) {
            if (index < 0 || index >= lines.size()) {
                throw new IllegalArgumentException("Select an item in the cart first.");
            }
            lines.removeAt(index);
        }

        public void clear() { lines.clear(); }
        public boolean isEmpty() { return lines.isEmpty(); }
        public int size() { return lines.size(); }
        public Item get(int index) { return lines.get(index); }

        public int getTotal() {
            int total = 0;
            for (int i = 0; i < lines.size(); i++) {
                total += lines.get(i).lineTotal();
            }
            return total;
        }
    }

    private final String orderId;
    private final String userId;                         // university ID, stored as text
    private final String pwdId;                          // PWD ID entered at ordering, or null for the regular lane
    private final CustomArrayList<Item> items = new CustomArrayList<>();
    private final int total;
    private final LocalDateTime placedAt = LocalDateTime.now();
    private Status status = Status.PENDING;

    public Order(String orderId, String userId, String pwdId, Cart cart) {
        this.orderId = orderId;
        this.userId = userId;
        this.pwdId = pwdId;
        for (int i = 0; i < cart.size(); i++) {
            items.add(cart.get(i));                      // copy, so clearing the cart does not change the order
        }
        this.total = cart.getTotal();
    }

    public String getOrderId() { return orderId; }
    public String getUserId() { return userId; }
    public String getPwdId() { return pwdId; }
    public boolean isPriority() { return pwdId != null; }
    public String getLane() { return isPriority() ? "Priority (PWD)" : "Regular"; }
    public CustomArrayList<Item> getItems() { return items; }
    public int getTotal() { return total; }
    public LocalDateTime getPlacedAt() { return placedAt; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    /** For example "Chicken Meal x2, Burger x1". */
    public String getItemSummary() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                text.append(", ");
            }
            text.append(items.get(i).itemName()).append(" x").append(items.get(i).quantity());
        }
        return text.toString();
    }

    public boolean isUnclaimed() {
        return status == Status.PENDING || status == Status.PREPARING || status == Status.READY;
    }

    public boolean isFinished() {
        return status == Status.CLAIMED || status == Status.CANCELLED;
    }

    @Override
    public String toString() {
        return orderId + " [" + userId + "] " + getItemSummary() + " - " + status.label();
    }
}
