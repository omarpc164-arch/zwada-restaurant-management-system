package application;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.image.WritableImage;
import javafx.stage.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;

/** Real JavaFX controls with Monocle. Runs in memory and never touches the user's database. */
class DesktopTest {
  private Main app;
  private Stage stage;
  private final Queue<Throwable> failures = new ConcurrentLinkedQueue<>();

  private static <T> T fx(Callable<T> task) throws Exception {
    FutureTask<T> future = new FutureTask<>(task);
    Platform.runLater(future);
    return future.get(20, TimeUnit.SECONDS);
  }

  private void idle() throws Exception {
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
    while (fx(app::busy)) {
      if (System.nanoTime() >= end) fail("UI did not settle");
      Thread.sleep(20);
    }
    fx(
        () -> {
          Parent root = stage.getScene().getRoot();
          root.applyCss();
          root.layout();
          return null;
        });
    if (!failures.isEmpty()) fail(failures.peek());
  }

  private <T extends Node> T node(String id, Class<T> type) {
    Node node = stage.getScene().lookup("#" + id);
    assertNotNull(node, "Missing #" + id + " on " + stage.getTitle());
    return type.cast(node);
  }

  private void click(String id) throws Exception {
    fx(
        () -> {
          Button b = node(id, Button.class);
          assertFalse(b.isDisabled(), id);
          b.fire();
          return null;
        });
    idle();
  }

  private void input(String id, String value) throws Exception {
    fx(
        () -> {
          node(id, TextField.class).setText(value);
          return null;
        });
  }

  private void choose(String id, int index) throws Exception {
    fx(
        () -> {
          node(id, ComboBox.class).getSelectionModel().select(index);
          return null;
        });
  }

  private void select(String id, int index) throws Exception {
    fx(
        () -> {
          node(id, TableView.class).getSelectionModel().select(index);
          return null;
        });
    idle();
  }

  private int size(String id) throws Exception {
    return fx(() -> node(id, TableView.class).getItems().size());
  }

  private String label(String id) throws Exception {
    return fx(() -> node(id, Label.class).getText());
  }

  private void tab(int index) throws Exception {
    fx(
        () -> {
          node("orderTabs", TabPane.class).getSelectionModel().select(index);
          return null;
        });
    idle();
  }

  private void capture(String filename) throws Exception {
    if (!Boolean.getBoolean("zwada.screenshots")) return;
    idle();
    WritableImage shot = fx(() -> stage.getScene().snapshot(null));
    int w = (int) shot.getWidth(), h = (int) shot.getHeight();
    BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++) out.setRGB(x, y, shot.getPixelReader().getArgb(x, y));
    Path path = Path.of("target", "screenshots", filename + ".png");
    Files.createDirectories(path.getParent());
    ImageIO.write(out, "png", path.toFile());
  }

  private void confirmAction(String id) throws Exception {
    fx(
        () -> {
          Platform.runLater(
              () -> {
                for (Window window : List.copyOf(Window.getWindows())) {
                  if (window.isShowing()
                      && window.getScene().getRoot() instanceof DialogPane dialog)
                    ((Button) dialog.lookupButton(ButtonType.OK)).fire();
                }
              });
          node(id, Button.class).fire();
          return null;
        });
    idle();
  }

  @Test
  void endToEnd() throws Exception {
    Platform.startup(() -> Platform.setImplicitExit(false));
    try {
      fx(
          () -> {
            Thread.currentThread()
                .setUncaughtExceptionHandler((thread, error) -> failures.add(error));
            app = new Main(DBConnection.local("mem:desktop"));
            stage = new Stage();
            app.start(stage);
            return null;
          });
      idle();
      capture("setup");
      String pass = UUID.randomUUID().toString();
      input("username", "manager");
      input("password", pass);
      input("confirmPassword", pass);
      click("enter");
      assertTrue(label("status").contains("Meals"), label("status"));
      capture("empty");
      click("nav_customers");
      input("customer_name", "Nour Demo");
      input("phone", "0590000000");
      input("location", "Birzeit");
      click("saveRecord");
      assertEquals(1, size("records"), label("status"));
      select("records", 0);
      input("location", "Birzeit, Main Street");
      click("saveRecord");
      assertEquals(1, size("records"), label("status"));
      input("search", "unlikely");
      assertEquals(0, size("records"));
      input("search", "");
      assertEquals(1, size("records"));
      click("nav_meals");
      for (String[] item :
          List.of(
              new String[] {"Classic burger", "Large", "0", "23.50"},
              new String[] {"Lemonade", "350 ml", "2", "6.00"},
              new String[] {"Fries", "Regular", "3", "8.75"})) {
        input("meal_name", item[0]);
        input("meal_size", item[1]);
        choose("meal_type", Integer.parseInt(item[2]));
        input("meal_price", item[3]);
        click("saveRecord");
        assertTrue(label("status").startsWith("Saved"), label("status"));
      }
      assertEquals(3, size("records"));
      select("records", 0);
      capture("menu");
      click("nav_categories");
      choose("meal_id", 0);
      input("category_desc", "Lunch");
      click("saveRecord");
      assertEquals(1, size("records"), label("status"));
      click("nav_orders");
      choose("customer", 0);
      choose("meal", 0);
      input("quantity", "0");
      click("addLine");
      assertEquals(0, size("cart"));
      input("quantity", "2");
      input("notes", "No onions");
      click("addLine");
      choose("meal", 1);
      click("addLine");
      choose("meal", 2);
      input("quantity", "2");
      input("notes", "Extra ice");
      click("addLine");
      assertEquals("67.75", label("total"));
      select("cart", 1);
      click("removeLine");
      assertEquals("59.00", label("total"));
      choose("meal", 1);
      click("addLine");
      select("cart", 2);
      input("quantity", "2");
      click("addLine");
      assertEquals("76.50", label("total"));
      input("paid", "80");
      assertEquals("Change  3.50", label("balance"));
      click("nav_jobs");
      click("nav_orders");
      assertEquals(3, size("cart"));
      fx(
          () -> {
            node("orderDate", DatePicker.class).setValue(LocalDate.of(2026, 12, 31));
            return null;
          });
      capture("orders");
      click("saveOrder");
      assertTrue(label("status").contains("Saved order"), label("status"));
      tab(1);
      assertEquals(1, size("history"));
      select("history", 0);
      click("editOrder");
      choose("orderStatus", 2);
      click("saveOrder");
      tab(1);
      assertEquals(1, size("history"));
      select("history", 0);
      capture("history");
      click("nav_jobs");
      input("job_name", "Courier");
      input("job_salary", "2400");
      click("saveRecord");
      assertEquals(1, size("records"), label("status"));
      click("nav_sections");
      input("section_name", "Delivery");
      click("saveRecord");
      click("nav_employees");
      input("fname", "Employee");
      input("lname", "Sample");
      choose("section_id", 0);
      choose("job_id", 0);
      fx(
          () -> {
            node("employment_date", DatePicker.class).setValue(LocalDate.of(2026, 1, 1));
            return null;
          });
      click("saveRecord");
      assertEquals(1, size("records"), label("status"));
      click("nav_staff_phones");
      choose("employee_id", 0);
      input("phone", "0590000001");
      click("saveRecord");
      select("records", 0);
      input("phone", "0590000002");
      click("saveRecord");
      assertEquals(1, size("records"), label("status"));
      click("nav_suppliers");
      input("supplier_name", "Supplier Demo");
      click("saveRecord");
      click("nav_supplier_phones");
      choose("supplier_id", 0);
      input("phone", "0590000003");
      click("saveRecord");
      assertEquals(1, size("records"), label("status"));
      click("nav_supplies");
      choose("supplier_id", 0);
      choose("section_id", 0);
      input("item", "Paper bags");
      input("quantity", "50");
      click("saveRecord");
      assertEquals(1, size("records"), label("status"));
      click("nav_deliveries");
      choose("order_id", 0);
      choose("employee_id", 0);
      choose("deliver_status", 0);
      fx(
          () -> {
            node("deliver_date", DatePicker.class).setValue(LocalDate.of(2026, 12, 31));
            return null;
          });
      click("saveRecord");
      assertEquals(1, size("records"), label("status"));
      select("records", 0);
      choose("deliver_status", 2);
      click("saveRecord");
      assertTrue(label("status").startsWith("Saved"), label("status"));
      select("records", 0);
      confirmAction("deleteRecord");
      assertEquals(0, size("records"));
      click("nav_orders");
      tab(1);
      select("history", 0);
      confirmAction("deleteOrder");
      assertEquals(0, size("history"), label("status"));
      for (Directory d : Directory.values()) {
        click("nav_" + d.name().toLowerCase(Locale.ROOT));
        assertEquals(d.title, label("pageTitle"));
        click("refresh");
      }
      click("nav_accounts");
      input("newUsername", "cashier");
      input("newPassword", pass);
      input("repeatPassword", pass);
      click("addAccount");
      assertTrue(label("status").contains("created"), label("status"));
      click("logout");
      capture("login");
      input("username", "cashier");
      input("password", pass);
      click("enter");
      assertTrue(label("identity").contains("Staff"));
      assertNull(fx(() -> stage.getScene().lookup("#nav_accounts")));
      fx(
          () -> {
            stage.setWidth(960);
            stage.setHeight(635);
            return null;
          });
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
      while (fx(() -> stage.getScene().getWidth()) > 965 && System.nanoTime() < deadline)
        Thread.sleep(30);
      idle();
      assertTrue(fx(() -> stage.getScene().getWidth()) <= 965);
      assertTrue(
          fx(
              () -> {
                Button save = node("saveOrder", Button.class);
                return save.localToScene(save.getBoundsInLocal()).getMaxY()
                    <= stage.getScene().getHeight();
              }));
      capture("small");
      fx(
          () -> {
            Platform.runLater(
                () -> {
                  for (Window window : List.copyOf(Window.getWindows())) {
                    if (!window.isShowing()
                        || !(window.getScene().getRoot() instanceof DialogPane dialog)) continue;
                    ((TextField) dialog.lookup("#quickName")).setText("Nour Demo");
                    ((TextField) dialog.lookup("#quickPhone")).setText("0590000004");
                    ((TextField) dialog.lookup("#quickLocation")).setText("Town");
                    ((Button) dialog.lookupButton(ButtonType.OK)).fire();
                  }
                });
            node("quickCustomer", Button.class).fire();
            return null;
          });
      idle();
      assertTrue(
          fx(() -> node("customer", ComboBox.class).getValue().toString()).contains("0590000004"));
      confirmAction("newOrder");
      click("logout");
      input("username", "manager");
      input("password", pass);
      click("enter");
      click("nav_meals");
      for (int i = 0; i < 3; i++) {
        select("records", 0);
        confirmAction("deleteRecord");
      }
      click("nav_orders");
      confirmAction("sampleMenu");
      assertEquals(3, fx(() -> node("meal", ComboBox.class).getItems().size()).intValue());
    } finally {
      fx(
          () -> {
            if (stage != null) stage.hide();
            if (app != null) app.stop();
            return null;
          });
      Platform.exit();
    }
  }
}
