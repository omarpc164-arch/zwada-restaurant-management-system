package application;

import static application.DBConnection.*;
import static application.Directory.*;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;

final class Catalog {
  static final int MAX_PHOTO = 2 * 1024 * 1024;

  record Row(int id, int revision, List<Object> data, int workers) {}

  record Choice(int id, String description) {
    @Override
    public String toString() {
      return "#" + id + "  " + description;
    }
  }

  record Page(List<Row> rows, Map<Lookup, Map<Integer, Choice>> references) {
    String display(Field field, Object value) {
      return field.lookup() == null
          ? value.toString()
          : references.get(field.lookup()).get(value).toString();
    }
  }

  private final DBConnection db;
  private final Accounts.User user;

  Catalog(DBConnection db, Accounts.User user) {
    this.db = db;
    this.user = Objects.requireNonNull(user);
  }

  private void authorize(Directory d) {
    if (d.adminOnly()) user.requireAdmin();
  }

  Page load(Directory d) throws SQLException {
    authorize(d);
    return db.tx(
        c -> {
          String count =
              d == SECTIONS
                  ? ",(SELECT COUNT(*) FROM employee e WHERE e.section_id=t.id) AS workers"
                  : "";
          String sql =
              "SELECT id,revision,"
                  + d.columns("")
                  + count
                  + " FROM "
                  + d.table
                  + " t ORDER BY id DESC";
          List<Row> rows = new ArrayList<>();
          try (Statement st = c.createStatement();
              ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
              List<Object> data = new ArrayList<>();
              for (Field f : d.fields)
                data.add(
                    switch (f.kind()) {
                      case DATE -> rs.getDate(f.column()).toLocalDate();
                      case PRICE, SALARY -> rs.getBigDecimal(f.column());
                      case NUMBER, REF -> rs.getInt(f.column());
                      default -> rs.getString(f.column());
                    });
              rows.add(
                  new Row(
                      rs.getInt("id"),
                      rs.getInt("revision"),
                      List.copyOf(data),
                      d == SECTIONS ? rs.getInt("workers") : 0));
            }
          }
          Map<Lookup, Map<Integer, Choice>> refs = new EnumMap<>(Lookup.class);
          for (Field f : d.fields)
            if (f.lookup() != null) {
              Map<Integer, Choice> options = new LinkedHashMap<>();
              try (Statement st = c.createStatement();
                  ResultSet rs = st.executeQuery(f.lookup().sql + " ORDER BY 1 DESC")) {
                while (rs.next()) {
                  int id = rs.getInt(1);
                  String label = rs.getString(2);
                  if (rs.getMetaData().getColumnCount() > 2) label += " " + rs.getString(3);
                  options.put(id, new Choice(id, label));
                }
              }
              refs.put(f.lookup(), options);
            }
          return new Page(rows, refs);
        });
  }

  void sampleMenu() throws SQLException {
    user.requireAdmin();
    db.tx(
        c -> {
          try (Statement st = c.createStatement();
              ResultSet lock = st.executeQuery("SELECT id FROM zwada_meta WHERE id=1 FOR UPDATE")) {
            if (!lock.next()) throw new SQLException("Missing configuration.");
          }
          try (Statement st = c.createStatement();
              ResultSet rs = st.executeQuery("SELECT id FROM meal LIMIT 1")) {
            if (rs.next())
              throw new IllegalArgumentException("A menu already exists. Refresh to see it.");
          }
          String sql = "INSERT INTO meal(meal_name,meal_size,meal_price,meal_type) VALUES(?,?,?,?)";
          update(
              c, sql, "Classic burger", "Large", Checks.money("23.50", "Price", false), "Burger");
          update(c, sql, "Lemonade", "350 ml", Checks.money("6.00", "Price", false), "Drink");
          update(c, sql, "Fries", "Regular", Checks.money("8.75", "Price", false), "Fries");
          return null;
        });
  }

  byte[] photo(Row row) throws SQLException {
    authorize(MEALS);
    return db.tx(
        c -> {
          try (PreparedStatement p =
                  bind(
                      c.prepareStatement("SELECT photo FROM meal WHERE id=? AND revision=?"),
                      row.id(),
                      row.revision());
              ResultSet rs = p.executeQuery()) {
            checkVersion(rs.next() ? 1 : 0);
            return rs.getBytes(1);
          }
        });
  }

  int save(Directory d, Row existing, List<?> input, byte[] photo) throws SQLException {
    authorize(d);
    if (input.size() != d.fields.size()) throw new IllegalArgumentException("Incomplete form.");
    if (photo != null && photo.length > MAX_PHOTO)
      throw new IllegalArgumentException("Image exceeds 2 MB.");
    List<Object> args = new ArrayList<>();
    for (int i = 0; i < input.size(); i++) args.add(d.fields.get(i).validate(input.get(i)));
    if (d == MEALS) args.add(photo);
    return db.tx(
        c -> {
          if (d == DELIVERIES) validateDelivery(c, (int) args.get(0), (LocalDate) args.get(3));
          if (existing == null) {
            String fields = d.columns("") + (d == MEALS ? ",photo" : "");
            String params = String.join(",", Collections.nCopies(args.size(), "?"));
            return insert(
                c,
                "INSERT INTO " + d.table + "(" + fields + ") VALUES (" + params + ")",
                args.toArray());
          }
          String sets = d.columns("=?") + (d == MEALS ? ",photo=?" : "");
          args.add(existing.id());
          args.add(existing.revision());
          checkVersion(
              update(
                  c,
                  "UPDATE "
                      + d.table
                      + " SET "
                      + sets
                      + ",revision=revision+1 WHERE id=? AND revision=?",
                  args.toArray()));
          return existing.id();
        });
  }

  private static void validateDelivery(Connection c, int order, LocalDate date)
      throws SQLException {
    try (PreparedStatement p =
            bind(
                c.prepareStatement(
                    "SELECT order_date,order_status FROM orders WHERE id=? FOR UPDATE"),
                order);
        ResultSet rs = p.executeQuery()) {
      if (!rs.next()) throw new IllegalArgumentException("Order not found.");
      if (rs.getString(2).equals("Cancelled"))
        throw new IllegalArgumentException("Cannot deliver a cancelled order.");
      if (date.isBefore(rs.getDate(1).toLocalDate()))
        throw new IllegalArgumentException("Delivery precedes the order date.");
    }
  }

  void delete(Directory d, Row row) throws SQLException {
    authorize(d);
    db.tx(
        c -> {
          checkVersion(
              update(
                  c,
                  "DELETE FROM " + d.table + " WHERE id=? AND revision=?",
                  row.id(),
                  row.revision()));
          return null;
        });
  }
}
