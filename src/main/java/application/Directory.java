package application;

import static application.Directory.Kind.*;

import java.util.*;
import java.util.stream.Collectors;

/** SQL identifiers are constants here. Only bound values come from form inputs. */
enum Directory {
  CUSTOMERS(
      "Customers",
      "customer",
      field("customer_name", "Customer", 100),
      phone(),
      field("location", "Location", 200)),
  MEALS(
      "Meals",
      "meal",
      field("meal_name", "Meal", 100),
      field("meal_size", "Size", 40),
      choice(
          "meal_type", "Type", "Burger", "Chicken Tender", "Drink", "Fries", "Baby Meal", "Other"),
      field("meal_price", "Unit price", PRICE),
      optional("description", "Description", 300)),
  CATEGORIES(
      "Meal categories",
      "meal_category",
      ref("meal_id", "Meal", Lookup.MEAL),
      field("category_desc", "Category", 100)),
  JOBS(
      "Jobs",
      "job",
      field("job_name", "Job", 80),
      field("job_salary", "Salary", SALARY),
      optional("description", "Description", 300)),
  SECTIONS(
      "Sections",
      "restaurant_section",
      field("section_name", "Section", 80),
      optional("equipment", "Equipment", 200)),
  EMPLOYEES(
      "Employees",
      "employee",
      field("fname", "First name", 60),
      field("lname", "Last name", 60),
      field("employment_date", "Employment date", DATE),
      ref("section_id", "Section", Lookup.SECTION),
      ref("job_id", "Job", Lookup.JOB)),
  STAFF_PHONES(
      "Staff phones", "employee_phone", ref("employee_id", "Employee", Lookup.EMPLOYEE), phone()),
  SUPPLIERS("Suppliers", "supplier", field("supplier_name", "Supplier", 100)),
  SUPPLIER_PHONES(
      "Supplier phones",
      "supplier_phone",
      ref("supplier_id", "Supplier", Lookup.SUPPLIER),
      phone()),
  SUPPLIES(
      "Supplies",
      "supply",
      ref("supplier_id", "Supplier", Lookup.SUPPLIER),
      ref("section_id", "Section", Lookup.SECTION),
      field("item", "Item", 100),
      field("quantity", "Quantity", NUMBER),
      field("supplied_on", "Supply date", DATE)),
  DELIVERIES(
      "Deliveries",
      "delivery",
      ref("order_id", "Order / customer", Lookup.ORDER),
      ref("employee_id", "Employee", Lookup.EMPLOYEE),
      choice(
          "deliver_status",
          "Delivery status",
          "Assigned",
          "Out for delivery",
          "Delivered",
          "Failed"),
      field("deliver_date", "Delivery date", DATE));
  final String title, table;
  final List<Field> fields;

  Directory(String title, String table, Field... fields) {
    this.title = title;
    this.table = table;
    this.fields = List.of(fields);
  }

  boolean adminOnly() {
    return this != CUSTOMERS && this != DELIVERIES;
  }

  enum Lookup {
    MEAL("SELECT id,meal_name,meal_size FROM meal"),
    SECTION("SELECT id,section_name FROM restaurant_section"),
    JOB("SELECT id,job_name FROM job"),
    SUPPLIER("SELECT id,supplier_name FROM supplier"),
    EMPLOYEE("SELECT id,fname,lname FROM employee"),
    ORDER(
        "SELECT o.id,c.customer_name,c.phone FROM orders o JOIN customer c ON c.id=o.customer_id");

    final String sql;

    Lookup(String sql) {
      this.sql = sql;
    }
  }

  enum Kind {
    TEXT,
    OPTIONAL,
    PHONE,
    PRICE,
    SALARY,
    DATE,
    NUMBER,
    REF,
    CHOICE
  }

  record Field(
      String column, String label, Kind kind, int limit, Lookup lookup, List<String> options) {
    Object validate(Object value) {
      return switch (kind) {
        case TEXT, OPTIONAL -> Checks.text(value, label, limit, kind == TEXT);
        case PHONE -> Checks.phone(value, label);
        case PRICE, SALARY -> Checks.money(value, label, kind == SALARY);
        case DATE -> Checks.date(value, label);
        case NUMBER, REF -> Checks.positive(value, label, Integer.MAX_VALUE);
        case CHOICE -> {
          if (value == null || !options.contains(value))
            throw new IllegalArgumentException("Choose " + label + ".");
          yield value;
        }
      };
    }
  }

  String columns(String suffix) {
    return fields.stream().map(f -> f.column + suffix).collect(Collectors.joining(","));
  }

  private static Field phone() {
    return field("phone", "Phone", PHONE);
  }

  private static Field field(String col, String label, Kind kind) {
    return new Field(col, label, kind, 0, null, List.of());
  }

  private static Field field(String col, String label, int max) {
    return new Field(col, label, TEXT, max, null, List.of());
  }

  private static Field optional(String col, String label, int max) {
    return new Field(col, label, OPTIONAL, max, null, List.of());
  }

  private static Field ref(String col, String label, Lookup lookup) {
    return new Field(col, label, REF, 0, lookup, List.of());
  }

  private static Field choice(String col, String label, String... options) {
    return new Field(col, label, CHOICE, 0, null, List.of(options));
  }
}
