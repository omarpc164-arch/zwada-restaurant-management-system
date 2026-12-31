package application;

import static application.Directory.*;
import static application.Ui.*;

import java.util.*;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

final class DashboardController {
  private final Main app;
  private final DBConnection db;
  private final Accounts accounts;
  private final Accounts.User user;
  private final Catalog catalog;
  private final OrderController orders;
  private final List<Button> links = new ArrayList<>();
  private Runnable reload;
  private Button orderLink;
  @FXML private VBox navigation;
  @FXML private Label identity, pageTitle, storage;
  @FXML private StackPane body;
  @FXML private Button refresh;

  DashboardController(Main app, DBConnection db, Accounts accounts, Accounts.User user) {
    this.app = app;
    this.db = db;
    this.accounts = accounts;
    this.user = user;
    catalog = new Catalog(db, user);
    orders = new OrderController(app, new OrderService(db, user), catalog, user.admin());
  }

  void open() {
    identity.setText(user.name() + (user.admin() ? "  ·  Admin" : "  ·  Staff"));
    storage.setText(db.mode());
    group("SERVICE");
    orderLink = link("Orders", "orders", b -> page(b, orders.view(), orders::refresh));
    add(CUSTOMERS, DELIVERIES);
    if (user.admin()) {
      group("MENU");
      add(MEALS, CATEGORIES);
      group("TEAM");
      add(EMPLOYEES, STAFF_PHONES, JOBS, SECTIONS);
      group("PURCHASING");
      add(SUPPLIERS, SUPPLIER_PHONES, SUPPLIES);
      group("SETTINGS");
      link("Accounts", "accounts", b -> page(b, accountForm(), null));
    }
    orderLink.fire();
  }

  private void group(String title) {
    navigation.getChildren().add(label(title, "group"));
  }

  private void add(Directory... items) {
    for (Directory d : items)
      link(
          d.title,
          d.name().toLowerCase(Locale.ROOT),
          b -> {
            RecordEditor editor = new RecordEditor(app, catalog, d);
            page(b, editor.view(), editor::reload);
          });
  }

  private Button link(String text, String id, Consumer<Button> action) {
    Button b = new Button(text);
    b.setId("nav_" + id);
    b.getStyleClass().add("nav");
    b.setMaxWidth(Double.MAX_VALUE);
    b.setOnAction(e -> action.accept(b));
    navigation.getChildren().add(b);
    links.add(b);
    return b;
  }

  private void page(Button link, Node node, Runnable load) {
    links.forEach(b -> b.getStyleClass().remove("selected"));
    link.getStyleClass().add("selected");
    pageTitle.setText(link.getText());
    body.getChildren().setAll(node);
    reload = load;
    show(refresh, load != null);
    app.message("");
    if (load != null) load.run();
  }

  @FXML
  private void refresh() {
    if (reload != null) reload.run();
  }

  boolean allowExit() {
    return !orders.hasDraft() || app.confirm("Discard the unsaved order draft?");
  }

  @FXML
  private void logout() {
    if (allowExit()) app.login(false);
  }

  private Node accountForm() {
    TextField username = new TextField();
    username.setId("newUsername");
    PasswordField password = new PasswordField();
    password.setId("newPassword");
    PasswordField confirm = new PasswordField();
    confirm.setId("repeatPassword");
    CheckBox admin = new CheckBox("Administrator privileges");
    Button create =
        button(
            "Create account",
            "addAccount",
            "primary",
            () -> {
              String name = username.getText(), pass = password.getText();
              boolean elevated = admin.isSelected();
              if (!pass.equals(confirm.getText())) {
                app.error("The passwords do not match.");
                return;
              }
              app.work(
                  () -> accounts.create(user, name, pass, elevated),
                  saved -> {
                    username.clear();
                    password.clear();
                    confirm.clear();
                    admin.setSelected(false);
                    app.message("Account created for " + saved.name() + ".");
                  });
            });
    Label hint =
        label(
            "Staff can manage customers, deliveries and orders. Only administrators can delete"
                + " orders and manage the menu, staff, suppliers and accounts.",
            "muted");
    hint.setWrapText(true);
    VBox card =
        new VBox(
            14,
            label("New account", "subtitle"),
            hint,
            box("Username", username),
            box("Password  ·  8–128 characters", password),
            box("Confirm password", confirm),
            admin,
            create);
    card.setMaxWidth(480);
    card.setMaxHeight(Region.USE_PREF_SIZE);
    card.getStyleClass().add("card");
    return scroll(new StackPane(card));
  }
}
