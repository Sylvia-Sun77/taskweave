package taskweave.scheduler;

import java.util.PriorityQueue;

import taskweave.model.Task;
import taskweave.model.Workflow;

// rule 1: among the ready tasks, start the one that was added to the workflow first
// e.g. cooking at minute 5, Soup and Chop are both ready: Chop was added before Soup, so Chop goes first
public class InputOrderStrategy implements SchedulingStrategy {

    // PriorityQueue: always gives back the task with the highest priority first (decided by the comparator)
    // created in reset(), because the comparator needs the workflow to look up input order
    private PriorityQueue<Task> queue;

    @Override
    public String getName() {
        return "Input order";
    }

    // makes a new empty queue, so the same strategy object can be reused for another run
    @Override
    public void reset(Workflow w) {
        // smaller input index comes out first
        // the lambda is the comparator: a negative number means a comes before b
        // e.g. Wash (index 0) vs Rice (index 3): 0 - 3 = -3, so Wash comes out first
        queue = new PriorityQueue<>((a, b) -> w.indexOf(a.getName()) - w.indexOf(b.getName()));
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

    // poll(): takes out the task with the smallest input index, or null when the queue is empty
    @Override
    public Task pollNext() {
        return queue == null ? null : queue.poll();
    }

    @Override
    public boolean hasReady() {
        return queue != null && !queue.isEmpty();
    }
}
