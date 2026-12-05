package taskweave.scheduler;

import java.util.List;

import taskweave.model.FixedTask;
import taskweave.model.PerUnitTask;
import taskweave.model.SampleWorkflows;
import taskweave.model.Task;
import taskweave.model.Workflow;

// console test for the scheduler package (Simulator and the two rules)
// run it without the GUI, every check prints PASS or FAIL and the counts are shown at the end
public class SchedulerDemo {

    // static so the check() helper can update them from anywhere in main()
    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        // cooking: Wash 5 -> Chop 10 -> Stir-fry 10, Rice 25, Soup 40 (90 min of work in total)
        Workflow w = SampleWorkflows.cooking();
        // the variable type is the interface, so either rule can be passed to Simulator the same way
        SchedulingStrategy inputOrder = new InputOrderStrategy();
        SchedulingStrategy longest = new LongestFirstStrategy();

        ScheduleResult a = Simulator.run(w, inputOrder, 2);
        ScheduleResult b = Simulator.run(w, longest, 2);
        print(a);
        print(b);

        // input order starts Soup (40 min) last at minute 25, so it ends at 65
        // longest first starts Soup and Rice at minute 0, so it ends at 50
        check("input order, 2 workers: total 65", a.getTotalTime() == 65);
        check("input order, 2 workers: idle 40", a.getIdleTime() == 40);
        // only Soup waits (25 min), 25 / 5 tasks = 5.0
        check("input order, 2 workers: average wait 5.0", a.getAverageWait() == 5.0);
        check("longest first, 2 workers: total 50", b.getTotalTime() == 50);
        check("longest first, 2 workers: idle 10", b.getIdleTime() == 10);
        check("every task appears once", a.getSegments().size() == 5 && b.getSegments().size() == 5);
        check("schedule follows dependencies", followsDependencies(w, a) && followsDependencies(w, b));
        check("no worker does two tasks at once", noOverlap(a) && noOverlap(b));

        // with 3 workers Soup (40 min) is the longest thing, so both rules end at 40
        check("3 workers: both rules give 40",
                Simulator.run(w, inputOrder, 3).getTotalTime() == 40
                && Simulator.run(w, longest, 3).getTotalTime() == 40);
        // 1 worker does every task one after another, so 5 + 10 + 10 + 25 + 40 = 90
        check("1 worker: total equals all durations (90)", Simulator.run(w, inputOrder, 1).getTotalTime() == 90);

        List<ScheduleResult> all = Simulator.runAll(w, List.of(inputOrder, longest), 2);
        check("runAll gives one result per rule", all.size() == 2 && all.get(1).getTotalTime() == 50);
        // reset() empties the queue, so reusing the same strategy object gives the same answer
        check("running again gives the same result", Simulator.run(w, longest, 2).getTotalTime() == 50);

        ScheduleResult best = Simulator.findBest(w, List.of(inputOrder, longest), 100);
        check("best plan for cooking: 3 workers, input order, 40 min",
                best.getWorkerCount() == 3 && best.getStrategyName().equals(inputOrder.getName())
                && best.getTotalTime() == 40);

        // A -> B is a 20 min chain, C can run beside it: 2 workers already reach 20,
        // so a 3rd worker is not suggested even though it also gives 20
        Workflow chain = new Workflow();
        chain.addTask(new FixedTask("A", 10));
        chain.addTask(new FixedTask("B", 10));
        chain.addTask(new FixedTask("C", 5));
        chain.addDependency("B", "A");
        ScheduleResult bestChain = Simulator.findBest(chain, List.of(inputOrder, longest), 100);
        check("best plan uses the fewest workers that reach the shortest time (2, 20 min)",
                bestChain.getWorkerCount() == 2 && bestChain.getTotalTime() == 20);

        // a PER_UNIT task: Dumplings is 4 units x 5 min = 20 min, then Boil 10 min
        Workflow w2 = new Workflow();
        w2.addTask(new PerUnitTask("Dumplings", 4, 5));
        w2.addTask(new FixedTask("Boil", 10));
        w2.addDependency("Boil", "Dumplings");
        check("per-unit task: 20 + 10 = 30", Simulator.run(w2, inputOrder, 2).getTotalTime() == 30);

        ScheduleResult empty = Simulator.run(new Workflow(), inputOrder, 2);
        check("empty workflow: total 0", empty.getTotalTime() == 0 && empty.getSegments().isEmpty());

        // 0 workers should throw, so reaching the line after run() means the check failed
        try {
            Simulator.run(w, inputOrder, 0);
            check("0 workers is rejected", false);
        } catch (IllegalArgumentException e) {
            check("0 workers is rejected", true);
        }

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
    }

    // prints the summary line, then one line per task segment
    private static void print(ScheduleResult r) {
        System.out.println(r);
        for (ScheduledSegment s : r.getSegments()) {
            System.out.println("  " + s);
        }
    }

    // true if no task starts before all of its prerequisites have ended
    private static boolean followsDependencies(Workflow w, ScheduleResult r) {
        for (ScheduledSegment s : r.getSegments()) {
            Task t = w.getTask(s.getTaskName());
            for (String p : t.getPrerequisites()) {
                if (s.getStart() < segmentOf(r, p).getEnd()) {
                    return false;
                }
            }
        }
        return true;
    }

    // finds the segment of one task by name, null if it is not in the schedule
    private static ScheduledSegment segmentOf(ScheduleResult r, String name) {
        for (ScheduledSegment s : r.getSegments()) {
            if (s.getTaskName().equals(name)) {
                return s;
            }
        }
        return null;
    }

    // true if no worker has two segments at the same time
    private static boolean noOverlap(ScheduleResult r) {
        List<ScheduledSegment> list = r.getSegments();
        // compare every pair once (j starts after i)
        for (int i = 0; i < list.size(); i++) {
            for (int j = i + 1; j < list.size(); j++) {
                ScheduledSegment x = list.get(i);
                ScheduledSegment y = list.get(j);
                // same worker, and each one starts before the other ends -> the two time slots overlap
                // (e.g. 0-5 and 5-15 don't overlap, because 5 < 5 is false)
                if (x.getWorkerIndex() == y.getWorkerIndex()
                        && x.getStart() < y.getEnd() && y.getStart() < x.getEnd()) {
                    return false;
                }
            }
        }
        return true;
    }

    // prints PASS or FAIL for one test and counts it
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
