package taskweave.scheduler;

import taskweave.model.Task;
import taskweave.model.Workflow;

// a scheduling rule is a ready queue: tasks that can start go in,
// free workers take the next one out. rules differ only in which one comes out first
// interface + Strategy pattern: Simulator only talks to this interface,
// so a new rule can be added as a new class without changing Simulator
// (e.g. InputOrderStrategy and LongestFirstStrategy both implement it)
public interface SchedulingStrategy {

    // the rule's name shown in the GUI and in ScheduleResult, e.g. "Input order"
    String getName();

    // empty the queue before a new run
    // (the workflow is passed in because a rule may need it, e.g. to look up input order)
    void reset(Workflow w);

    // a task whose prerequisites are all finished goes into the ready queue
    void addReady(Task t);

    // next task to start, or null if nothing is ready
    Task pollNext();

    // true if at least one task is waiting in the ready queue
    boolean hasReady();
}
