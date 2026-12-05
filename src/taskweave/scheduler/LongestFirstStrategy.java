package taskweave.scheduler;

import java.util.PriorityQueue;

import taskweave.model.Task;
import taskweave.model.Workflow;

// rule 2: among the ready tasks, start the longest one first
// (long tasks started early don't hold up the end, e.g. cooking with 2 workers: Soup 40 and Rice 25
// start at minute 0, so the total is 50 min instead of 65 min with input order)
public class LongestFirstStrategy implements SchedulingStrategy {

    // PriorityQueue: always gives back the task with the highest priority first (decided by the comparator)
    // created in reset(), because the tie rule needs the workflow to look up input order
    private PriorityQueue<Task> queue;

    @Override
    public String getName() {
        return "Longest task first";
    }

    // makes a new empty queue, so the same strategy object can be reused for another run
    @Override
    public void reset(Workflow w) {
        // longer task first, on a tie the one added earlier.
        // PriorityQueue does not keep ties in order by itself, so the tie rule has to be here
        queue = new PriorityQueue<>((a, b) -> {
            // b - a (not a - b): the bigger duration gives a negative number, so it comes out first
            // e.g. Soup 40 vs Rice 25: 25 - 40 = -15, so Soup comes out first
            // getDuration() is polymorphism: FixedTask gives its minutes, PerUnitTask gives units x minutes per unit
            if (a.getDuration() != b.getDuration()) {
                return b.getDuration() - a.getDuration();
            }
            // same duration (e.g. Chop 10 and Stir-fry 10): smaller input index first
            return w.indexOf(a.getName()) - w.indexOf(b.getName());
        });
    }

    // adds a ready task, PriorityQueue puts it in the right place by itself
    @Override
    public void addReady(Task t) {
        // validation: there is no queue yet if reset() was never called
        if (queue == null) {
            throw new IllegalStateException("Call reset() before using the strategy");
        }
        queue.add(t);
    }

    // poll(): takes out the longest ready task, or null when the queue is empty
    @Override
    public Task pollNext() {
        return queue == null ? null : queue.poll();
    }

    @Override
    public boolean hasReady() {
        return queue != null && !queue.isEmpty();
    }
}
