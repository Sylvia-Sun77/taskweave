package taskweave.scheduler;

// one bar in the Gantt chart: which task, on which worker, from which minute to which minute
// e.g. Wash on worker 0 from 0 to 5
public class ScheduledSegment {

    private final String taskName;
    private final int workerIndex;
    private final int start;
    private final int end;

    public ScheduledSegment(String taskName, int workerIndex, int start, int end) {
        this.taskName = taskName;
        this.workerIndex = workerIndex;
        this.start = start;
        this.end = end;
    }

    public String getTaskName() {
        return taskName;
    }

    // starts from 0
    public int getWorkerIndex() {
        return workerIndex;
    }

    // minute the task starts
    public int getStart() {
        return start;
    }

    // minute the task ends (start + duration)
    public int getEnd() {
        return end;
    }

    // + 1 so the text shows workers as 1, 2, ... like a person would count, e.g. "worker 1: Wash 0-5"
    @Override
    public String toString() {
        return "worker " + (workerIndex + 1) + ": " + taskName + " " + start + "-" + end;
    }
}
