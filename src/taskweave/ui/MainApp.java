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

public class MainApp extends Application {

    // upper limit for the worker box: the simulator works with any number,
    // but each worker is one row in the Gantt chart, and once there are more workers than tasks
    // that can run at the same time, the extra workers only add empty rows
    // (the Gantt chart says which rows are empty, see ScheduleView)
    private static final int MAX_WORKERS = 100;

    private Workflow workflow = SampleWorkflows.cooking();
    private final UndoManager history = new UndoManager();
    private final List<SchedulingStrategy> strategies = List.of(new InputOrderStrategy(), new LongestFirstStrategy());

    private Stage stage;
    private TaskEditorPane editor;
    private GraphView graphView;
    private ScheduleView scheduleView;
    private Spinner<Integer> workerBox;
    private ComboBox<String> ruleBox;
    private Label status;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        editor = new TaskEditorPane(this);
        graphView = new GraphView();
        scheduleView = new ScheduleView();
        status = new Label();

        Button newBtn = new Button("New");
        newBtn.setOnAction(e -> replaceWorkflow(new Workflow(), "Started an empty workflow"));
        // one menu item per demo scenario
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
        ruleBox = new ComboBox<>();
        for (SchedulingStrategy s : strategies) {
            ruleBox.getItems().add(s.getName());
        }
        ruleBox.setValue(strategies.get(0).getName());
        ruleBox.setOnAction(e -> refreshAll());

        Button checkBtn = new Button("Check");
        checkBtn.setOnAction(e -> check());
        Button runBtn = new Button("Run");
        runBtn.setOnAction(e -> run());

        ToolBar toolbar = new ToolBar(
                newBtn, sampleBtn, openBtn, saveBtn,
                new Separator(), undoBtn, redoBtn,
                new Separator(), new Label("Workers"), workerBox, new Label("Rule"), ruleBox,
                new Separator(), checkBtn, runBtn);

        Label graphTitle = new Label("Dependency graph");
        graphTitle.setStyle("-fx-font-weight: bold;");
        ScrollPane graphScroll = new ScrollPane(graphView);
        VBox graphBox = new VBox(8, graphTitle, graphScroll);
        graphBox.setPadding(new Insets(10));
        VBox.setVgrow(graphScroll, Priority.ALWAYS);

        VBox center = new VBox(graphBox, scheduleView);
        VBox.setVgrow(graphBox, Priority.ALWAYS);

        ScrollPane editorScroll = new ScrollPane(editor);
        editorScroll.setFitToWidth(true);

        status.setPadding(new Insets(6, 10, 6, 10));

        BorderPane root = new BorderPane();
        root.setTop(toolbar);
        root.setLeft(editorScroll);
        root.setCenter(center);
        root.setBottom(status);

        stage.setTitle("TaskWeave");
        stage.setScene(new Scene(root, 1200, 800));
        stage.show();

        refreshAll();
        showStatus("Loaded the cooking sample", false);
    }

    // worker count: click the arrows or type a number from 1 to MAX_WORKERS
    private Spinner<Integer> buildWorkerBox() {
        SpinnerValueFactory.IntegerSpinnerValueFactory factory =
                new SpinnerValueFactory.IntegerSpinnerValueFactory(1, MAX_WORKERS, 2);
        // validation: anything that is not a number (empty, "abc") keeps the old value,
        // and a number out of range is moved to the nearest allowed one (0 -> 1, 99 -> MAX_WORKERS)
        factory.setConverter(new StringConverter<Integer>() {
            @Override
            public String toString(Integer value) {
                return value == null ? "" : value.toString();
            }

            @Override
            public Integer fromString(String text) {
                try {
                    int n = Integer.parseInt(text.trim());
                    return Math.max(1, Math.min(MAX_WORKERS, n));
                } catch (NumberFormatException e) {
                    return factory.getValue();
                }
            }
        });
        Spinner<Integer> box = new Spinner<>(factory);
        box.setEditable(true);
        box.setPrefWidth(75);
        // validation: only digits can be typed (at most 3, so a long number can't overflow int)
        box.getEditor().setTextFormatter(new TextFormatter<String>(
                change -> change.getControlNewText().matches("\\d{0,3}") ? change : null));
        // a typed number is used when Enter is pressed or the box loses focus
        box.focusedProperty().addListener((obs, was, now) -> {
            if (!now) {
                commitWorkerText(box);
            }
        });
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

    public Workflow getWorkflow() {
        return workflow;
    }

    // every edit goes through here: run it, keep a snapshot for undo, redraw everything.
    // returns false if the edit was rejected
    // Consumer<Workflow>: the edit is passed in as a lambda, e.g. w -> w.addTask(task),
    // so add, delete, link and unlink all reuse this one method (no repeated undo/redraw code)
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
    private ValidationResult refreshAll() {
        ValidationResult r = DependencyChecker.check(workflow);
        editor.refresh(workflow);
        graphView.show(workflow, r);
        if (workflow.isEmpty()) {
            scheduleView.showMessage("Add tasks to see a schedule");
        } else if (!r.isValid()) {
            scheduleView.showMessage("Fix the dependencies before running");
        } else {
            // run every rule (not only the picked one), so the comparison line can show both totals
            List<ScheduleResult> results = Simulator.runAll(workflow, strategies, workerBox.getValue());
            // also try every worker count and rule, so the schedule can suggest the fastest plan
            ScheduleResult best = Simulator.findBest(workflow, strategies, MAX_WORKERS);
            scheduleView.show(results.get(selectedRuleIndex()), results, best);
        }
        return r;
    }

    private int selectedRuleIndex() {
        int i = ruleBox.getItems().indexOf(ruleBox.getValue());
        return Math.max(i, 0);
    }

    private void check() {
        ValidationResult r = refreshAll();
        showStatus(r.getMessage(), !r.isValid());
    }

    private void run() {
        ValidationResult r = refreshAll();
        if (workflow.isEmpty()) {
            showStatus("Add tasks first", true);
        } else if (!r.isValid()) {
            showStatus("Fix the dependencies before running: " + r.getMessage(), true);
        } else {
            ScheduleResult result = Simulator.run(workflow, strategies.get(selectedRuleIndex()), workerBox.getValue());
            showStatus("Ran " + result, false);
        }
    }

    private void undo() {
        if (!history.canUndo()) {
            showStatus("Nothing to undo", false);
            return;
        }
        workflow = history.undo(workflow);
        refreshAll();
        showStatus("Undone", false);
    }

    private void redo() {
        if (!history.canRedo()) {
            showStatus("Nothing to redo", false);
            return;
        }
        workflow = history.redo(workflow);
        refreshAll();
        showStatus("Redone", false);
    }

    private void open() {
        FileChooser chooser = makeChooser("Open workflow");
        File f = chooser.showOpenDialog(stage);
        // null: the user closed the dialog or clicked Cancel, so do nothing
        if (f == null) {
            return;
        }
        try {
            replaceWorkflow(WorkflowFileIO.load(f), "Opened " + f.getName());
        } catch (IOException | IllegalArgumentException ex) {
            showStatus("Could not open " + f.getName() + ": " + ex.getMessage(), true);
        }
    }

    private void save() {
        FileChooser chooser = makeChooser("Save workflow");
        chooser.setInitialFileName("workflow.txt");
        File f = chooser.showSaveDialog(stage);
        if (f == null) {
            return;
        }
        try {
            WorkflowFileIO.save(workflow, f);
            showStatus("Saved to " + f.getName(), false);
        } catch (IOException ex) {
            showStatus("Could not save: " + ex.getMessage(), true);
        }
    }

    private FileChooser makeChooser(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("TaskWeave workflow (*.txt)", "*.txt"));
        // start in the samples folder when it exists
        // (relative path, works when the program runs from the project folder, e.g. from Eclipse)
        File samples = new File("samples");
        if (samples.isDirectory()) {
            chooser.setInitialDirectory(samples);
        }
        return chooser;
    }

    private void showStatus(String message, boolean isError) {
        status.setText(message);
        status.setTextFill(isError ? Color.web("#c62828") : Color.web("#444444"));
    }
}
