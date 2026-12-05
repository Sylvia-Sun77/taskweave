package taskweave.ui;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import taskweave.graph.DependencyChecker;
import taskweave.graph.ValidationResult;
import taskweave.model.SampleWorkflows;
import taskweave.model.Workflow;
import taskweave.scheduler.InputOrderStrategy;
import taskweave.scheduler.LongestFirstStrategy;
import taskweave.scheduler.ScheduleResult;
import taskweave.scheduler.SchedulingStrategy;
import taskweave.scheduler.Simulator;
import taskweave.storage.UndoManager;
import taskweave.storage.WorkflowFileIO;

// the main window of TaskWeave: builds the toolbar, task editor, graph and schedule,
// owns the current workflow, and redraws everything after each change
// inheritance: MainApp extends Application, JavaFX calls our start() when the program starts
// (started from Launcher, see Launcher for why)
public class MainApp extends Application {

    // upper limit for the worker box: the simulator works with any number,
    // but each worker is one row in the Gantt chart, and once there are more workers than tasks
    // that can run at the same time, the extra workers only add empty rows
    // (the Gantt chart says which rows are empty, see ScheduleView)
    private static final int MAX_WORKERS = 100;

    // the workflow being edited, starts as the cooking sample (Wash, Chop, Stir-fry, Rice, Soup)
    private Workflow workflow = SampleWorkflows.cooking();
    private final UndoManager history = new UndoManager();      // snapshots for Undo / Redo
    // Strategy pattern: every rule is a SchedulingStrategy, so the simulator and this window
    // only use the interface and don't care which rule it is (adding a rule = one more object here)
    // List.of: a fixed list that can't be changed, index 0 = Input order, 1 = Longest task first
    private final List<SchedulingStrategy> strategies = List.of(new InputOrderStrategy(), new LongestFirstStrategy());

    // UI parts kept as data fields, so start() and the other methods can all reach them
    private Stage stage;                    // the window, needed as the owner of the file dialogs
    private TaskEditorPane editor;          // left side: task table and edit form
    private GraphView graphView;            // center top: dependency graph
    private ScheduleView scheduleView;      // center bottom: Gantt chart and summary
    private Spinner<Integer> workerBox;     // toolbar: number of workers
    private ComboBox<String> ruleBox;       // toolbar: which scheduling rule to show
    private Label status;                   // bottom: one-line message, red for errors

    // JavaFX calls start() from launch(), builds the window and shows it
    // stage = window, scene = content inside the window
    @Override
    public void start(Stage stage) {
        this.stage = stage;
        // the editor gets "this" so it can call back applyChange() and getWorkflow()
        editor = new TaskEditorPane(this);
        graphView = new GraphView();
        scheduleView = new ScheduleView();
        status = new Label();

        // toolbar buttons
        // setOnAction: run this lambda when the button is clicked
        Button newBtn = new Button("New");
        newBtn.setOnAction(e -> replaceWorkflow(new Workflow(), "Started an empty workflow"));
        // one menu item per demo scenario
        // MenuButton: a button that opens a drop-down list of MenuItems when clicked
        MenuButton sampleBtn = new MenuButton("Sample");
        sampleBtn.getItems().addAll(
                sampleItem("Cooking", SampleWorkflows.cooking()),
                sampleItem("Cooking + dumplings (per-unit task)", SampleWorkflows.cookingWithDumplings()),
                sampleItem("Cooking with a cycle (broken on purpose)", SampleWorkflows.cookingWithCycle()),
                sampleItem("CI pipeline", SampleWorkflows.ciPipeline()));
        Button openBtn = new Button("Open");
        openBtn.setOnAction(e -> open());
        Button saveBtn = new Button("Save");
        saveBtn.setOnAction(e -> save());
        Button undoBtn = new Button("Undo");
        undoBtn.setOnAction(e -> undo());
        Button redoBtn = new Button("Redo");
        redoBtn.setOnAction(e -> redo());

        workerBox = buildWorkerBox();
        // ComboBox: a drop-down list where the user picks one item, here the rule names
        ruleBox = new ComboBox<>();
        // add the names in the same order as the strategies list,
        // so item i in the box is strategies.get(i) (used by selectedRuleIndex())
        for (SchedulingStrategy s : strategies) {
            ruleBox.getItems().add(s.getName());
        }
        ruleBox.setValue(strategies.get(0).getName());     // start with "Input order"
        ruleBox.setOnAction(e -> refreshAll());             // picking another rule redraws the schedule

        Button checkBtn = new Button("Check");
        checkBtn.setOnAction(e -> check());
        Button runBtn = new Button("Run");
        runBtn.setOnAction(e -> run());

        // ToolBar: puts everything in one row at the top of the window
        // Separator: a thin line between groups (file / undo / settings / actions)
        ToolBar toolbar = new ToolBar(
                newBtn, sampleBtn, openBtn, saveBtn,
                new Separator(), undoBtn, redoBtn,
                new Separator(), new Label("Workers"), workerBox, new Label("Rule"), ruleBox,
                new Separator(), checkBtn, runBtn);

        Label graphTitle = new Label("Dependency graph");
        graphTitle.setStyle("-fx-font-weight: bold;");     // JavaFX CSS: bold text
        // ScrollPane: adds scroll bars when the graph is bigger than the space it gets
        ScrollPane graphScroll = new ScrollPane(graphView);
        // VBox: put the title on top and the graph below it, 8 px between them
        VBox graphBox = new VBox(8, graphTitle, graphScroll);
        graphBox.setPadding(new Insets(10));    // padding: 10 px on every side
        // Vgrow ALWAYS: when the window gets taller, the graph takes the extra height (not the title)
        VBox.setVgrow(graphScroll, Priority.ALWAYS);

        // center column: graph on top, schedule below it
        VBox center = new VBox(graphBox, scheduleView);
        // extra height goes to the graph part, the schedule keeps its own size
        VBox.setVgrow(graphBox, Priority.ALWAYS);

        // the editor can be taller than the window when there are many tasks, so it scrolls too
        ScrollPane editorScroll = new ScrollPane(editor);
        editorScroll.setFitToWidth(true);   // stretch the editor to the scroll pane's width (no side scrolling)

        status.setPadding(new Insets(6, 10, 6, 10));    // padding: top, right, bottom, left

        // BorderPane: top/left/center/right/bottom areas
        // (right is not used, the center takes the rest of the space)
        BorderPane root = new BorderPane();
        root.setTop(toolbar);
        root.setLeft(editorScroll);
        root.setCenter(center);
        root.setBottom(status);

        stage.setTitle("TaskWeave");
        stage.setScene(new Scene(root, 1200, 800));     // width 1200, height 800
        stage.show();

        // draw the cooking sample once at startup (nothing is shown until the first refresh)
        refreshAll();
        showStatus("Loaded the cooking sample", false);
    }

    // worker count: click the arrows or type a number from 1 to MAX_WORKERS
    // Spinner: a number box with up/down arrows
    private Spinner<Integer> buildWorkerBox() {
        // the value factory holds the allowed numbers: min 1, max MAX_WORKERS, start at 2
        SpinnerValueFactory.IntegerSpinnerValueFactory factory =
                new SpinnerValueFactory.IntegerSpinnerValueFactory(1, MAX_WORKERS, 2);
        // validation: anything that is not a number (empty, "abc") keeps the old value,
        // and a number out of range is moved to the nearest allowed one (0 -> 1, 99 -> MAX_WORKERS)
        // StringConverter: changes the number into the text shown in the box, and typed text back into a number
        // (an anonymous class: a class with no name, written right here because it is only used once)
        factory.setConverter(new StringConverter<Integer>() {
            // number -> text shown in the box, e.g. 3 -> "3"
            @Override
            public String toString(Integer value) {
                return value == null ? "" : value.toString();
            }

            // typed text -> number, e.g. " 3 " -> 3, "0" -> 1, "" -> old value
            @Override
            public Integer fromString(String text) {
                try {
                    int n = Integer.parseInt(text.trim());
                    return Math.max(1, Math.min(MAX_WORKERS, n));   // clamp into 1..MAX_WORKERS
                } catch (NumberFormatException e) {
                    return factory.getValue();      // not a number, keep the current value
                }
            }
        });
        Spinner<Integer> box = new Spinner<>(factory);
        box.setEditable(true);      // allow typing, not only the arrows
        box.setPrefWidth(75);       // narrow box, 3 digits are enough
        // validation: only digits can be typed (at most 3, so a long number can't overflow int)
        // TextFormatter: checks each key typed, rejects anything that is not 0-3 digits
        // (returning null cancels the change, so e.g. "a" or a 4th digit never appears in the box)
        box.getEditor().setTextFormatter(new TextFormatter<String>(
                change -> change.getControlNewText().matches("\\d{0,3}") ? change : null));
        // a typed number is used when Enter is pressed or the box loses focus
        // (Enter is already handled by the editable Spinner itself, this listener covers losing focus,
        // e.g. type 3 and then click Run: without it the box would still use the old number)
        box.focusedProperty().addListener((obs, was, now) -> {
            if (!now) {     // now == false: the box just lost focus
                commitWorkerText(box);
            }
        });
        // listener: runs every time the value changes (arrows, Enter or losing focus),
        // e.g. 2 -> 3 workers redraws the schedule right away
        box.valueProperty().addListener((obs, oldValue, newValue) -> refreshAll());
        return box;
    }

    // puts the typed text through the converter and writes the final value back into the box
    // (e.g. typed 0 becomes 1, and an empty box shows the old number again)
    private void commitWorkerText(Spinner<Integer> box) {
        SpinnerValueFactory<Integer> f = box.getValueFactory();
        f.setValue(f.getConverter().fromString(box.getEditor().getText()));
        box.getEditor().setText(f.getConverter().toString(f.getValue()));
    }

    // TaskEditorPane reads the current workflow through this getter
    public Workflow getWorkflow() {
        return workflow;
    }

    // every edit goes through here: run it, keep a snapshot for undo, redraw everything.
    // returns false if the edit was rejected
    // Consumer<Workflow>: the edit is passed in as a lambda, e.g. w -> w.addTask(task),
    // so add, delete, link and unlink all reuse this one method (no repeated undo/redraw code)
    // (generics: <Workflow> means the lambda gets a Workflow as its input and returns nothing)
    public boolean applyChange(String doneMessage, Consumer<Workflow> change) {
        // take the snapshot before the change, so a failed edit can be put back
        Workflow before = workflow.copy();
        try {
            change.accept(workflow);    // run the lambda on the current workflow
        } catch (IllegalArgumentException ex) {
            // the model rejected the edit (e.g. a duplicate name), go back to the state before it
            // (the edit may have changed part of the workflow before it threw)
            workflow = before;
            refreshAll();
            showStatus(ex.getMessage(), true);
            return false;
        }
        // only a successful edit goes into the undo history
        history.beforeChange(before);
        ValidationResult r = refreshAll();
        // the edit worked, but it can still make the workflow invalid (e.g. a new cycle),
        // so show the checker's message in red instead of "done"
        if (r.isValid()) {
            showStatus(doneMessage, false);
        } else {
            showStatus(r.getMessage(), true);
        }
        return true;
    }

    // every click loads a fresh copy, so edits made after loading don't change the next load
    // MenuItem: one line in the Sample drop-down list
    private MenuItem sampleItem(String name, Workflow sample) {
        MenuItem item = new MenuItem(name);
        item.setOnAction(e -> replaceWorkflow(sample.copy(), "Loaded the " + name + " sample"));
        return item;
    }

    // used by New, Sample and Open
    private void replaceWorkflow(Workflow next, String message) {
        // keep the old workflow in history, so Undo can bring it back after New or Open by mistake
        history.beforeChange(workflow);
        workflow = next;
        ValidationResult r = refreshAll();
        // a loaded workflow can already be invalid (the cycle sample, or a file with a loop),
        // so show the checker's message in red instead of "Loaded"
        if (r.isValid()) {
            showStatus(message, false);
        } else {
            showStatus(r.getMessage(), true);
        }
    }

    // redraws the table, the graph and the schedule from the current workflow
    // returns the check result, so the caller can decide which status message to show
    private ValidationResult refreshAll() {
        // check for cycles and missing tasks first, the graph and the schedule both need the result
        ValidationResult r = DependencyChecker.check(workflow);
        editor.refresh(workflow);
        graphView.show(workflow, r);
        // the schedule can only be simulated for a valid, non-empty workflow,
        // otherwise show a short hint in its place
        if (workflow.isEmpty()) {
            scheduleView.showMessage("Add tasks to see a schedule");
        } else if (!r.isValid()) {
            scheduleView.showMessage("Fix the dependencies before running");
        } else {
            // run every rule (not only the picked one), so the comparison line can show both totals
            List<ScheduleResult> results = Simulator.runAll(workflow, strategies, workerBox.getValue());
            // also try every worker count and rule, so the schedule can suggest the fastest plan
            ScheduleResult best = Simulator.findBest(workflow, strategies, MAX_WORKERS);
            // results are in the same order as strategies, so the picked rule's index finds its result
            scheduleView.show(results.get(selectedRuleIndex()), results, best);
        }
        return r;
    }

    // position of the picked rule in the box, which is also its position in strategies
    // (e.g. "Longest task first" -> 1)
    private int selectedRuleIndex() {
        int i = ruleBox.getItems().indexOf(ruleBox.getValue());
        return Math.max(i, 0);      // validation: -1 (nothing picked) falls back to the first rule
    }

    // Check button: redraw and show the checker's message
    // e.g. "No cycles. Valid order: Wash -> Chop -> ..." in grey, or "Cycle found: ..." in red
    private void check() {
        ValidationResult r = refreshAll();
        showStatus(r.getMessage(), !r.isValid());
    }

    // Run button: simulate the picked rule with the picked number of workers and show the summary
    private void run() {
        ValidationResult r = refreshAll();
        // validation: nothing to run for an empty workflow or one with a cycle
        if (workflow.isEmpty()) {
            showStatus("Add tasks first", true);
        } else if (!r.isValid()) {
            showStatus("Fix the dependencies before running: " + r.getMessage(), true);
        } else {
            ScheduleResult result = Simulator.run(workflow, strategies.get(selectedRuleIndex()), workerBox.getValue());
            // ScheduleResult.toString() gives e.g. "Input order on 3 workers: total ... min, idle ... min, ..."
            showStatus("Ran " + result, false);
        }
    }

    // Undo button: go back to the snapshot before the last change
    private void undo() {
        // validation: nothing saved yet, so there is nothing to go back to
        if (!history.canUndo()) {
            showStatus("Nothing to undo", false);
            return;
        }
        // undo() gets the current workflow too, so it can be kept for Redo
        workflow = history.undo(workflow);
        refreshAll();
        showStatus("Undone", false);
    }

    // Redo button: go forward again to the state that was undone
    private void redo() {
        // validation: only possible right after an Undo
        if (!history.canRedo()) {
            showStatus("Nothing to redo", false);
            return;
        }
        workflow = history.redo(workflow);
        refreshAll();
        showStatus("Redone", false);
    }

    // Open button: pick a .txt file and load it as the new workflow
    private void open() {
        FileChooser chooser = makeChooser("Open workflow");
        // showOpenDialog: shows the system's open-file window and waits until the user picks a file
        // (stage as owner, so the dialog stays on top of our window)
        File f = chooser.showOpenDialog(stage);
        // null: the user closed the dialog or clicked Cancel, so do nothing
        if (f == null) {
            return;
        }
        try {
            replaceWorkflow(WorkflowFileIO.load(f), "Opened " + f.getName());
        } catch (IOException | IllegalArgumentException ex) {
            // validation: IOException = the file can't be read,
            // IllegalArgumentException = a line in the file has the wrong format;
            // the current workflow stays as it was
            showStatus("Could not open " + f.getName() + ": " + ex.getMessage(), true);
        }
    }

    // Save button: pick where to save and write the workflow as a .txt file
    private void save() {
        FileChooser chooser = makeChooser("Save workflow");
        chooser.setInitialFileName("workflow.txt");     // suggested file name in the dialog
        File f = chooser.showSaveDialog(stage);
        // null: the user clicked Cancel, so nothing is saved
        if (f == null) {
            return;
        }
        try {
            WorkflowFileIO.save(workflow, f);
            showStatus("Saved to " + f.getName(), false);
        } catch (IOException ex) {
            // e.g. no permission to write in that folder
            showStatus("Could not save: " + ex.getMessage(), true);
        }
    }

    // shared setup for the Open and Save dialogs
    // FileChooser: the system's file picker window
    private FileChooser makeChooser(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        // only show .txt files, the format WorkflowFileIO reads and writes
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("TaskWeave workflow (*.txt)", "*.txt"));
        // start in the samples folder when it exists
        // (relative path, works when the program runs from the project folder, e.g. from Eclipse)
        File samples = new File("samples");
        if (samples.isDirectory()) {
            chooser.setInitialDirectory(samples);
        }
        return chooser;
    }

    // shows a message in the status line at the bottom: red for errors, dark grey otherwise
    private void showStatus(String message, boolean isError) {
        status.setText(message);
        status.setTextFill(isError ? Color.web("#c62828") : Color.web("#444444"));
    }
}
