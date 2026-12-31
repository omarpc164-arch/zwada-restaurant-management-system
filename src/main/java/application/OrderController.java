package application;

import static application.OrderService.*;
import static application.Ui.*;

import java.math.BigDecimal;
import java.util.*;
import javafx.collections.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

final class OrderController {
  private final Main app;
  private final OrderService service;
  private final Catalog catalog;
  private final boolean admin;
  private final TabPane tabs = new TabPane();
  private final TableView<Line> cart = new TableView<>();
  private final TableView<Summary> history = new TableView<>();
  private final TextField query = new TextField();
  private final ComboBox<Customer> customer = combo("customer", List.of());
  private final ComboBox<Meal> meal = combo("meal", List.of());
  private final ComboBox<String> status = combo("orderStatus", STATUSES);
  private final ComboBox<String> method = combo("paymentMethod", METHODS);
  private final DatePicker date = date("orderDate");
  private final TextField notes = new TextField(),
      quantity = new TextField("1"),
      paid = new TextField("0");
  private final Label address = label("", "muted"),
      total = label("0.00", "amount"),
      balance = label("", "balance");
  private final Label heading = label("New order", "subtitle"), price = label("", "muted");
  private final Button add = button("Add to order", "addLine", "primary", this::addLine);
  private final Button remove = button("Remove", "removeLine", "danger", this::removeLine);
  private final Button cancel = button("Cancel edit", "cancelLine", "secondary", this::resetLine);
  private final Button samples = button("Sample menu", "sampleMenu", "secondary", this::samples);
  private final Button submit = button("Save order", "saveOrder", "primary", this::save);
  private List<Summary> summaries = List.of();
  private int id, revision;
  private boolean dirty, filling;

  OrderController(Main app, OrderService service, Catalog catalog, boolean admin) {
    this.app = app;
    this.service = service;
    this.catalog = catalog;
    this.admin = admin;
    tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
    tabs.setId("orderTabs");
    tabs.getTabs().addAll(new Tab("Order desk", desk()), new Tab("Order history", history()));
    customer
        .valueProperty()
        .addListener(
            (o, a, b) -> {
              address.setText(b == null ? "Select a customer or add a new one." : b.location());
              changed();
            });
    meal.valueProperty().addListener((o, a, b) -> lineTotal());
    paid.textProperty()
        .addListener(
            (o, a, b) -> {
              recalculate();
              changed();
            });
    quantity.textProperty().addListener((o, a, b) -> lineTotal());
    date.valueProperty().addListener((o, a, b) -> changed());
    method.valueProperty().addListener((o, a, b) -> changed());
    status.valueProperty().addListener((o, a, b) -> changed());
    cart.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> showLine(b));
    clear();
  }

  Node view() {
    return tabs;
  }

  private boolean pendingLine() {
    Line line = cart.getSelectionModel().getSelectedItem();
    if (line == null)
      return meal.getValue() != null
          || !notes.getText().isBlank()
          || !quantity.getText().equals("1");
    return !line.meal().equals(meal.getValue())
        || !quantity.getText().equals(Integer.toString(line.quantity()))
        || !line.notes().equals(notes.getText());
  }

  boolean hasDraft() {
    return dirty || pendingLine();
  }

  private void samples() {
    if (admin
        && app.confirm("Add three sample meals to the empty menu? You can edit them in Meals.")) {
      app.work(
          () -> {
            catalog.sampleMenu();
            return true;
          },
          ok -> refresh(0, "Sample menu added. Choose a meal and add a customer."));
    }
  }

  private void changed() {
    if (!filling) dirty = true;
  }

  private Node desk() {
    meal.setPromptText("Choose a meal and size");
    quantity.setId("quantity");
    quantity.setPrefColumnCount(4);
    quantity.setMaxWidth(82);
    notes.setId("notes");
    notes.setPromptText("Special instructions (optional)");
    HBox.setHgrow(notes, Priority.ALWAYS);
    HBox.setHgrow(meal, Priority.ALWAYS);
    meal.setMaxWidth(Double.MAX_VALUE);
    cart.setId("cart");
    cart.setPlaceholder(label("Add a meal to start this order.", "muted"));
    tableWidth(cart, 350);
    column(cart, "Meal", 142, l -> l.meal().name() + " · " + l.meal().size());
    column(cart, "Qty", 46, Line::quantity);
    column(cart, "Price", 75, l -> l.meal().price());
    column(cart, "Subtotal", 85, Line::subtotal);
    column(cart, "Notes", 117, Line::notes);
    cart.getColumns().forEach(c -> c.setSortable(false));
    cart.setMinHeight(130);
    VBox.setVgrow(cart, Priority.ALWAYS);
    Label tip = label("Select a line to change its quantity or instructions.", "muted");
    tip.setWrapText(true);
    VBox left =
        new VBox(
            12,
            row(
                heading,
                spacer(),
                samples,
                button("New order", "newOrder", "secondary", this::newOrder)),
            row(meal, label("Qty", "field-label"), quantity),
            row(notes, add),
            row(price, spacer(), cancel, remove),
            cart,
            tip);
    left.getStyleClass().add("card");
    left.setMinWidth(385);
    HBox.setHgrow(left, Priority.ALWAYS);

    customer.setPromptText("Select customer");
    customer.setMaxWidth(Double.MAX_VALUE);
    address.setWrapText(true);
    address.setMaxWidth(270);
    paid.setId("paid");
    paid.setPrefColumnCount(7);
    total.setId("total");
    balance.setId("balance");
    submit.setMaxWidth(Double.MAX_VALUE);
    VBox right =
        new VBox(
            9,
            row(
                label("Customer", "subtitle"),
                spacer(),
                button("+ Add", "quickCustomer", "secondary", this::newCustomer)),
            customer,
            address,
            box("Order date", date),
            box("Order status", status),
            new Separator(),
            row(box("Payment", method), box("Received", paid)),
            row(label("Total", "subtitle"), spacer(), total),
            balance);
    right.getStyleClass().add("card");
    ScrollPane section = scroll(right);
    VBox.setVgrow(section, Priority.ALWAYS);
    section.setMinHeight(130);
    VBox checkout = new VBox(10, section, submit);
    checkout.getStyleClass().add("checkout");
    checkout.setMinWidth(280);
    checkout.setPrefWidth(317);
    checkout.setMaxWidth(340);
    HBox content = new HBox(14, left, checkout);
    content.getStyleClass().add("tab-content-box");
    return content;
  }

  private Node history() {
    history.setId("history");
    history.setPlaceholder(label("No matching orders", "muted"));
    tableWidth(history, 885);
    column(history, "ID", 48, Summary::id);
    column(history, "Date", 104, Summary::date);
    column(history, "Customer", 171, Summary::customer);
    column(history, "Status", 115, Summary::status);
    column(history, "Delivery", 125, Summary::delivery);
    column(history, "Method", 82, Summary::method);
    column(history, "Total", 85, Summary::total);
    column(history, "Received", 98, Summary::paid);
    column(history, "Balance", 126, s -> balance(s.total(), s.paid()));
    Button edit = button("Open order", "editOrder", "primary", this::load);
    Button delete = button("Delete", "deleteOrder", "danger", this::delete);
    edit.disableProperty().bind(history.getSelectionModel().selectedItemProperty().isNull());
    delete.disableProperty().bind(edit.disableProperty());
    show(delete, admin);
    history.setOnMouseClicked(
        e -> {
          if (e.getClickCount() == 2) load();
        });
    VBox.setVgrow(history, Priority.ALWAYS);
    query.setPromptText("Search by ID, date, customer or status…");
    HBox.setHgrow(query, Priority.ALWAYS);
    query.textProperty().addListener((o, a, b) -> filter());
    VBox content = new VBox(12, row(query, edit, delete), history);
    content.getStyleClass().add("tab-content-box");
    return content;
  }

  void refresh() {
    refresh(0, "");
  }

  private void refresh(int selectCustomer, String note) {
    int selected =
        selectCustomer > 0
            ? selectCustomer
            : customer.getValue() == null ? 0 : customer.getValue().id();
    Meal pending = meal.getValue();
    app.work(
        service::options,
        data -> {
          filling = true;
          customer.getItems().setAll(data.customers());
          customer.setValue(
              data.customers().stream().filter(c -> c.id() == selected).findFirst().orElse(null));
          meal.getItems().setAll(data.meals());
          meal.setValue(pending);
          filling = false;
          if (selectCustomer > 0) changed();
          show(samples, admin && data.meals().isEmpty());
          summaries = data.history();
          filter();
          if (!note.isEmpty()) app.message(note);
          else if (data.meals().isEmpty())
            app.message(
                admin
                    ? "Add your first meal in Meals or load the sample menu."
                    : "Ask an administrator to add meals.");
          else
            app.message(
                data.meals().size() + " menu options   ·   " + summaries.size() + " orders");
        });
  }

  private void filter() {
    String q = query.getText().strip().toLowerCase(Locale.ROOT);
    history.setItems(
        FXCollections.observableArrayList(
            summaries.stream()
                .filter(
                    s ->
                        (s.id()
                                + " "
                                + s.customer()
                                + " "
                                + s.date()
                                + " "
                                + s.status()
                                + " "
                                + s.delivery())
                            .toLowerCase(Locale.ROOT)
                            .contains(q))
                .toList()));
    history.sort();
  }

  private void newCustomer() {
    Dialog<ButtonType> dialog = new Dialog<>();
    dialog.initOwner(app.stage());
    dialog.setTitle("Add customer");
    TextField name = new TextField(), phone = new TextField(), location = new TextField();
    name.setId("quickName");
    phone.setId("quickPhone");
    location.setId("quickLocation");
    Label feedback = label("", "muted");
    feedback.setWrapText(true);
    VBox form =
        new VBox(10, box("Name", name), box("Phone", phone), box("Location", location), feedback);
    form.setPrefWidth(360);
    dialog.getDialogPane().setContent(form);
    dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, ButtonType.OK);
    dialog
        .getDialogPane()
        .lookupButton(ButtonType.OK)
        .addEventFilter(
            javafx.event.ActionEvent.ACTION,
            e -> {
              try {
                Checks.text(name.getText(), "Name", 100, true);
                Checks.phone(phone.getText(), "Phone");
                Checks.text(location.getText(), "Location", 200, true);
              } catch (IllegalArgumentException bad) {
                feedback.setText(bad.getMessage());
                e.consume();
              }
            });
    if (dialog.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK) {
      List<String> values = List.of(name.getText(), phone.getText(), location.getText());
      app.work(
          () -> catalog.save(Directory.CUSTOMERS, null, values, null),
          key -> refresh(key, "Customer #" + key + " added."));
    }
  }

  private void lineTotal() {
    try {
      BigDecimal value =
          meal.getValue() == null
              ? null
              : meal.getValue()
                  .price()
                  .multiply(
                      BigDecimal.valueOf(Checks.positive(quantity.getText(), "Quantity", 9999)));
      price.setText(value == null ? "Choose a meal" : "Line total  " + value);
    } catch (IllegalArgumentException e) {
      price.setText("Check quantity");
    }
  }

  private void showLine(Line line) {
    show(cancel, line != null);
    show(remove, line != null);
    add.setText(line == null ? "Add to order" : "Update line");
    if (line == null) {
      meal.getSelectionModel().clearSelection();
      meal.setValue(null);
    } else meal.setValue(line.meal());
    quantity.setText(line == null ? "1" : Integer.toString(line.quantity()));
    notes.setText(line == null ? "" : line.notes());
    lineTotal();
  }

  private void resetLine() {
    cart.getSelectionModel().clearSelection();
    showLine(null);
  }

  private void addLine() {
    try {
      int index = cart.getSelectionModel().getSelectedIndex();
      Line old = index < 0 ? null : cart.getItems().get(index);
      int key = old != null && old.meal().equals(meal.getValue()) ? old.lineId() : 0;
      Line line =
          new Line(
              key,
              meal.getValue(),
              Checks.positive(quantity.getText(), "Quantity", 9999),
              notes.getText());
      if (index < 0) cart.getItems().add(line);
      else cart.getItems().set(index, line);
      resetLine();
      changed();
      recalculate();
      app.message("");
    } catch (IllegalArgumentException bad) {
      app.report(bad);
    }
  }

  private void removeLine() {
    int index = cart.getSelectionModel().getSelectedIndex();
    if (index < 0) return;
    cart.getItems().remove(index);
    resetLine();
    changed();
    recalculate();
  }

  private void recalculate() {
    BigDecimal amount = sum(cart.getItems());
    total.setText(amount.toPlainString());
    try {
      BigDecimal received = Checks.money(paid.getText(), "Received", true);
      balance.setText(amount.signum() == 0 ? "No items yet" : balance(amount, received));
    } catch (IllegalArgumentException e) {
      balance.setText("Check amount received");
    }
  }

  private void clear() {
    filling = true;
    id = revision = 0;
    heading.setText("New order");
    submit.setText("Save order");
    cart.getItems().clear();
    resetLine();
    customer.setValue(null);
    address.setText("Select a customer or add a new one.");
    method.setValue("Cash");
    status.setValue("Pending");
    paid.setText("0");
    date.setValue(java.time.LocalDate.now());
    recalculate();
    dirty = filling = false;
  }

  private void newOrder() {
    if (!hasDraft() || app.confirm("Discard this draft and start a new order?")) {
      clear();
      app.message("");
    }
  }

  private void load() {
    Summary row = history.getSelectionModel().getSelectedItem();
    if (row == null
        || (hasDraft() && !app.confirm("Discard this draft and open order #" + row.id() + "?")))
      return;
    app.work(
        () -> service.load(row.id()),
        t -> {
          clear();
          filling = true;
          id = t.id();
          revision = t.revision();
          heading.setText("Order #" + id);
          submit.setText("Save changes");
          customer.setValue(
              customer.getItems().stream()
                  .filter(c -> c.id() == t.customer())
                  .findFirst()
                  .orElse(null));
          date.setValue(t.date());
          status.setValue(t.status());
          method.setValue(t.method());
          paid.setText(t.paid().toPlainString());
          cart.getItems().setAll(t.lines());
          recalculate();
          tabs.getSelectionModel().select(0);
          filling = false;
        });
  }

  private void save() {
    try {
      if (pendingLine())
        throw new IllegalArgumentException(
            "Add or update the pending line first, or clear the selection.");
      if (customer.getValue() == null) throw new IllegalArgumentException("Choose a customer.");
      Ticket t =
          new Ticket(
              id,
              revision,
              customer.getValue().id(),
              date.getValue(),
              status.getValue(),
              method.getValue(),
              Checks.money(paid.getText(), "Received", true),
              cart.getItems());
      app.work(
          () -> service.save(t),
          key -> {
            clear();
            query.clear();
            refresh(
                0,
                "Saved order #"
                    + key
                    + "   ·   Total "
                    + t.total()
                    + "   ·   "
                    + balance(t.total(), t.paid()));
          });
    } catch (IllegalArgumentException e) {
      app.report(e);
    }
  }

  private void delete() {
    Summary row = history.getSelectionModel().getSelectedItem();
    if (row == null
        || !app.confirm("Permanently delete order #" + row.id() + " and its line items?")) return;
    app.work(
        () -> {
          service.delete(row.id(), row.revision());
          return row.id();
        },
        key -> {
          if (id == key) clear();
          refresh(0, "Deleted order #" + key + ".");
        });
  }
}
