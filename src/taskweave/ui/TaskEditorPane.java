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

// the left panel: a table of all tasks, a form to add or edit a task, and a row to link / unlink two tasks
// extends VBox (inheritance): the panel IS a VBox, so its parts are stacked from top to bottom
// this class only reads the form and checks the input, every real change is sent to MainApp.applyChange
// (so undo and redrawing the graph and schedule happen in one place)
public class TaskEditorPane extends VBox {

    // texts shown in the combo boxes (constants, so the same string is used when filling and when comparing)
    private static final String NONE = "(no dependency)";
    private static final String FIXED = "Fixed minutes";
    private static final String PER_UNIT = "Per unit";

    // the main window, used to read the current workflow and to apply changes
    private final MainApp app;

    // TableView<Task>: a table where each row is one Task object (generics: the table only holds Tasks)
    private final TableView<Task> table = new TableView<>();
    // key for remembering each column's starting width (see fitColumnsToText)
    private static final String START_WIDTH = "startWidth";
    // space for the cell's left/right padding and the column border, so the last letter isn't cut
    private static final double CELL_PADDING = 24;
    private final TextField nameField = new TextField();
    // ComboBox<String>: a drop-down list, the user picks one of its String items
    private final ComboBox<String> typeBox = new ComboBox<>();
    // fixed task: only minutesField; per-unit task: unitsField x perUnitField (e.g. Dumplings 4 x 5 min)
    private final TextField minutesField = new TextField();
    private final TextField unitsField = new TextField();
    private final TextField perUnitField = new TextField();
    // the row that holds the duration fields, its children are swapped by updateDurationFields()
    private final HBox durationRow = new HBox(6);
    // dependency picked while adding / editing a task
    private final ComboBox<String> prereqBox = new ComboBox<>();
    // the two boxes of the "waits for" row, e.g. Chop waits for Wash
    private final ComboBox<String> linkTaskBox = new ComboBox<>();
    private final ComboBox<String> linkPrereqBox = new ComboBox<>();
    // red text under the panel for input mistakes
    private final Label error = new Label();

    // the same form is used to add a task and to edit one
    private final Label formTitle = new Label("Add a task");
    private final Button addBtn = new Button("Add task");
    private final Button cancelBtn = new Button("Cancel");
    // name of the task being edited, null when the form is adding a new task
    private String editingName = null;

    // build every control once and put them in the panel; the data is filled in later by refresh()
    public TaskEditorPane(MainApp app) {
        this.app = app;
        setSpacing(8);                  // 8 px between the stacked parts
        setPadding(new Insets(10));     // 10 px of empty space on all four sides
        setPrefWidth(380);

        Label title = new Label("Tasks");
        title.setStyle("-fx-font-weight: bold;");

        // TableColumn<Task, String>: a column of a Task table that shows a String
        // setCellValueFactory: tells the column which value to show for each row
        // (the lambda gets c, c.getValue() is that row's Task; SimpleStringProperty wraps the String the way the table wants)
        TableColumn<Task, String> nameCol = new TableColumn<>("Name");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getName()));
        nameCol.setPrefWidth(110);
        // setCellFactory: tells the column which kind of cell to draw, here our own FullTextCell (with a tooltip)
        nameCol.setCellFactory(col -> new FullTextCell());
        // shows "FIXED" or "PER_UNIT" from getType()
        TableColumn<Task, String> typeCol = new TableColumn<>("Type");
        typeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getType()));
        typeCol.setPrefWidth(75);
        // polymorphism: getDuration() runs FixedTask's or PerUnitTask's version,
        // e.g. 10 for Chop, 4 x 5 = 20 for Dumplings; this code doesn't need to know which one
        TableColumn<Task, String> minCol = new TableColumn<>("Min");
        minCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getDuration())));
        minCol.setPrefWidth(45);
        // String.join(", ", list): all prerequisite names in one string, e.g. "Unit tests A, Unit tests B"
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
        // setPlaceholder: what the table shows when it has no rows
        table.setPlaceholder(new Label("No tasks yet"));

        // setOnAction(e -> ...): lambda that runs when the button is clicked
        Button deleteBtn = new Button("Delete selected task");
        deleteBtn.setOnAction(e -> deleteSelected());
        Button editBtn = new Button("Edit selected task");
        editBtn.setOnAction(e -> editSelected());

        // setPromptText: gray hint shown while the field is empty
        nameField.setPromptText("Task name, e.g. Plate food");
        typeBox.getItems().addAll(FIXED, PER_UNIT);
        typeBox.setValue(FIXED);    // start with a fixed task, the more common one
        // picking another type swaps the duration fields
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

        error.setTextFill(Color.web("#c62828"));    // red, so mistakes stand out
        error.setWrapText(true);                    // a long message goes to a new line instead of being cut

        // order here = order on screen, top to bottom
        // HBox(6, ...): put nodes in one row, 6 px between them; Separator: a thin line between sections
        getChildren().addAll(
                title, table, new HBox(6, deleteBtn, editBtn),
                new Separator(),
                formTitle, nameField, typeBox, durationRow, prereqBox, new HBox(6, addBtn, cancelBtn),
                new Separator(),
                new Label("Add or remove a dependency"),
                new HBox(6, linkTaskBox, new Label("waits for"), linkPrereqBox),
                new HBox(6, linkBtn, unlinkBtn),
                error);
        // fill durationRow for the first time (it starts empty)
        updateDurationFields();
    }

    // called by MainApp after every change
    // puts the workflow's tasks in the table and the task names in every combo box
    public void refresh(Workflow w) {
        // getItems() is an ObservableList: the table watches it, so setAll redraws the rows by itself
        table.getItems().setAll(w.getTasks());
        fitColumnsToText();
        // e.g. [Wash, Chop, Stir-fry, Rice, Soup]
        List<String> names = new ArrayList<>();
        for (Task t : w.getTasks()) {
            names.add(t.getName());
        }
        // the form's box also has "(no dependency)" at the top, so a dependency can be left out on purpose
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
        // the header text is bold, so measure it with a bold version of the same font
        Font cellFont = Font.getDefault();
        Font headerFont = Font.font(cellFont.getFamily(), FontWeight.BOLD, cellFont.getSize());
        // TableColumn<Task, ?>: ? (wildcard) means "any value type", so one loop works for every column
        for (TableColumn<Task, ?> col : table.getColumns()) {
            // remember the starting width once, the first time this runs
            // getProperties(): a small map every JavaFX node / column has for storing our own extra values
            if (!col.getProperties().containsKey(START_WIDTH)) {
                col.getProperties().put(START_WIDTH, col.getPrefWidth());
            }
            double widest = textWidth(col.getText(), headerFont);
            for (Task t : table.getItems()) {
                // getCellData(t): the value this column shows for row t (from its cell value factory)
                Object value = col.getCellData(t);
                if (value != null) {
                    widest = Math.max(widest, textWidth(value.toString(), cellFont));
                }
            }
            // the map stores Object, so cast back to Double
            double start = (Double) col.getProperties().get(START_WIDTH);
            col.setPrefWidth(Math.max(start, widest + CELL_PADDING));
        }
    }

    // how many pixels wide s is in this font
    // (a Text node that is never shown, only used to measure the text)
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
        // anonymous inner class: a subclass of ListCell<String> with no name, written right here,
        // because it is only needed in this one place
        box.setButtonCell(new ListCell<>() {
            // overriding updateItem: JavaFX calls it whenever the value shown in the cell changes
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);  // keep the normal ListCell behavior first
                if (empty || item == null) {
                    // nothing picked: show the prompt in gray, like the default prompt text
                    // (the inner class can use box because box never changes, it is effectively final)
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
            // setAll: replace whatever was in the row with these three nodes
            durationRow.getChildren().setAll(unitsField, new Label("x"), perUnitField);
        } else {
            durationRow.getChildren().setAll(minutesField);
        }
    }

    // read the form, build a new task and add it to the workflow ("Add task" button in add mode)
    private void addTask() {
        error.setText("");  // clear the old error message first
        // trim(): remove spaces at both ends, so "  Wash " and "Wash" are the same name
        String name = nameField.getText().trim();
        // validation: check here first to show a short message next to the form,
        // the model checks the same things again in case another class calls it
        if (name.isEmpty()) {
            error.setText("Enter a task name");
            return;
        }
        // validation: names must be unique, other tasks point to a task by its name
        if (app.getWorkflow().contains(name)) {
            error.setText("That name is already taken");
            return;
        }

        Task task;
        try {
            task = buildTask(name);
            String pre = prereqBox.getValue();
            // null = nothing picked; NONE = "(no dependency)" picked on purpose
            if (pre != null && !pre.equals(NONE)) {
                task.addPrerequisite(pre);
            }
        } catch (IllegalArgumentException ex) {
            // a wrong number (from readPositive) or a bad name / link (from the model), show its message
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
    // the return type is Task (the parent class), so both kinds can be returned (polymorphism)
    private Task buildTask(String name) {
        if (PER_UNIT.equals(typeBox.getValue())) {
            // e.g. Dumplings, units 4, minutes per unit 5
            return new PerUnitTask(name, readPositive(unitsField, "Units"), readPositive(perUnitField, "Minutes per unit"));
        }
        // e.g. Chop, 10 minutes
        return new FixedTask(name, readPositive(minutesField, "Minutes"));
    }

    // fill the form with the selected task, and switch the form to edit mode
    private void editSelected() {
        error.setText("");
        // getSelectionModel().getSelectedItem(): the Task in the row the user clicked, null if no row is selected
        Task selected = table.getSelectionModel().getSelectedItem();
        // validation: Edit needs a selected row
        if (selected == null) {
            error.setText("Select a task in the table first");
            return;
        }
        clearForm();
        nameField.setText(selected.getName());
        // instanceof: the form needs units and minutes per unit, which only PerUnitTask has
        // (instanceof PerUnitTask p also casts it into p in the same step)
        if (selected instanceof PerUnitTask p) {
            typeBox.setValue(PER_UNIT);
            unitsField.setText(String.valueOf(p.getUnits()));
            perUnitField.setText(String.valueOf(p.getMinutesPerUnit()));
        } else {
            typeBox.setValue(FIXED);
            minutesField.setText(String.valueOf(selected.getDuration()));
        }
        updateDurationFields();

        // remember the old name, saveEdit() needs it to find the task even if the user renames it
        editingName = selected.getName();
        formTitle.setText("Edit " + editingName + " (its links are kept)");
        addBtn.setText("Save changes");
        // show the Cancel button again (visible + managed, so it also takes its space back)
        cancelBtn.setVisible(true);
        cancelBtn.setManaged(true);
    }

    // build a new task from the form and put it in place of the one being edited ("Save changes" button)
    private void saveEdit() {
        error.setText("");
        String name = nameField.getText().trim();
        // validation: same name checks as addTask()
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

        // copies for the lambda below: editingName can change, and task was set inside the try
        String oldName = editingName;
        Task updated = task;
        // replaceTask keeps the task's place in input order and renames the links other tasks have to it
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

    // empty every field of the form (the task type is left as it was)
    private void clearForm() {
        nameField.clear();
        minutesField.clear();
        unitsField.clear();
        perUnitField.clear();
        prereqBox.setValue(null);   // null = nothing picked, the box shows "Depends on" again (see keepPromptText)
    }

    // read a whole number > 0 from a text field, or throw with a message for the error label
    // label is the field's name used in the message, e.g. "Units must be greater than 0"
    private int readPositive(TextField field, String label) {
        int value;      // declared outside of try, so it can be used after the try catch block
        try {
            value = Integer.parseInt(field.getText().trim());
        } catch (NumberFormatException e) {
            // e.g. "", "abc", "2.5", or a number too big for int (> 2,147,483,647)
            throw new IllegalArgumentException(label + " must be a whole number");
        }
        // validation: 0 or negative minutes / units make no sense
        if (value <= 0) {
            throw new IllegalArgumentException(label + " must be greater than 0");
        }
        return value;
    }

    // remove the task in the selected row ("Delete selected task" button)
    private void deleteSelected() {
        error.setText("");
        Task selected = table.getSelectionModel().getSelectedItem();
        // validation: Delete needs a selected row
        if (selected == null) {
            error.setText("Select a task in the table first");
            return;
        }
        String name = selected.getName();
        app.applyChange("Deleted " + name, w -> w.removeTask(name));
    }

    // make the first picked task wait for the second one, e.g. Chop waits for Wash ("Link" button)
    private void link() {
        error.setText("");
        String task = linkTaskBox.getValue();
        String pre = linkPrereqBox.getValue();
        // validation: both boxes must have a task picked
        if (task == null || pre == null) {
            error.setText("Pick both tasks first");
            return;
        }
        // the model rejects a task waiting for itself; a loop like A -> B -> A is shown by the checker after the change
        app.applyChange(task + " now waits for " + pre, w -> w.addDependency(task, pre));
    }

    // remove the "waits for" link between the two picked tasks ("Unlink" button)
    private void unlink() {
        error.setText("");
        String task = linkTaskBox.getValue();
        String pre = linkPrereqBox.getValue();
        // validation: both boxes must have a task picked
        if (task == null || pre == null) {
            error.setText("Pick both tasks first");
            return;
        }
        // validation: there must be such a link, otherwise there is nothing to remove
        // (checked here so the user gets a clear message instead of a "done" that changed nothing)
        Task t = app.getWorkflow().getTask(task);
        if (t == null || !t.getPrerequisites().contains(pre)) {
            error.setText(task + " does not wait for " + pre);
            return;
        }
        app.applyChange(task + " no longer waits for " + pre, w -> w.removeDependency(task, pre));
    }

    // a table cell that shows its whole text in a tooltip when the mouse is over it
    // (used for the Name and Depends on columns, which can hold long text)
    // static nested class + extends TableCell<Task, String> (inheritance, generics: a cell of a Task table showing a String)
    private static class FullTextCell extends TableCell<Task, String> {
        // overriding updateItem: the table calls it to put a row's value into this cell
        @Override
        protected void updateItem(String text, boolean empty) {
            super.updateItem(text, empty);
            // cells are reused while scrolling, so an empty cell must clear the old text and tooltip
            if (empty || text == null || text.isEmpty()) {
                setText(null);
                setTooltip(null);
            } else {
                setText(text);
                // Tooltip: small box that shows the full text when the mouse stays on the cell
                setTooltip(new Tooltip(text));
            }
        }
    }
}
