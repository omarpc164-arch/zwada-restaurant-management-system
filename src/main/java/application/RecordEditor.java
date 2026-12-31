package application;

import static application.Catalog.*;
import static application.Directory.*;
import static application.Ui.*;

import java.io.*;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.*;
import javafx.collections.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;

/** Shared list/detail behavior for the eleven directories in the ER model. */
final class RecordEditor {
  private final Main app;
  private final Catalog catalog;
  private final Directory directory;
  private final HBox root = new HBox(15);
  private final TableView<Row> table = new TableView<>();
  private final TextField filter = new TextField();
  private final List<Control> inputs = new ArrayList<>();
  private final Label title = label("New record", "subtitle");
  private final Label count = label("", "muted");
  private final Button save = button("Add", "saveRecord", "primary", this::save);
  private final Button delete = button("Delete", "deleteRecord", "danger", this::delete);
  private final ImageView picture = new ImageView();
  private byte[] photo;
  private Row editing;
  private Page page;

  RecordEditor(Main app, Catalog catalog, Directory directory) {
    this.app = app;
    this.catalog = catalog;
    this.directory = directory;
    table.setId("records");
    table.setPlaceholder(label("No matching records", "muted"));
    tableWidth(table, 65 + 98 * directory.fields.size());
    column(table, "ID", 52, Row::id);
    for (int i = 0; i < directory.fields.size(); i++) {
      int index = i;
      Field f = directory.fields.get(i);
      if (f.lookup() != null)
        column(table, f.label(), 145, r -> page.display(f, r.data().get(index)));
      else column(table, f.label(), 120, r -> r.data().get(index));
    }
    if (directory == SECTIONS) column(table, "Workers", 80, Row::workers);
    filter.setId("search");
    filter.setPromptText("Search " + directory.title.toLowerCase(Locale.ROOT) + "…");
    HBox.setHgrow(filter, Priority.ALWAYS);
    filter.textProperty().addListener((obs, old, value) -> filter());
    VBox list = new VBox(12, row(filter, count), table);
    list.setMinWidth(310);
    VBox.setVgrow(table, Priority.ALWAYS);
    HBox.setHgrow(list, Priority.ALWAYS);
    ScrollPane pane = scroll(form());
    pane.setPrefWidth(333);
    pane.setMinWidth(290);
    pane.setMaxWidth(350);
    root.getChildren().addAll(list, pane);
    table.getSelectionModel().selectedItemProperty().addListener((obs, old, row) -> edit(row));
    edit(null);
  }

  Node view() {
    return root;
  }

  void reload() {
    load("");
  }

  private void load(String note) {
    app.work(
        () -> catalog.load(directory),
        data -> {
          page = data;
          table.getSelectionModel().clearSelection();
          for (int i = 0; i < inputs.size(); i++) {
            Field field = directory.fields.get(i);
            if (field.lookup() != null && inputs.get(i) instanceof ComboBox<?> c)
              install(c, page.references().get(field.lookup()).values());
          }
          filter();
          edit(null);
          table.refresh();
          String missing =
              directory.fields.stream()
                  .filter(f -> f.lookup() != null && page.references().get(f.lookup()).isEmpty())
                  .map(Field::label)
                  .findFirst()
                  .orElse(null);
          app.message(missing != null ? "Add a related record first — " + missing + "." : note);
        });
  }

  @SuppressWarnings("unchecked")
  private static void install(ComboBox<?> control, Collection<Choice> choices) {
    ((ComboBox<Choice>) control).getItems().setAll(choices);
  }

  private void filter() {
    if (page == null) return;
    String query = filter.getText().toLowerCase(Locale.ROOT).strip();
    List<Row> matches =
        page.rows().stream()
            .filter(
                r -> {
                  if (Integer.toString(r.id()).contains(query)) return true;
                  for (int i = 0; i < r.data().size(); i++)
                    if (page.display(directory.fields.get(i), r.data().get(i))
                        .toLowerCase(Locale.ROOT)
                        .contains(query)) return true;
                  return false;
                })
            .toList();
    table.getSelectionModel().clearSelection();
    table.setItems(FXCollections.observableArrayList(matches));
    table.sort();
    count.setText(matches.size() + " records");
  }

  private VBox form() {
    VBox form =
        new VBox(
            11,
            row(
                title,
                spacer(),
                button(
                    "New",
                    "newRecord",
                    "secondary",
                    () -> {
                      table.getSelectionModel().clearSelection();
                      edit(null);
                      app.message("");
                    })));
    form.getStyleClass().add("card");
    for (Field field : directory.fields) {
      Control input =
          switch (field.kind()) {
            case REF -> combo(field.column(), List.<Choice>of());
            case CHOICE -> combo(field.column(), field.options());
            case DATE -> date(field.column());
            default -> new TextField();
          };
      input.setId(field.column());
      inputs.add(input);
      form.getChildren()
          .add(box(field.label() + (field.kind() == Kind.OPTIONAL ? " (optional)" : ""), input));
    }
    if (directory == MEALS) {
      picture.setFitWidth(108);
      picture.setFitHeight(70);
      picture.setPreserveRatio(true);
      form.getChildren()
          .addAll(
              row(
                  button("Choose photo", "choosePhoto", "secondary", this::choosePhoto),
                  button("Clear", "clearPhoto", "secondary", () -> showPhoto(null))),
              picture);
    }
    form.getChildren().add(row(save, delete));
    return form;
  }

  private void edit(Row row) {
    editing = row;
    title.setText(row == null ? "New record" : "Record #" + row.id());
    save.setText(row == null ? "Add" : "Save changes");
    show(delete, row != null);
    for (int i = 0; i < inputs.size(); i++) {
      Object value = row == null ? null : row.data().get(i);
      Control input = inputs.get(i);
      Field field = directory.fields.get(i);
      if (input instanceof TextField text) text.setText(Objects.toString(value, ""));
      else if (input instanceof DatePicker date)
        date.setValue(row == null ? LocalDate.now() : (LocalDate) value);
      else if (input instanceof ComboBox<?> combo) {
        Object selected =
            value != null && field.lookup() != null
                ? page.references().get(field.lookup()).get(value)
                : value;
        if (selected == null) combo.getSelectionModel().clearSelection();
        else combo.getSelectionModel().select(combo.getItems().indexOf(selected));
      }
    }
    if (directory == MEALS) {
      showPhoto(null);
      if (row != null) {
        save.setDisable(true);
        app.work(
            () -> catalog.photo(row),
            bytes -> {
              showPhoto(bytes);
              save.setDisable(false);
            });
      } else save.setDisable(false);
    }
  }

  private void choosePhoto() {
    FileChooser picker = new FileChooser();
    picker
        .getExtensionFilters()
        .add(new FileChooser.ExtensionFilter("PNG or JPEG", "*.png", "*.jpg", "*.jpeg"));
    File file = picker.showOpenDialog(app.stage());
    if (file == null) return;
    app.work(
        () -> {
          try (InputStream in = Files.newInputStream(file.toPath())) {
            byte[] bytes = in.readNBytes(MAX_PHOTO + 1);
            if (bytes.length > MAX_PHOTO)
              throw new IllegalArgumentException("Choose an image up to 2 MB.");
            return bytes;
          }
        },
        this::showPhoto);
  }

  private void showPhoto(byte[] bytes) {
    Image image =
        bytes == null ? null : new Image(new ByteArrayInputStream(bytes), 216, 140, true, true);
    if (image != null && image.isError()) {
      app.error("Choose a valid PNG or JPEG.");
      return;
    }
    photo = bytes;
    picture.setImage(image);
    show(picture, image != null);
  }

  private List<Object> values() {
    List<Object> values = new ArrayList<>();
    for (Control input : inputs) {
      if (input instanceof TextField text) values.add(text.getText());
      else if (input instanceof DatePicker date) values.add(date.getValue());
      else if (input instanceof ComboBox<?> combo) {
        Object selected = combo.getValue();
        values.add(selected instanceof Choice c ? c.id() : selected);
      }
    }
    return values;
  }

  private void save() {
    List<Object> draft = values();
    Row row = editing;
    byte[] image = photo;
    app.work(
        () -> catalog.save(directory, row, draft, image),
        id -> {
          filter.clear();
          load("Saved record #" + id + ".");
        });
  }

  private void delete() {
    Row row = editing;
    String extra =
        switch (directory) {
          case SUPPLIERS, EMPLOYEES -> " Its phone numbers will also be deleted.";
          case MEALS -> " Its categories will also be deleted.";
          default -> "";
        };
    if (row != null && app.confirm("Delete record #" + row.id() + "?" + extra)) {
      app.work(
          () -> {
            catalog.delete(directory, row);
            return row.id();
          },
          id -> load("Deleted record #" + id + "."));
    }
  }
}
