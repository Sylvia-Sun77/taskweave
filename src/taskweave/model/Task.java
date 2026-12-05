package taskweave.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// one step of a workflow, e.g. Wash (5 min) or Dumplings (4 servings x 5 min)
// abstract: there is no "plain" task, every task is a FixedTask or a PerUnitTask
// (they only differ in how the duration is worked out, so getDuration() is abstract)
// inheritance: the shared parts (name, prerequisites, checks) live here once, so subclasses don't repeat them
public abstract class Task {

    // the longest one task can take: 10080 min = 7 days
    // without a limit, e.g. 100000 units x 100000 min overflows int (> 2,147,483,647),
    // and a huge but valid number makes Simulator loop billions of minutes, so the window freezes
    // static final: one shared constant for all tasks, it can't be changed
    public static final int MAX_MINUTES = 10080;

    // encapsulation: both fields are private, other classes can only reach them through the methods below
    // final: a task's name never changes after it is created (other tasks use the name to point to it)
    private final String name;
    // names of the tasks that must finish before this one can start
    // (store names, not Task objects, so a copied workflow doesn't point back to the old tasks)
    // e.g. Chop's list is ["Wash"], Stir-fry's list is ["Chop"]
    // final only means the field always points to the same list, the list itself can still change
    private final List<String> prerequisites = new ArrayList<>();

    // protected: only subclasses call this constructor (an abstract class can't be created with new)
    protected Task(String name) {
        checkName(name);
        this.name = name;
    }

    // return the task name, e.g. "Wash"
    public String getName() {
        return name;
    }

    // read-only view, use addPrerequisite / removePrerequisite to change it
    // Collections.unmodifiableList: wraps the list, calling add() or remove() on it throws an exception,
    // so code outside can't skip the checks in addPrerequisite
    public List<String> getPrerequisites() {
        return Collections.unmodifiableList(prerequisites);
    }

    // make this task wait for another task, e.g. Chop.addPrerequisite("Wash")
    public void addPrerequisite(String prerequisite) {
        checkName(prerequisite);
        // validation: A waits for A can never start, so reject it here
        // (a longer loop like A -> B -> A is found later by DependencyChecker)
        if (prerequisite.equals(name)) {
            throw new IllegalArgumentException("A task can't depend on itself: " + name);
        }
        // skip duplicates, so linking the same two tasks twice doesn't add the same name twice
        if (!prerequisites.contains(prerequisite)) {
            prerequisites.add(prerequisite);
        }
    }

    // remove one prerequisite, returns true if it was in the list
    // (Workflow.replaceTask() uses the true/false to know which tasks pointed to the old name)
    public boolean removePrerequisite(String prerequisite) {
        return prerequisites.remove(prerequisite);
    }

    // abstract methods: no body here, each subclass must override them in its own way
    // polymorphism: code can call task.getDuration() without knowing if it is a FixedTask or a PerUnitTask,
    // Java calls the right version at run time (e.g. Wash -> 5, Dumplings -> 4 x 5 = 20)
    public abstract int getDuration();

    // the type word written in the save file: "FIXED" or "PER_UNIT"
    public abstract String getType();

    // make a new task with the same values (used by Workflow.copy() for the deep copy)
    public abstract Task copy();

    // subclasses call this inside copy() so the copy gets the same prerequisites
    // other.prerequisites is private, but it can be used here because this code is inside the Task class
    // (private means "only inside this class", not "only this object")
    protected void copyPrerequisitesTo(Task other) {
        for (String p : prerequisites) {
            other.prerequisites.add(p);
        }
    }

    // check a task name, throw an exception if it can't be used
    // no access modifier (package-private): only classes in taskweave.model can call it
    // static: it doesn't need a Task object, it only looks at the String it is given
    static void checkName(String name) {
        // validation: trim() so a name of only spaces ("   ") is also treated as empty
        // (name == null is checked first, otherwise name.trim() would throw NullPointerException)
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Task name can't be empty");
        }
        // validation: | and , are separators in the save file (see WorkflowFileIO),
        // a name with them would be split into wrong fields when the file is loaded again
        if (name.contains("|") || name.contains(",")) {
            throw new IllegalArgumentException("Task name can't contain | or , : " + name);
        }
    }

    // check that a number is at least 1, label is used in the error message, e.g. "Minutes must be greater than 0"
    static void checkPositive(int value, String label) {
        // validation: 0 or negative minutes/units make no sense for a task
        if (value <= 0) {
            throw new IllegalArgumentException(label + " must be greater than 0");
        }
    }

    // long: so units * minutesPerUnit can be checked before it overflows int
    static void checkMaxDuration(long minutes) {
        // validation: one task can't be longer than MAX_MINUTES (reason is at MAX_MINUTES above)
        if (minutes > MAX_MINUTES) {
            throw new IllegalArgumentException("A task can't be longer than " + MAX_MINUTES + " minutes (7 days)");
        }
    }

    // text shown when a task is printed, e.g. "Chop (10 min)"
    // getDuration() here calls the subclass's version (polymorphism), so this one method works for both types
    @Override
    public String toString() {
        return name + " (" + getDuration() + " min)";
    }
}
