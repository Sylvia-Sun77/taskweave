package taskweave.scheduler;

import java.util.List;

// the outcome of one simulation run: which rule and how many workers,
// every task's time slot (segments), and the 3 numbers used to compare plans
// all fields are final, so a result can't change after Simulator creates it
public class ScheduleResult {

    private final String strategyName;
    private final int workerCount;
    private final List<ScheduledSegment> segments;
    private final int totalTime;
    private final int idleTime;
    private final double averageWait;

    // stores the values Simulator worked out
    public ScheduleResult(String strategyName, int workerCount, List<ScheduledSegment> segments,
            int totalTime, int idleTime, double averageWait) {
        this.strategyName = strategyName;
        this.workerCount = workerCount;
        // List.copyOf: read-only copy, so the list can't be changed from outside later
        this.segments = List.copyOf(segments);
        this.totalTime = totalTime;
        this.idleTime = idleTime;
        this.averageWait = averageWait;
    }

    public String getStrategyName() {
        return strategyName;
    }

    public int getWorkerCount() {
        return workerCount;
    }

    // one segment per task, used to draw the Gantt chart
    public List<ScheduledSegment> getSegments() {
        return segments;
    }

    // minutes from the start until the last task ends
    public int getTotalTime() {
        return totalTime;
    }

    // minutes workers spent doing nothing
    public int getIdleTime() {
        return idleTime;
    }

    // average minutes a task waited after it was able to start
    public double getAverageWait() {
        return averageWait;
    }

    // e.g. "Input order on 2 workers: total 65 min, idle 40 min, average wait 5.0 min"
    // String.format("%.1f", ...): shows the double with 1 decimal place
    @Override
    public String toString() {
        return strategyName + " on " + workerCount + " workers: total " + totalTime
                + " min, idle " + idleTime + " min, average wait " + String.format("%.1f", averageWait) + " min";
    }
}
