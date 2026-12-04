package taskweave.ui;

import java.util.ArrayList;
import java.util.List;

import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.Separator;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import taskweave.model.FixedTask;
import taskweave.model.PerUnitTask;
import taskweave.model.Task;
import taskweave.model.Workflow;

public class TaskEditorPane extends VBox {

    private static final String NONE = "(no dependency)";
    private static final String FIXED = "Fixed minutes";
    private static final String PER_UNIT = "Per unit";

    private final MainApp app;

    private final TableView<Task> table = new TableView<>();
    // key for remembering each column's starting width (see fitColumnsToText)
    private static final String START_WIDTH = "startWidth";
    // space for the cell's left/right padding and the column border, so the last letter isn't cut
    private static final double CELL_PADDING = 24;
    private final TextField nameField = new TextField();
    private final ComboBox<String> typeBox = new ComboBox<>();
    private final TextField minutesField = new TextField();
    private final TextField unitsField = new TextField();
    private final TextField perUnitField = new TextField();
    private final HBox durationRow = new HBox(6);
    private final ComboBox<String> prereqBox = new ComboBox<>();
    private final ComboBox<String> linkTaskBox = new ComboBox<>();
    private final ComboBox<String> linkPrereqBox = new ComboBox<>();
    private final Label error = new Label();

    // the same form is used to add a task and to edit one
    private final Label formTitle = new Label("Add a task");
    private final Button addBtn = new Button("Add task");
    private final Button cancelBtn = new Button("Cancel");
    // name of the task being edited, null when the form is adding a new task
    private String editingName = null;

    public TaskEditorPane(MainApp app) {
        this.app = app;
        setSpacing(8);
        setPadding(new Insets(10));
        setPrefWidth(380);

        Label title = new Label("Tasks");
        title.setStyle("-fx-font-weight: bold;");

        TableColumn<Task, String> nameCol = new TableColumn<>("Name");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getName()));
        nameCol.setPrefWidth(110);
        nameCol.setCellFactory(col -> new FullTextCell());
        TableColumn<Task, String> typeCol = new TableColumn<>("Type");
        typeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getType()));
        typeCol.setPrefWidth(75);
        TableColumn<Task, String> minCol = new TableColumn<>("Min");
        minCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getDuration())));
        minCol.setPrefWidth(45);
        TableColumn<Task, String> preCol = new TableColumn<>("Depends on");
        preCol.setCellValueFactory(c -> new SimpleStringProperty(String.join(", ", c.getValue().getPrerequisites())));
        preCol.setPrefWidth(120);
        // hovering a cell also shows its whole text
        preCol.setCellFactory(col -> new FullTextCell());
        table.getColumns().add(nameCol);
        table.getColumns().add(typeCol);
        table.getColumns().add(minCol);
        table.getColumns().add(preCol);
        // tall enough for about 11 rows, so the 9-task CI pipeline sample fits without scrolling
        // (any taller and the left panel needs its own scroll bar in the 1200x800 window)
        table.setPrefHeight(300);
        table.setPlaceholder(new Label("No tasks yet"));

        Button deleteBtn = new Button("Delete selected task");
        deleteBtn.setOnAction(e -> deleteSelected());
        Button editBtn = new Button("Edit selected task");
        editBtn.setOnAction(e -> editSelected());

        nameField.setPromptText("Task name, e.g. Plate food");
        typeBox.getItems().addAll(FIXED, PER_UNIT);
        typeBox.setValue(FIXED);
        typeBox.setOnAction(e -> updateDurationFields());
        minutesField.setPromptText("Minutes");
        unitsField.setPromptText("Units");
        perUnitField.setPromptText("Minutes per unit");
        prereqBox.setPromptText("Depends on");
        // one button for both modes: "Add task" adds, "Save changes" saves the edit
        addBtn.setOnAction(e -> {
            if (editingName == null) {
                addTask();
            } else {
                saveEdit();
            }
        });
        cancelBtn.setOnAction(e -> stopEditing());
        // only shown while editing; managed=false so the hidden button takes no space
        cancelBtn.setVisible(false);
        cancelBtn.setManaged(false);

        linkTaskBox.setPromptText("Task");
        linkPrereqBox.setPromptText("Must wait for");
        keepPromptText(prereqBox);
        keepPromptText(linkTaskBox);
        keepPromptText(linkPrereqBox);
        Button linkBtn = new Button("Link");
        linkBtn.setOnAction(e -> link());
        Button unlinkBtn = new Button("Unlink");
        unlinkBtn.setOnAction(e -> unlink());

        error.setTextFill(Color.web("#c62828"));
        error.setWrapText(true);

        getChildren().addAll(
                title, table, new HBox(6, deleteBtn, editBtn),
                new Separator(),
                formTitle, nameField, typeBox, durationRow, prereqBox, new HBox(6, addBtn, cancelBtn),
                new Separator(),
                new Label("Add or remove a dependency"),
                new HBox(6, linkTaskBox, new Label("waits for"), linkPrereqBox),
                new HBox(6, linkBtn, unlinkBtn),
                error);
        updateDurationFields();
    }

    // called by MainApp after every change
    public void refresh(Workflow w) {
        table.getItems().setAll(w.getTasks());
        fitColumnsToText();
        List<String> names = new ArrayList<>();
        for (Task t : w.getTasks()) {
            names.add(t.getName());
        }
        List<String> withNone = new ArrayList<>();
        withNone.add(NONE);
        withNone.addAll(names);
        prereqBox.getItems().setAll(withNone);
        linkTaskBox.getItems().setAll(names);
        linkPrereqBox.getItems().setAll(names);
        // the task being edited is gone (deleted, Undo, New, Sample or Open), so stop editing it
        if (editingName != null && !w.contains(editingName)) {
            stopEditing();
        }
    }

    // make every column wide enough for its longest text, so nothing is cut off with "..."
    // (e.g. "Unit tests A, Unit tests B, Unit tests C"); when the columns are wider than the table,
    // the table's own horizontal scroll bar lets the user scroll right to read the rest.
    // a column never gets narrower than the width it was given in the constructor
    private void fitColumnsToText() {
        Font cellFont = Font.getDefault();
        Font headerFont = Font.font(cellFont.getFamily(), FontWeight.BOLD, cellFont.getSize());
        for (TableColumn<Task, ?> col : table.getColumns()) {
            // remember the starting width once, the first time this runs
            if (!col.getProperties().containsKey(START_WIDTH)) {
                col.getProperties().put(START_WIDTH, col.getPrefWidth());
            }
            double widest = textWidth(col.getText(), headerFont);
            for (Task t : table.getItems()) {
                Object value = col.getCellData(t);
                if (value != null) {
                    widest = Math.max(widest, textWidth(value.toString(), cellFont));
                }
            }
            double start = (Double) col.getProperties().get(START_WIDTH);
            col.setPrefWidth(Math.max(start, widest + CELL_PADDING));
        }
    }

    private static double textWidth(String s, Font font) {
        Text t = new Text(s);
        t.setFont(font);
        return t.getLayoutBounds().getWidth();
    }

    // fix: a ComboBox only shows its prompt text before anything is picked,
    // once a value was picked and then cleared (setValue(null) after "Add task", or refresh() replacing the items),
    // the box turns blank instead of showing "Depends on" / "Task" / "Must wait for" again
    // so replace the button cell (the part that shows the current value) with one that falls back to the prompt text
    private static void keepPromptText(ComboBox<String> box) {
        box.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);  // keep the normal ListCell behavior first
                if (empty || item == null) {
                    // nothing picked: show the prompt in gray, like the default prompt text
                    setText(box.getPromptText());
                    setTextFill(Color.GRAY);
                } else {
                    setText(item);
                    setTextFill(Color.BLACK);
                }
            }
        });
    }

    // show "Minutes" for a fixed task, or "Units x Minutes per unit" for a per-unit task
    private void updateDurationFields() {
        // PER_UNIT.equals(...) instead of getValue().equals(...): no NullPointerException if nothing is picked
        if (PER_UNIT.equals(typeBox.getValue())) {
            durationRow.getChildren().setAll(unitsField, new Label("x"), perUnitField);
        } else {
            durationRow.getChildren().setAll(minutesField);
        }
    }

    private void addTask() {
        error.setText("");  // clear the old error message first
        String name = nameField.getText().trim();
        // validation: check here first to show a short message next to the form,
        // the model checks the same things again in case another class calls it
        if (name.isEmpty()) {
            error.setText("Enter a task name");
            return;
        }
        if (app.getWorkflow().contains(name)) {
            error.setText("That name is already taken");
            return;
        }

        Task task;
        try {
            task = buildTask(name);
            String pre = prereqBox.getValue();
            if (pre != null && !pre.equals(NONE)) {
                task.addPrerequisite(pre);
            }
        } catch (IllegalArgumentException ex) {
            error.setText(ex.getMessage());
            return;
        }

        // a lambda can only use variables that never change after being set (effectively final),
        // task is assigned inside the try, so copy it into a new variable first
        Task newTask = task;
        // only clear the form when the task was really added, so the user can fix a typo otherwise
        if (app.applyChange("Added " + name, w -> w.addTask(newTask))) {
            clearForm();
        }
    }

    // make a FixedTask or a PerUnitTask from the form, throws with a message if a number is wrong
    // (used by both Add task and Save changes)
    private Task buildTask(String name) {
        if (PER_UNIT.equals(typeBox.getValue())) {
            return new PerUnitTask(name, readPositive(unitsField, "Units"), readPositive(perUnitField, "Minutes per unit"));
        }
        return new FixedTask(name, readPositive(minutesField, "Minutes"));
    }

    // fill the form with the selected task, and switch the form to edit mode
    private void editSelected() {
        error.setText("");
        Task selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            error.setText("Select a task in the table first");
            return;
        }
        clearForm();
        nameField.setText(selected.getName());
        // instanceof: the form needs units and minutes per unit, which only PerUnitTask has
        if (selected instanceof PerUnitTask p) {
            typeBox.setValue(PER_UNIT);
            unitsField.setText(String.valueOf(p.getUnits()));
            perUnitField.setText(String.valueOf(p.getMinutesPerUnit()));
        } else {
            typeBox.setValue(FIXED);
            minutesField.setText(String.valueOf(selected.getDuration()));
        }
        updateDurationFields();

        editingName = selected.getName();
        formTitle.setText("Edit " + editingName + " (its links are kept)");
        addBtn.setText("Save changes");
        cancelBtn.setVisible(true);
        cancelBtn.setManaged(true);
    }

    private void saveEdit() {
        error.setText("");
        String name = nameField.getText().trim();
        if (name.isEmpty()) {
            error.setText("Enter a task name");
            return;
        }
        // keeping the same name is fine, only another task's name is taken
        if (!name.equals(editingName) && app.getWorkflow().contains(name)) {
            error.setText("That name is already taken");
            return;
        }

        Task old = app.getWorkflow().getTask(editingName);
        Task task;
        try {
            task = buildTask(name);
            // a new Task object starts with no prerequisites, so copy the old ones over
            for (String p : old.getPrerequisites()) {
                task.addPrerequisite(p);
            }
            // a dependency picked in the box is added on top of the old ones
            String pre = prereqBox.getValue();
            if (pre != null && !pre.equals(NONE)) {
                task.addPrerequisite(pre);
            }
        } catch (IllegalArgumentException ex) {
            error.setText(ex.getMessage());
            return;
        }

        String oldName = editingName;
        Task updated = task;
        if (app.applyChange("Updated " + name, w -> w.replaceTask(oldName, updated))) {
            stopEditing();
        }
    }

    // back to "Add a task" mode with an empty form
    private void stopEditing() {
        editingName = null;
        formTitle.setText("Add a task");
        addBtn.setText("Add task");
        cancelBtn.setVisible(false);
        cancelBtn.setManaged(false);
        clearForm();
    }

    private void clearForm() {
        nameField.clear();
        minutesField.clear();
        unitsField.clear();
        perUnitField.clear();
        prereqBox.setValue(null);
    }

    // read a whole number > 0 from a text field, or throw with a message for the error label
    private int readPositive(TextField field, String label) {
        int value;      // declared outside of try, so it can be used after the try catch block
        try {
            value = Integer.parseInt(field.getText().trim());
        } catch (NumberFormatException e) {
            // e.g. "", "abc", "2.5", or a number too big for int (> 2,147,483,647)
            throw new IllegalArgumentException(label + " must be a whole number");
        }
        if (value <= 0) {
            throw new IllegalArgumentException(label + " must be greater than 0");
        }
        return value;
    }

    private void deleteSelected() {
        error.setText("");
        Task selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            error.setText("Select a task in the table first");
            return;
        }
        String name = selected.getName();
        app.applyChange("Deleted " + name, w -> w.removeTask(name));
    }

    private void link() {
        error.setText("");
        String task = linkTaskBox.getValue();
        String pre = linkPrereqBox.getValue();
        if (task == null || pre == null) {
            error.setText("Pick both tasks first");
            return;
        }
        app.applyChange(task + " now waits for " + pre, w -> w.addDependency(task, pre));
    }

    private void unlink() {
        error.setText("");
        String task = linkTaskBox.getValue();
        String pre = linkPrereqBox.getValue();
        if (task == null || pre == null) {
            error.setText("Pick both tasks first");
            return;
        }
        Task t = app.getWorkflow().getTask(task);
        if (t == null || !t.getPrerequisites().contains(pre)) {
            error.setText(task + " does not wait for " + pre);
            return;
        }
        app.applyChange(task + " no longer waits for " + pre, w -> w.removeDependency(task, pre));
    }

    // a table cell that shows its whole text in a tooltip when the mouse is over it
    // (used for the Name and Depends on columns, which can hold long text)
    private static class FullTextCell extends TableCell<Task, String> {
        @Override
        protected void updateItem(String text, boolean empty) {
            super.updateItem(text, empty);
            // cells are reused while scrolling, so an empty cell must clear the old text and tooltip
            if (empty || text == null || text.isEmpty()) {
                setText(null);
                setTooltip(null);
            } else {
                setText(text);
                setTooltip(new Tooltip(text));
            }
        }
    }
}
