package application;

import static application.DBConnection.*;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;

final class OrderService {
  static final List<String> STATUSES =
      List.of("Pending", "Preparing", "Ready", "Completed", "Cancelled");
  static final List<String> METHODS = List.of("Cash", "Visa");

  record Customer(int id, String name, String phone, String location) {
    @Override
    public String toString() {
      return "#" + id + "  " + name + "  ·  " + phone;
    }
  }

  record Meal(int id, String name, String size, BigDecimal price) {
    @Override
    public String toString() {
      return name + "  ·  " + size + "  ·  " + price;
    }
  }

  /** A positive lineId identifies the original sale snapshot when editing an order. */
  record Line(int lineId, Meal meal, int quantity, String notes) {
    Line {
      if (meal == null) throw new IllegalArgumentException("Choose a meal.");
      Checks.positive(quantity, "Quantity", 9999);
      notes = Checks.text(notes, "Instructions", 300, false);
    }

    BigDecimal subtotal() {
      return meal.price().multiply(BigDecimal.valueOf(quantity));
    }
  }

  record Ticket(
      int id,
      int revision,
      int customer,
      LocalDate date,
      String status,
      String method,
      BigDecimal paid,
      List<Line> lines) {
    Ticket {
      lines = List.copyOf(lines);
    }

    BigDecimal total() {
      return sum(lines);
    }
  }

  record Summary(
      int id,
      int revision,
      LocalDate date,
      String customer,
      String status,
      String method,
      BigDecimal total,
      BigDecimal paid,
      String delivery) {}

  record Options(List<Customer> customers, List<Meal> meals, List<Summary> history) {}

  static BigDecimal sum(List<Line> lines) {
    return lines.stream().map(Line::subtotal).reduce(new BigDecimal("0.00"), BigDecimal::add);
  }

  static String balance(BigDecimal total, BigDecimal paid) {
    BigDecimal delta = total.subtract(paid);
    if (delta.signum() < 0) return "Change  " + delta.abs().toPlainString();
    return delta.signum() == 0 ? "Paid in full" : "Due  " + delta.toPlainString();
  }

  private final DBConnection db;
  private final Accounts.User user;

  OrderService(DBConnection db, Accounts.User user) {
    this.db = db;
    this.user = Objects.requireNonNull(user);
  }

  Options options() throws SQLException {
    return db.tx(
        c -> {
          List<Customer> customers = new ArrayList<>();
          List<Meal> meals = new ArrayList<>();
          List<Summary> history = new ArrayList<>();
          try (Statement st = c.createStatement()) {
            try (ResultSet rs =
                st.executeQuery(
                    "SELECT id,customer_name,phone,location FROM customer ORDER BY id DESC")) {
              while (rs.next())
                customers.add(
                    new Customer(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4)));
            }
            try (ResultSet rs =
                st.executeQuery(
                    "SELECT id,meal_name,meal_size,meal_price FROM meal ORDER BY"
                        + " meal_name,meal_size")) {
              while (rs.next())
                meals.add(
                    new Meal(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4)));
            }
            try (ResultSet rs =
                st.executeQuery(
                    """
                    SELECT o.id,o.revision,o.order_date,c.customer_name,c.id,o.order_status,
                           o.payment_method,o.total_price,o.amount_paid,d.deliver_status
                    FROM orders o JOIN customer c ON c.id=o.customer_id
                    LEFT JOIN delivery d ON d.order_id=o.id ORDER BY o.id DESC""")) {
              while (rs.next())
                history.add(
                    new Summary(
                        rs.getInt(1),
                        rs.getInt(2),
                        rs.getDate(3).toLocalDate(),
                        "#" + rs.getInt(5) + "  " + rs.getString(4),
                        rs.getString(6),
                        rs.getString(7),
                        rs.getBigDecimal(8),
                        rs.getBigDecimal(9),
                        Objects.toString(rs.getString(10), "—")));
            }
          }
          return new Options(customers, meals, history);
        });
  }

  Ticket load(int id) throws SQLException {
    return db.tx(
        c -> {
          try (PreparedStatement st =
                  bind(c.prepareStatement("SELECT * FROM orders WHERE id=?"), id);
              ResultSet rs = st.executeQuery()) {
            if (!rs.next())
              throw new IllegalArgumentException("Order no longer exists. Refresh history.");
            return new Ticket(
                id,
                rs.getInt("revision"),
                rs.getInt("customer_id"),
                rs.getDate("order_date").toLocalDate(),
                rs.getString("order_status"),
                rs.getString("payment_method"),
                rs.getBigDecimal("amount_paid"),
                lines(c, id));
          }
        });
  }

  private static List<Line> lines(Connection c, int id) throws SQLException {
    List<Line> lines = new ArrayList<>();
    try (PreparedStatement st =
            bind(c.prepareStatement("SELECT * FROM order_meal WHERE order_id=? ORDER BY id"), id);
        ResultSet rs = st.executeQuery()) {
      while (rs.next()) {
        Meal meal =
            new Meal(
                rs.getInt("meal_id"),
                rs.getString("meal_name"),
                rs.getString("meal_size"),
                rs.getBigDecimal("price_per_unit"));
        lines.add(
            new Line(
                rs.getInt("id"),
                meal,
                rs.getInt("quantity"),
                rs.getString("special_instructions")));
      }
    }
    return lines;
  }

  int save(Ticket ticket) throws SQLException {
    Checks.positive(ticket.customer(), "Customer", Integer.MAX_VALUE);
    Checks.date(ticket.date(), "Order date");
    if (ticket.lines().isEmpty()) throw new IllegalArgumentException("Add at least one meal.");
    if (!STATUSES.contains(ticket.status()) || !METHODS.contains(ticket.method()))
      throw new IllegalArgumentException("Select the order status and payment method.");
    BigDecimal total = Checks.money(ticket.total(), "Total", false);
    BigDecimal paid = Checks.money(ticket.paid(), "Payment", true);
    if (ticket.method().equals("Visa") && paid.compareTo(total) > 0)
      throw new IllegalArgumentException("Card payment cannot exceed the total.");

    return db.tx(
        c -> {
          int id = ticket.id();
          Map<Integer, Meal> original = new HashMap<>();
          if (id == 0) {
            id =
                insert(
                    c,
                    """
INSERT INTO orders(customer_id,order_date,order_status,payment_method,amount_paid,total_price)
VALUES(?,?,?,?,?,?)""",
                    ticket.customer(),
                    ticket.date(),
                    ticket.status(),
                    ticket.method(),
                    paid,
                    total);
          } else {
            lockOrder(c, ticket);
            for (Line line : lines(c, id)) original.put(line.lineId(), line.meal());
            checkVersion(
                update(
                    c,
                    """
UPDATE orders SET customer_id=?,order_date=?,order_status=?,payment_method=?,amount_paid=?,
total_price=?,revision=revision+1 WHERE id=? AND revision=?""",
                    ticket.customer(),
                    ticket.date(),
                    ticket.status(),
                    ticket.method(),
                    paid,
                    total,
                    id,
                    ticket.revision()));
            update(c, "DELETE FROM order_meal WHERE order_id=?", id);
          }
          for (Line line : ticket.lines()) {
            Meal meal = line.meal();
            if (line.lineId() == 0) verifyPrice(c, meal);
            else if (!meal.equals(original.remove(line.lineId())))
              throw new IllegalArgumentException("The saved meal changed. Reopen the order.");
            update(
                c,
                """
INSERT INTO order_meal(order_id,meal_id,meal_name,meal_size,quantity,price_per_unit,special_instructions)
VALUES(?,?,?,?,?,?,?)""",
                id,
                meal.id(),
                meal.name(),
                meal.size(),
                line.quantity(),
                meal.price(),
                line.notes());
          }
          return id;
        });
  }

  // Lock the order first, as in Catalog.validateDelivery, so assignment and editing cannot race.
  private static void lockOrder(Connection c, Ticket t) throws SQLException {
    try (PreparedStatement st =
            bind(
                c.prepareStatement("SELECT customer_id,revision FROM orders WHERE id=? FOR UPDATE"),
                t.id());
        ResultSet rs = st.executeQuery()) {
      checkVersion(rs.next() && rs.getInt(2) == t.revision() ? 1 : 0);
      int customer = rs.getInt(1);
      try (PreparedStatement d =
              bind(
                  c.prepareStatement(
                      "SELECT deliver_date FROM delivery WHERE order_id=? FOR UPDATE"),
                  t.id());
          ResultSet delivery = d.executeQuery()) {
        if (delivery.next()
            && (customer != t.customer()
                || t.status().equals("Cancelled")
                || t.date().isAfter(delivery.getDate(1).toLocalDate())))
          throw new IllegalArgumentException(
              "Resolve the linked delivery before changing customer, date or cancelling.");
      }
    }
  }

  private static void verifyPrice(Connection c, Meal meal) throws SQLException {
    try (PreparedStatement st =
            bind(
                c.prepareStatement(
                    "SELECT meal_name,meal_size,meal_price FROM meal WHERE id=? FOR UPDATE"),
                meal.id());
        ResultSet rs = st.executeQuery()) {
      if (!rs.next()
          || !meal.name().equals(rs.getString(1))
          || !meal.size().equals(rs.getString(2))
          || meal.price().compareTo(rs.getBigDecimal(3)) != 0)
        throw new IllegalArgumentException(
            "Menu changed. Refresh, remove the outdated line and add the meal again.");
    }
  }

  void delete(int id, int revision) throws SQLException {
    user.requireAdmin();
    db.tx(
        c -> {
          checkVersion(update(c, "DELETE FROM orders WHERE id=? AND revision=?", id, revision));
          return null;
        });
  }
}
