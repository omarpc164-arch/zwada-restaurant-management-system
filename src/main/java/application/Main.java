package application;

import static application.Ui.*;

import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javafx.application.*;
import javafx.fxml.FXML;
import javafx.geometry.Rectangle2D;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.*;

public final class Main extends Application {
  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(r -> new Thread(r, "zwada-db"));
  private final BorderPane root = new BorderPane();
  private final Label status = label("Opening database…", "status");
  private Stage stage;
  private DBConnection db;
  private Accounts accounts;
  private boolean setup;
  private DashboardController dashboard;
  @FXML private Label loginHeading, loginHelp, mode;
  @FXML private TextField username;
  @FXML private PasswordField password, confirmPassword;
  @FXML private VBox confirmation;
  @FXML private Button enter;

  public Main() {}

  Main(DBConnection database) {
    db = database;
  }

  @Override
  public void start(Stage primary) {
    stage = primary;
    status.setWrapText(true);
    status.setMaxWidth(Double.MAX_VALUE);
    status.setId("status");
    root.setBottom(status);
    root.setCenter(new ProgressIndicator());
    Rectangle2D screen = Screen.getPrimary().getVisualBounds();
    Scene scene =
        new Scene(
            root, Math.min(1220, screen.getWidth() - 40), Math.min(780, screen.getHeight() - 70));
    scene
        .getStylesheets()
        .add(Objects.requireNonNull(getClass().getResource("application.css")).toExternalForm());
    stage.setScene(scene);
    stage.setTitle("Zwada  •  Restaurant Manager");
    stage.setMinWidth(Math.min(940, screen.getWidth() - 16));
    stage.setMinHeight(Math.min(610, screen.getHeight() - 40));
    stage.setOnCloseRequest(
        e -> {
          if (busy() || (dashboard != null && !dashboard.allowExit())) e.consume();
        });
    stage.show();
    connect();
  }

  private void connect() {
    root.setCenter(button("Retry database connection", "retry", "secondary", this::connect));
    work(
        () -> {
          if (db == null) db = DBConnection.configured();
          db.initialize();
          accounts = new Accounts(db);
          return accounts.firstRun();
        },
        this::login);
  }

  void login(boolean first) {
    setup = first;
    dashboard = null;
    root.setCenter(fxml("Login", this));
    mode.setText(db.mode().toUpperCase(Locale.ROOT));
    loginHeading.setText(first ? "Set up your restaurant" : "Welcome back");
    loginHelp.setText(
        first
            ? "Create the first administrator account. Use at least 8 characters for your password."
            : "Sign in to manage your shift.");
    enter.setText(first ? "Create administrator" : "Sign in");
    show(confirmation, first);
    message("");
    username.requestFocus();
  }

  @FXML
  private void signIn() {
    String name = username.getText();
    String pass = password.getText();
    if (setup && !pass.equals(confirmPassword.getText())) {
      error("The passwords do not match.");
      return;
    }
    password.clear();
    confirmPassword.clear();
    work(
        () -> setup ? accounts.bootstrap(name, pass) : accounts.login(name, pass),
        user -> {
          dashboard = new DashboardController(this, db, accounts, user);
          Region shell = (Region) fxml("Dashboard", dashboard);
          shell.setMinWidth(915);
          root.setCenter(scroll(shell));
          dashboard.open();
        });
  }

  Stage stage() {
    return stage;
  }

  boolean busy() {
    return root.isDisable();
  }

  void message(String text) {
    status.setText(text);
    status.getStyleClass().remove("error");
  }

  void error(String text) {
    message(text);
    status.getStyleClass().add("error");
  }

  boolean confirm(String question) {
    Alert alert =
        new Alert(Alert.AlertType.CONFIRMATION, question, ButtonType.CANCEL, ButtonType.OK);
    alert.initOwner(stage);
    alert.setHeaderText(null);
    alert.setTitle("Confirm change");
    return alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
  }

  /**
   * Serialize database and file work away from the JavaFX thread. Never report success before
   * commit.
   */
  <T> void work(Callable<T> operation, Consumer<T> success) {
    if (busy()) throw new IllegalStateException("Operation already in progress");
    root.setDisable(true);
    root.setCursor(Cursor.WAIT);
    message("Working…");
    worker.submit(
        () -> {
          try {
            T data = operation.call();
            Platform.runLater(
                () -> {
                  ready();
                  try {
                    success.accept(data);
                  } catch (RuntimeException e) {
                    report(e);
                  }
                });
          } catch (Exception e) {
            Platform.runLater(
                () -> {
                  ready();
                  report(e);
                });
          }
        });
  }

  private void ready() {
    root.setDisable(false);
    root.setCursor(Cursor.DEFAULT);
    message("");
  }

  void report(Exception e) {
    if (e instanceof IllegalArgumentException) {
      error(e.getMessage());
      return;
    }
    if (e instanceof SQLException sql) {
      String state = Objects.toString(sql.getSQLState(), "");
      if (state.equals("Z0001")) error(sql.getMessage());
      else if (state.equals("23505") || sql.getErrorCode() == 1062)
        error("A matching record already exists.");
      else if (state.startsWith("23"))
        error("A linked record is missing or still in use. Check related records.");
      else if (state.startsWith("40"))
        error("Another user is making changes. Refresh and try again.");
      else
        error(
            "Database unavailable or incompatible. Check the settings and close other local copies."
                + " SQL "
                + state
                + " / "
                + sql.getErrorCode());
    } else if (e instanceof java.io.IOException)
      error("Cannot read or write the file. Check the folder and permissions.");
    else {
      error("Unable to complete this action. See the application console.");
      e.printStackTrace();
    }
  }

  @Override
  public void stop() {
    worker.execute(
        () -> {
          try {
            if (db != null) db.close();
          } catch (SQLException e) {
            System.err.println("Close failed. SQL " + e.getSQLState());
          }
        });
    worker.shutdown();
  }
}
