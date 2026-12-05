package taskweave.model;

// console test for the model package (Task, FixedTask, PerUnitTask, Workflow), no JavaFX needed
// run it and every line should say PASS, the last line shows how many passed and failed
public class ModelDemo {

    // static: shared by main() and check(), which are both static methods
    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        Workflow w = SampleWorkflows.cooking();
        System.out.println(w);   // println calls Workflow.toString(), e.g. "Chop (10 min) <- [Wash]"

        // basic checks on the cooking sample: Wash, Chop, Stir-fry, Rice, Soup
        check("cooking example has 5 tasks", w.size() == 5);
        // index 3 is the 4th task (counting from 0), which was added 4th: Rice
        check("tasks keep input order", w.getTasks().get(3).getName().equals("Rice"));
        check("Stir-fry depends on Chop", w.getTask("Stir-fry").getPrerequisites().contains("Chop"));
        check("indexOf Rice is 3", w.indexOf("Rice") == 3);
        check("indexOf missing task is -1", w.indexOf("Nope") == -1);

        // add up every duration: 5 + 10 + 10 + 25 + 40 = 90
        // t.getDuration() works for any Task subclass (polymorphism)
        int total = 0;
        for (Task t : w.getTasks()) {
            total += t.getDuration();
        }
        check("total duration is 90", total == 90);

        // declared as Task but created as PerUnitTask, so getDuration() runs PerUnitTask's version
        Task dumplings = new PerUnitTask("Dumplings", 4, 5);
        check("per-unit duration is 4 x 5 = 20", dumplings.getDuration() == 20);

        // each of these should throw IllegalArgumentException
        // () -> ... is a lambda: a small piece of code passed in as a Runnable, expectError runs it later
        expectError("duplicate name is rejected", () -> w.addTask(new FixedTask("Wash", 3)));
        expectError("self dependency is rejected", () -> w.addDependency("Wash", "Wash"));
        expectError("unknown prerequisite is rejected", () -> w.addDependency("Wash", "Nope"));
        expectError("name with | is rejected", () -> new FixedTask("a|b", 3));
        expectError("zero minutes is rejected", () -> new FixedTask("Tea", 0));

        // edge cases of the 7-day limit (Task.MAX_MINUTES = 10080)
        check("exactly 7 days is allowed", new FixedTask("Week", Task.MAX_MINUTES).getDuration() == 10080);
        expectError("more than 7 days is rejected", () -> new FixedTask("Long", Task.MAX_MINUTES + 1));
        // 100000 * 100000 overflows int, the check must still catch it
        expectError("per-unit overflow is rejected", () -> new PerUnitTask("Big", 100000, 100000));

        // change a copy and make sure the original doesn't change (checks that copy() is a deep copy)
        Workflow c = w.copy();
        c.removeTask("Chop");
        check("copy is independent of the original", w.size() == 5 && c.size() == 4);
        check("removing a task clears it from prerequisites", c.getTask("Stir-fry").getPrerequisites().isEmpty());
        check("original still has its dependency", w.getTask("Stir-fry").getPrerequisites().contains("Chop"));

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

    // runs the action and passes only if it throws IllegalArgumentException
    private static void expectError(String label, Runnable action) {
        try {
            action.run();
            check(label, false);   // reached only if no exception was thrown, so the test fails
        } catch (IllegalArgumentException e) {
            check(label, true);    // the bad input was rejected as expected
        }
    }
}
