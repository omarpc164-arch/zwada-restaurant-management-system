package application;

import java.io.*;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;

final class Ui {
  private Ui() {}

  static Parent fxml(String name, Object controller) {
    FXMLLoader loader =
        new FXMLLoader(Objects.requireNonNull(Ui.class.getResource(name + ".fxml")));
    loader.setController(controller);
    try {
      return loader.load();
    } catch (IOException e) {
      throw new IllegalStateException("Unable to load " + name, e);
    }
  }

  static Label label(String text, String style) {
    Label label = new Label(text);
    label.getStyleClass().add(style);
    if (style.equals("field-label")) label.setMinWidth(Region.USE_PREF_SIZE);
    return label;
  }

  static Button button(String text, String id, String style, Runnable action) {
    Button b = new Button(text);
    b.setId(id);
    b.getStyleClass().add(style);
    b.setOnAction(e -> action.run());
    return b;
  }

  static Region spacer() {
    Region r = new Region();
    HBox.setHgrow(r, Priority.ALWAYS);
    return r;
  }

  static HBox row(Node... nodes) {
    HBox row = new HBox(9, nodes);
    row.setAlignment(Pos.CENTER_LEFT);
    return row;
  }

  static VBox box(String label, Control input) {
    input.setMaxWidth(Double.MAX_VALUE);
    VBox box = new VBox(5, label(label, "field-label"), input);
    HBox.setHgrow(box, Priority.ALWAYS);
    return box;
  }

  static <T> ComboBox<T> combo(String id, Collection<T> items) {
    ComboBox<T> c = new ComboBox<>();
    c.setId(id);
    c.setMinWidth(70);
    c.setVisibleRowCount(9);
    c.getItems().setAll(items);
    return c;
  }

  static DatePicker date(String id) {
    DatePicker picker = new DatePicker(LocalDate.now());
    picker.setId(id);
    picker.setEditable(false);
    picker.setMinWidth(105);
    return picker;
  }

  static <T, V> void column(
      TableView<T> table, String caption, double width, Function<T, V> value) {
    TableColumn<T, V> col = new TableColumn<>(caption);
    col.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(value.apply(c.getValue())));
    col.setPrefWidth(width);
    col.setMinWidth(Math.min(width, 65));
    table.getColumns().add(col);
  }

  static <T> void tableWidth(TableView<T> table, int threshold) {
    // Use a horizontal scrollbar instead of hiding amounts on narrow layouts.
    table
        .widthProperty()
        .addListener(
            (obs, old, width) ->
                table.setColumnResizePolicy(
                    width.doubleValue() < threshold
                        ? TableView.UNCONSTRAINED_RESIZE_POLICY
                        : TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN));
  }

  static ScrollPane scroll(Node content) {
    ScrollPane pane = new ScrollPane(content);
    pane.setFitToWidth(true);
    pane.setFitToHeight(true);
    return pane;
  }

  static void show(Node node, boolean visible) {
    node.setVisible(visible);
    node.setManaged(visible);
  }
}
