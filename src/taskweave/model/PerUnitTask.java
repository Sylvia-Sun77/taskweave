package taskweave.model;

// a task whose time depends on how many units there are, e.g. Dumplings: 4 servings x 5 min = 20 min
// inheritance: extends Task, only the way the duration is worked out is different from FixedTask
public class PerUnitTask extends Task {

    // both kept (not only the total), so the save file and the task editor can show units and minutes separately
    private final int units;
    private final int minutesPerUnit;

    // create a per-unit task, e.g. new PerUnitTask("Dumplings", 4, 5)
    public PerUnitTask(String name, int units, int minutesPerUnit) {
        super(name);
        // validation: both numbers must be at least 1
        checkPositive(units, "Units");
        checkPositive(minutesPerUnit, "Minutes per unit");
        // (long) before multiplying, otherwise int * int overflows first and the check sees a wrong number
        // e.g. 100000 * 100000 as int = 1410065408, as long = 10000000000
        checkMaxDuration((long) units * minutesPerUnit);
        this.units = units;
        this.minutesPerUnit = minutesPerUnit;
    }

    public int getUnits() {
        return units;
    }

    public int getMinutesPerUnit() {
        return minutesPerUnit;
    }

    // polymorphism: overrides Task's abstract getDuration(), e.g. 4 x 5 = 20
    // int is safe here, the constructor already made sure the result is at most 10080
    @Override
    public int getDuration() {
        return units * minutesPerUnit;
    }

    // type word used in the save file, e.g. "PER_UNIT|Dumplings|4,5|Chop"
    @Override
    public String getType() {
        return "PER_UNIT";
    }

    // same idea as FixedTask.copy(): new object with the same values and the same prerequisites
    @Override
    public PerUnitTask copy() {
        PerUnitTask c = new PerUnitTask(getName(), units, minutesPerUnit);
        copyPrerequisitesTo(c);
        return c;
    }
}
