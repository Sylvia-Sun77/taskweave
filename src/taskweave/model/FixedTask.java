package taskweave.model;

// a task that always takes the same number of minutes, e.g. Wash = 5 min, Soup = 40 min
// inheritance: extends Task, so it gets the name, prerequisites and the checks from Task
public class FixedTask extends Task {

    // private final: set once in the constructor, can't be changed later (encapsulation)
    private final int minutes;

    // create a fixed task, e.g. new FixedTask("Chop", 10)
    public FixedTask(String name, int minutes) {
        super(name);    // Task checks the name
        // validation: minutes must be 1 to MAX_MINUTES (10080), e.g. 0 or -5 throws an exception
        checkPositive(minutes, "Minutes");
        checkMaxDuration(minutes);
        this.minutes = minutes;
    }

    // return the fixed minutes, e.g. 10 for Chop
    public int getMinutes() {
        return minutes;
    }

    // polymorphism: overrides Task's abstract getDuration(), a fixed task's duration is just its minutes
    @Override
    public int getDuration() {
        return minutes;
    }

    // type word used in the save file, e.g. "FIXED|Chop|10|Wash"
    @Override
    public String getType() {
        return "FIXED";
    }

    // return type is FixedTask instead of Task (allowed when overriding, because a FixedTask is a Task)
    @Override
    public FixedTask copy() {
        FixedTask c = new FixedTask(getName(), minutes);   // getName(): name is private in Task, so use the getter
        copyPrerequisitesTo(c);                             // without this the copy would lose its arrows
        return c;
    }
}
