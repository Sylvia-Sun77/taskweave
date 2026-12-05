package taskweave.storage;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

import taskweave.model.FixedTask;
import taskweave.model.PerUnitTask;
import taskweave.model.SampleWorkflows;
import taskweave.model.Task;
import taskweave.model.Workflow;

// console test for the storage package (WorkflowFileIO and UndoManager), no JavaFX needed
// run it and every line should say PASS, the last line shows how many passed and failed
public class StorageDemo {

    private static int passed = 0;
    private static int failed = 0;

    // throws IOException: the temp files below can fail to be created or written,
    // a demo doesn't need to handle that, so main just passes it on
    public static void main(String[] args) throws IOException {
        // save and load back
        Workflow w = SampleWorkflows.cooking();
        w.addTask(new PerUnitTask("Dumplings", 4, 5));
        w.addDependency("Dumplings", "Wash");
        // the cooking sample + one PER_UNIT task, so both task types go through save and load

        // createTempFile: make a new empty file in the system temp folder, e.g. taskweave123.txt
        // deleteOnExit: delete it when the program ends, so the demo leaves no files behind
        File f = File.createTempFile("taskweave", ".txt");
        f.deleteOnExit();
        WorkflowFileIO.save(w, f);
        Workflow loaded = WorkflowFileIO.load(f);

        check("loaded workflow has 6 tasks", loaded.size() == 6);
        check("input order is kept", loaded.getTasks().get(5).getName().equals("Dumplings"));
        check("dependencies are kept", loaded.getTask("Stir-fry").getPrerequisites().contains("Chop"));
        Task d = loaded.getTask("Dumplings");
        // instanceof: the loaded task must be a PerUnitTask again, not turned into a FixedTask of 20 min
        check("per-unit task comes back as per-unit", d instanceof PerUnitTask && d.getDuration() == 20);
        check("fixed task keeps its minutes", loaded.getTask("Soup").getDuration() == 40);

        // a broken file
        // line 2 has "ten" instead of a number, load() should report "Line 2: ..."
        File bad = File.createTempFile("taskweave-bad", ".txt");
        bad.deleteOnExit();
        try (PrintWriter out = new PrintWriter(bad, StandardCharsets.UTF_8)) {
            out.println("FIXED|Wash|5|");
            out.println("FIXED|Chop|ten|Wash");
        }
        try {
            WorkflowFileIO.load(bad);
            check("bad line is reported", false);   // reached only if load() didn't throw, so the test fails
        } catch (IllegalArgumentException e) {
            System.out.println("error message: " + e.getMessage());
            check("bad line is reported with its line number", e.getMessage().startsWith("Line 2"));
        }

        // a file edited by hand: spaces around names and an extra comma at the end
        File spaced = File.createTempFile("taskweave-spaced", ".txt");
        spaced.deleteOnExit();
        try (PrintWriter out = new PrintWriter(spaced, StandardCharsets.UTF_8)) {
            out.println("FIXED| Wash |5|");
            out.println("FIXED|Chop|10| Wash ,");
        }
        Workflow trimmed = WorkflowFileIO.load(spaced);
        check("spaces around a name are trimmed", trimmed.contains("Wash"));
        // List.of("Wash"): a fixed list with one item, equals() compares the items, so the prerequisites must be exactly [Wash]
        check("prerequisite with spaces and extra comma still found",
                trimmed.getTask("Chop").getPrerequisites().equals(java.util.List.of("Wash")));

        // undo and redo
        UndoManager history = new UndoManager();
        Workflow current = SampleWorkflows.cooking();

        // like the app: call beforeChange() right before every change
        history.beforeChange(current);
        current.addTask(new FixedTask("Tea", 3));
        history.beforeChange(current);
        current.removeTask("Soup");

        // undo returns a different Workflow object, so current must be set to it
        current = history.undo(current);
        check("undo brings Soup back", current.contains("Soup") && current.contains("Tea"));
        current = history.undo(current);
        check("second undo removes Tea", !current.contains("Tea") && current.size() == 5);
        check("nothing left to undo", !history.canUndo());
        current = history.redo(current);
        check("redo adds Tea again", current.contains("Tea"));

        // a new change after undo/redo: the old redo steps should be gone
        history.beforeChange(current);
        current.addTask(new FixedTask("Rest", 5));
        check("a new change clears redo", !history.canRedo());

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
    }

    // print PASS or FAIL for one test and count it
    private static void check(String label, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("PASS  " + label);
        } else {
            failed++;
            System.out.println("FAIL  " + label);
        }
    }
}
