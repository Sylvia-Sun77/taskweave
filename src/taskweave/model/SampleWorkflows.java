package taskweave.model;

// ready-made workflows for the Sample menu, one for each demo scenario
// every method is static, so it can be called without creating an object, e.g. SampleWorkflows.cooking()
// each call builds a brand new Workflow, so changing one sample doesn't change the next one
public class SampleWorkflows {

    // the cooking example used in the design doc and acceptance tests
    // (compare the two rules, change the number of workers)
    public static Workflow cooking() {
        Workflow w = new Workflow();
        // tasks are added in this order, which is the "input order" (Wash first, Soup last)
        w.addTask(new FixedTask("Wash", 5));
        w.addTask(new FixedTask("Chop", 10));
        w.addTask(new FixedTask("Stir-fry", 10));
        w.addTask(new FixedTask("Rice", 25));
        w.addTask(new FixedTask("Soup", 40));
        // Wash -> Chop -> Stir-fry must happen in order, Rice and Soup can start any time
        w.addDependency("Chop", "Wash");
        w.addDependency("Stir-fry", "Chop");
        return w;
    }

    // cooking plus a PER_UNIT task: 4 servings x 5 min = 20 min
    // (edit the servings to see the duration and the schedule change)
    public static Workflow cookingWithDumplings() {
        Workflow w = cooking();   // reuse the cooking sample instead of adding the same 5 tasks again
        w.addTask(new PerUnitTask("Dumplings", 4, 5));
        w.addDependency("Dumplings", "Chop");   // the filling has to be chopped first
        return w;
    }

    // cooking with one wrong link on purpose: Wash waits for Stir-fry,
    // so Wash -> Chop -> Stir-fry -> Wash is a loop and nothing can start
    // (shows the cycle check, remove the link with Unlink to fix it)
    public static Workflow cookingWithCycle() {
        Workflow w = cooking();
        // addDependency only blocks A -> A, a longer loop is allowed here and found later by DependencyChecker
        w.addDependency("Wash", "Stir-fry");
        return w;
    }

    // a software build pipeline, same tasks as samples/ci_pipeline.txt
    // (here Input order is faster with 2 workers, the opposite of the cooking sample)
    public static Workflow ciPipeline() {
        Workflow w = new Workflow();
        w.addTask(new FixedTask("Checkout", 2));
        w.addTask(new FixedTask("Lint", 3));
        w.addTask(new FixedTask("Build", 8));
        w.addTask(new FixedTask("Unit tests A", 6));
        w.addTask(new FixedTask("Unit tests B", 10));
        w.addTask(new FixedTask("Unit tests C", 4));
        w.addTask(new FixedTask("Package", 5));
        w.addTask(new FixedTask("Integration", 12));
        w.addTask(new FixedTask("Deploy", 4));
        // Lint and Build both wait for Checkout, the three test jobs wait for Build,
        // Integration waits for all three tests, Deploy waits for Integration, Package and Lint
        w.addDependency("Lint", "Checkout");
        w.addDependency("Build", "Checkout");
        w.addDependency("Unit tests A", "Build");
        w.addDependency("Unit tests B", "Build");
        w.addDependency("Unit tests C", "Build");
        w.addDependency("Package", "Build");
        w.addDependency("Integration", "Unit tests A");
        w.addDependency("Integration", "Unit tests B");
        w.addDependency("Integration", "Unit tests C");
        w.addDependency("Deploy", "Integration");
        w.addDependency("Deploy", "Package");
        w.addDependency("Deploy", "Lint");
        return w;
    }
}
