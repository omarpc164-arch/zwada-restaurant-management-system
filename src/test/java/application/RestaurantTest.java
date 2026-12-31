package application;

import static application.Directory.*;
import static application.OrderService.*;
import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class RestaurantTest {
  private DBConnection db;
  private Catalog catalog;
  private OrderService orders;
  private final Accounts.User admin = new Accounts.User("manager", true);
  private final Accounts.User staff = new Accounts.User("cashier", false);
  private static final LocalDate DAY = LocalDate.of(2026, 12, 25);
  private int customer, meal;
  private Meal item;

  @BeforeEach
  void start() throws Exception {
    db = DBConnection.local("mem:case" + UUID.randomUUID());
    db.initialize();
    catalog = new Catalog(db, admin);
    orders = new OrderService(db, admin);
    customer = add(CUSTOMERS, "عمر", "0591234567", "رام الله");
    meal = add(MEALS, "Burger", "S", "Burger", "12.35", "House sauce");
    item = orders.options().meals().get(0);
  }

  @AfterEach
  void close() throws Exception {
    db.close();
  }

  int add(Directory d, Object... args) throws SQLException {
    return catalog.save(d, null, List.of(args), null);
  }

  int count(Directory d) throws SQLException {
    return catalog.load(d).rows().size();
  }

  Catalog.Row first(Directory d) throws SQLException {
    return catalog.load(d).rows().get(0);
  }

  int employee() throws SQLException {
    int job = add(JOBS, "Driver", "1500", "Delivery");
    int section = add(SECTIONS, "Front desk", "Phone");
    return add(EMPLOYEES, "Ada", "Sample", DAY, section, job);
  }

  Ticket order(Line... lines) {
    return new Ticket(0, 0, customer, DAY, "Pending", "Cash", new BigDecimal("20"), List.of(lines));
  }

  int sale() throws SQLException {
    return orders.save(order(new Line(0, item, 2, "")));
  }

  @Test
  void initialSetupAndLoginSurviveReopen(@TempDir Path folder) throws Exception {
    String path = "file:" + folder.resolve("local");
    String pass = UUID.randomUUID().toString();
    try (DBConnection store = DBConnection.local(path)) {
      store.initialize();
      Accounts accounts = new Accounts(store);
      assertTrue(accounts.firstRun());
      Accounts.User manager = accounts.bootstrap(" Manager ", pass);
      assertTrue(manager.admin());
      assertThrows(IllegalArgumentException.class, () -> accounts.bootstrap("second", pass));
      accounts.create(manager, "Staff", pass, false);
      assertThrows(SQLException.class, () -> accounts.create(manager, "STAFF", pass, false));
    }
    try (DBConnection store = DBConnection.local(path)) {
      store.initialize();
      Accounts accounts = new Accounts(store);
      assertFalse(accounts.firstRun());
      assertTrue(accounts.login("MANAGER", pass).admin());
      assertFalse(accounts.login("staff", pass).admin());
      assertThrows(IllegalArgumentException.class, () -> accounts.login("manager", "incorrect"));
      assertThrows(
          IllegalArgumentException.class, () -> accounts.create(staff, "test", pass, true));
    }
  }

  @Test
  void simultaneousSetupsCreateOneAdmin() throws Exception {
    Accounts accounts = new Accounts(db);
    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      Callable<Boolean> setup =
          () -> {
            try {
              accounts.bootstrap(UUID.randomUUID().toString(), UUID.randomUUID().toString());
              return true;
            } catch (IllegalArgumentException alreadyDone) {
              return false;
            }
          };
      int success = 0;
      for (Future<Boolean> result : executor.invokeAll(List.of(setup, setup)))
        if (result.get()) success++;
      assertEquals(1, success);
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void unrelatedDatabaseIsNotChanged() throws Exception {
    try (DBConnection other = DBConnection.local("mem:other");
        Connection keeper =
            DriverManager.getConnection(
                "jdbc:h2:mem:other;MODE=MySQL;DATABASE_TO_LOWER=TRUE", "sa", "")) {
      DBConnection.update(keeper, "CREATE TABLE legacy (id INT)");
      assertThrows(SQLException.class, other::initialize);
      assertThrows(SQLException.class, () -> DBConnection.update(keeper, "DELETE FROM app_user"));
      DBConnection.update(keeper, "INSERT INTO legacy VALUES(1)");
    }
  }

  @Test
  void sampleMenuOnlyWhenEmpty() throws Exception {
    assertThrows(IllegalArgumentException.class, catalog::sampleMenu);
    catalog.delete(MEALS, first(MEALS));
    assertThrows(IllegalArgumentException.class, () -> new Catalog(db, staff).sampleMenu());
    catalog.sampleMenu();
    assertEquals(3, count(MEALS));
    assertThrows(IllegalArgumentException.class, catalog::sampleMenu);
    assertEquals(3, count(MEALS));
  }

  @Test
  void staffPermissions() throws Exception {
    Catalog limited = new Catalog(db, staff);
    assertThrows(IllegalArgumentException.class, () -> limited.load(JOBS));
    assertThrows(IllegalArgumentException.class, () -> limited.delete(MEALS, first(MEALS)));
    int id = sale();
    assertThrows(IllegalArgumentException.class, () -> new OrderService(db, staff).delete(id, 0));
    assertEquals(1, limited.load(CUSTOMERS).rows().size());
  }

  @Test
  void duplicatesAndInvalidInput() throws Exception {
    assertThrows(SQLException.class, () -> add(MEALS, "Burger", "S", "Burger", "15", ""));
    assertThrows(IllegalArgumentException.class, () -> add(MEALS, "New", "M", "Burger", "-2", ""));
    assertThrows(IllegalArgumentException.class, () -> add(JOBS, "Job", "0.123", ""));
    assertThrows(IllegalArgumentException.class, () -> add(CUSTOMERS, " ", "1234567", "Home"));
    assertThrows(IllegalArgumentException.class, () -> add(CUSTOMERS, "Ali", "555x4567", "Home"));
    assertThrows(IllegalArgumentException.class, () -> add(SUPPLIES, 1, 1, "Coffee", "-1", DAY));
    assertThrows(IllegalArgumentException.class, () -> Checks.positive("2.2", "Quantity", 9999));
    assertThrows(IllegalArgumentException.class, () -> Checks.date(null, "date"));
    assertThrows(IllegalArgumentException.class, () -> Checks.money("1e3", "price", false));
  }

  @Test
  void phoneEditDoesNotTouchOtherNumbers() throws Exception {
    int id = employee();
    add(STAFF_PHONES, id, "0591111111");
    add(STAFF_PHONES, id, "0592222222");
    catalog.save(STAFF_PHONES, first(STAFF_PHONES), List.of(id, "+970 59 333 3333"), null);
    assertEquals("+970593333333", first(STAFF_PHONES).data().get(1));
    catalog.delete(STAFF_PHONES, first(STAFF_PHONES));
    assertEquals("0591111111", first(STAFF_PHONES).data().get(1));
    assertEquals(1, first(SECTIONS).workers());
    assertThrows(SQLException.class, () -> catalog.delete(JOBS, first(JOBS)));
    catalog.delete(EMPLOYEES, first(EMPLOYEES));
    assertEquals(0, count(STAFF_PHONES));
    assertEquals(0, first(SECTIONS).workers());
  }

  @Test
  void supplierPhonesAndSectionLinks() throws Exception {
    int sup = add(SUPPLIERS, "O'Brien Foods");
    add(SUPPLIER_PHONES, sup, "+970 59 333 3333");
    assertThrows(SQLException.class, () -> add(SUPPLIER_PHONES, sup, "+970593333333"));
    int first = add(SECTIONS, "Kitchen", "Grill");
    int second = add(SECTIONS, "Bar", "Blender");
    add(SUPPLIES, sup, first, "Milk", 3, DAY);
    add(SUPPLIES, sup, second, "Milk", 7, DAY);
    assertEquals(2, count(SUPPLIES));
    assertThrows(SQLException.class, () -> catalog.delete(SUPPLIERS, first(SUPPLIERS)));
  }

  @Test
  void mealPhotoAndCategoryRoundTrip() throws Exception {
    byte[] bytes;
    try (var in = getClass().getResourceAsStream("food.jpg")) {
      bytes = in.readAllBytes();
    }
    var row = first(MEALS);
    catalog.save(MEALS, row, row.data(), bytes);
    assertArrayEquals(bytes, catalog.photo(first(MEALS)));
    assertThrows(IllegalArgumentException.class, () -> catalog.save(MEALS, row, row.data(), null));
    assertThrows(
        IllegalArgumentException.class,
        () -> catalog.save(MEALS, first(MEALS), row.data(), new byte[Catalog.MAX_PHOTO + 1]));
    add(CATEGORIES, meal, "Popular");
    add(CATEGORIES, meal, "Lunch");
    assertEquals(2, count(CATEGORIES));
    catalog.delete(MEALS, first(MEALS));
    assertEquals(0, count(CATEGORIES));
  }

  @Test
  void repeatedNamesAndSizesResolveById() throws Exception {
    int id = add(CUSTOMERS, "عمر", "0591234568", "قلقيلية");
    add(MEALS, "Burger", "L", "Burger", "20.20", "");
    var options = orders.options();
    assertNotEquals(id, customer);
    assertEquals(2, options.meals().size());
    assertEquals(customer, orders.load(sale()).customer());
  }

  @Test
  void totalsNotesAndHistory() throws Exception {
    add(MEALS, "Cola", "250 ml", "Drink", "3.20", "");
    Meal drink = orders.options().meals().get(1);
    int id =
        orders.save(
            order(
                new Line(0, item, 2, "No onions"),
                new Line(0, drink, 3, "ثلج"),
                new Line(0, item, 1, "Extra")));
    Ticket loaded = orders.load(id);
    assertEquals(3, loaded.lines().size());
    assertEquals("ثلج", loaded.lines().get(1).notes());
    assertEquals(new BigDecimal("46.65"), loaded.total());
    assertEquals(loaded.total(), orders.options().history().get(0).total());
    assertEquals("Due  26.65", balance(loaded.total(), loaded.paid()));
    assertEquals("Change  3.35", balance(loaded.total(), new BigDecimal("50.00")));
    assertEquals("Paid in full", balance(loaded.total(), loaded.total()));
  }

  @Test
  void invalidOrderAndCardOverpayment() {
    assertThrows(IllegalArgumentException.class, () -> orders.save(order()));
    assertThrows(IllegalArgumentException.class, () -> new Line(0, item, 0, ""));
    assertThrows(IllegalArgumentException.class, () -> new Line(0, item, 10000, ""));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            orders.save(
                new Ticket(
                    0,
                    0,
                    customer,
                    DAY,
                    "Ready",
                    "Visa",
                    new BigDecimal("12.36"),
                    List.of(new Line(0, item, 1, "")))));
    assertThrows(
        SQLException.class,
        () ->
            orders.save(
                new Ticket(
                    0,
                    0,
                    500,
                    DAY,
                    "Ready",
                    "Cash",
                    BigDecimal.ZERO,
                    List.of(new Line(0, item, 1, "")))));
  }

  @Test
  void failedSecondLineRollsBackInsertAndEdit() throws Exception {
    Line ok = new Line(0, item, 1, "");
    Line bad = new Line(0, new Meal(500, "missing", "M", BigDecimal.TEN), 1, "");
    assertThrows(IllegalArgumentException.class, () -> orders.save(order(ok, bad)));
    assertTrue(orders.options().history().isEmpty());
    int id = sale();
    Ticket before = orders.load(id);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            orders.save(
                new Ticket(
                    id, 0, customer, DAY, "Ready", "Cash", BigDecimal.ZERO, List.of(ok, bad))));
    assertEquals(before, orders.load(id));
  }

  @Test
  void changedMenuDoesNotRepriceHistory() throws Exception {
    int id = sale();
    catalog.save(MEALS, first(MEALS), List.of("Cheese", "Large", "Burger", "20.00", ""), null);
    assertThrows(IllegalArgumentException.class, this::sale);
    Ticket previous = orders.load(id);
    Line old = previous.lines().get(0);
    orders.save(
        new Ticket(
            id,
            0,
            customer,
            DAY,
            "Completed",
            "Visa",
            new BigDecimal("12.35"),
            List.of(new Line(old.lineId(), old.meal(), 1, "changed"))));
    assertEquals(new BigDecimal("12.35"), orders.load(id).total());
    assertEquals("Burger", orders.load(id).lines().get(0).meal().name());
    assertThrows(IllegalArgumentException.class, () -> orders.save(previous));
    assertThrows(IllegalArgumentException.class, () -> orders.delete(id, 0));
    assertThrows(SQLException.class, () -> catalog.delete(MEALS, first(MEALS)));
    orders.delete(id, 1);
    assertTrue(orders.options().history().isEmpty());
    catalog.delete(MEALS, first(MEALS));
  }

  @Test
  void deliveriesProtectDateAndCustomer() throws Exception {
    int id = sale(), driver = employee();
    assertThrows(
        IllegalArgumentException.class,
        () -> add(DELIVERIES, id, driver, "Assigned", DAY.minusDays(1)));
    add(DELIVERIES, id, driver, "Assigned", DAY);
    assertThrows(SQLException.class, () -> add(DELIVERIES, id, driver, "Assigned", DAY));
    assertEquals("Assigned", orders.options().history().get(0).delivery());
    int other = add(CUSTOMERS, "Someone", "0591111111", "Town");
    Ticket original = orders.load(id);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            orders.save(
                new Ticket(id, 0, other, DAY, "Ready", "Cash", BigDecimal.ZERO, original.lines())));
    assertThrows(SQLException.class, () -> orders.delete(id, 0));
    catalog.delete(DELIVERIES, first(DELIVERIES));
    orders.save(
        new Ticket(id, 0, customer, DAY, "Cancelled", "Cash", BigDecimal.ZERO, original.lines()));
    assertThrows(
        IllegalArgumentException.class, () -> add(DELIVERIES, id, driver, "Delivered", DAY));
  }
}
