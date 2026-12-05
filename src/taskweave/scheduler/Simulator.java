package taskweave.scheduler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import taskweave.model.Task;
import taskweave.model.Workflow;

// runs a workflow minute by minute with a number of workers and a scheduling rule,
// and gives back who did what and when (a ScheduleResult)
// the rule is passed in as a SchedulingStrategy, so the same loop works for every rule (Strategy pattern)
public class Simulator {

    // the workflow must already pass DependencyChecker, otherwise some tasks never become ready
    // e.g. cooking, input order, 2 workers:
    //   minute 0: Wash, Rice, Soup are ready -> worker 0 Wash (0-5), worker 1 Rice (0-25), Soup waits
    //   minute 5: Wash done, Chop ready -> Chop comes before Soup in input order, worker 0 Chop (5-15)
    //   minute 15: Chop done -> worker 0 Stir-fry (15-25)
    //   minute 25: both free -> worker 0 Soup (25-65), total 65 min
    public static ScheduleResult run(Workflow w, SchedulingStrategy strategy, int workerCount) {
        // validation: with 0 or fewer workers nothing could ever start
        if (workerCount < 1) {
            throw new IllegalArgumentException("Need at least 1 worker");
        }
        // empty the rule's ready queue, so tasks from an earlier run are not left inside
        strategy.reset(w);

        // Map: task name -> minute it started / minute it ends (filled when a worker takes the task)
        Map<String, Integer> startTime = new HashMap<>();
        Map<String, Integer> endTime = new HashMap<>();
        // Set: no duplicates and a fast contains()
        // queued: tasks already put in the ready queue, so a task is never added twice
        Set<String> queued = new HashSet<>();
        // finished: tasks whose end minute has been reached
        Set<String> finished = new HashSet<>();
        // busyUntil[i]: the minute worker i becomes free again (all 0 at the start, so everyone is free)
        int[] busyUntil = new int[workerCount];
        List<ScheduledSegment> segments = new ArrayList<>();

        // total minutes of work in the workflow, e.g. cooking 5 + 10 + 10 + 25 + 40 = 90
        // used for the idle time and for the safety limit below
        int totalWork = 0;
        for (Task t : w.getTasks()) {
            totalWork += t.getDuration();
        }

        // clock is the current minute, the loop runs until every task is finished
        // (an empty workflow skips the loop, because 0 < 0 is false)
        int clock = 0;
        while (finished.size() < w.size()) {
            // safety: even 1 worker doing every task back to back finishes by minute totalWork,
            // so going past it means some task can never start (e.g. a cycle), stop instead of looping forever
            if (clock > totalWork + 1) {
                throw new IllegalStateException("Simulation did not finish, check the dependencies first");
            }

            // 1. tasks that end at this minute are finished
            // entrySet: every (key, value) pair of the map, here (task name, end minute)
            for (Map.Entry<String, Integer> e : endTime.entrySet()) {
                if (e.getValue() == clock) {
                    finished.add(e.getKey());
                }
            }

            // 2. tasks whose prerequisites are all finished go into the ready queue
            // containsAll: true only when every prerequisite is in finished
            // (a task with no prerequisites gives true right away, so it is ready at minute 0)
            for (Task t : w.getTasks()) {
                if (!queued.contains(t.getName()) && finished.containsAll(t.getPrerequisites())) {
                    strategy.addReady(t);   // polymorphism: InputOrder or LongestFirst decides where it goes
                    queued.add(t.getName());
                }
            }

            // 3. each free worker takes the next task, lower worker number first
            // a worker is free when the task it was doing ends at or before this minute
            for (int i = 0; i < workerCount; i++) {
                if (busyUntil[i] <= clock && strategy.hasReady()) {
                    // the rule picks which ready task comes out first
                    Task t = strategy.pollNext();
                    int end = clock + t.getDuration();
                    startTime.put(t.getName(), clock);
                    endTime.put(t.getName(), end);
                    busyUntil[i] = end;
                    // remember the time slot for the Gantt chart
                    segments.add(new ScheduledSegment(t.getName(), i, clock, end));
                }
            }

            // 4. one minute passes
            clock++;
        }

        // total time: the latest end minute of all tasks
        int totalTime = 0;
        for (int end : endTime.values()) {
            totalTime = Math.max(totalTime, end);
        }
        // idle time: all worker-minutes minus the minutes spent working
        // e.g. input order, 2 workers: 2 x 65 - 90 = 40
        int idleTime = workerCount * totalTime - totalWork;

        // wait of a task: start minute - the minute it became ready (its last prerequisite ended)
        // e.g. input order, 2 workers: Soup is ready at 0 but starts at 25, so it waited 25 min
        double waitSum = 0;
        for (Task t : w.getTasks()) {
            // a task with no prerequisites is ready at minute 0
            int readyAt = 0;
            for (String p : t.getPrerequisites()) {
                readyAt = Math.max(readyAt, endTime.get(p));
            }
            waitSum += startTime.get(t.getName()) - readyAt;
        }
        // check isEmpty() first, so an empty workflow doesn't divide by 0 (gives 0 instead of NaN)
        // waitSum is a double, so the division keeps decimals, e.g. 25 / 5 = 5.0
        double averageWait = w.isEmpty() ? 0 : waitSum / w.size();

        return new ScheduleResult(strategy.getName(), workerCount, segments, totalTime, idleTime, averageWait);
    }

    // runs every strategy on the same workflow, used for the comparison line
    // e.g. cooking, 2 workers: [Input order 65 min, Longest task first 50 min]
    public static List<ScheduleResult> runAll(Workflow w, List<SchedulingStrategy> strategies, int workerCount) {
        List<ScheduleResult> results = new ArrayList<>();
        // polymorphism: s can be any rule, run() doesn't need to know which one
        for (SchedulingStrategy s : strategies) {
            results.add(run(w, s, workerCount));
        }
        return results;
    }

    // tries every worker count from 1 up with every rule, and returns the plan with the shortest
    // total time. when plans tie, the one with fewer workers wins (extra workers that don't make
    // it faster are not worth suggesting), and on the same worker count the rule listed first wins.
    // more workers than tasks can never help, because each task needs only one worker,
    // so the search stops at the number of tasks (or at maxWorkers if that is smaller)
    // e.g. cooking: 3 workers with input order already reaches 40 min (Soup alone takes 40), so that is the answer
    public static ScheduleResult findBest(Workflow w, List<SchedulingStrategy> strategies, int maxWorkers) {
        // validation: with no rules there is nothing to try, and best would stay null
        if (strategies.isEmpty()) {
            throw new IllegalArgumentException("Need at least 1 rule");
        }
        // Math.max(1, ...): try at least 1 worker, even for an empty workflow, so best is never null
        int limit = Math.max(1, Math.min(maxWorkers, w.size()));
        ScheduleResult best = null;
        // fewer workers are tried first, which is why a tie keeps the smaller worker count
        for (int workers = 1; workers <= limit; workers++) {
            for (SchedulingStrategy s : strategies) {
                ScheduleResult r = run(w, s, workers);
                // only a strictly shorter time replaces it, so a tie keeps the earlier plan
                if (best == null || r.getTotalTime() < best.getTotalTime()) {
                    best = r;
                }
            }
        }
        return best;
    }
}
