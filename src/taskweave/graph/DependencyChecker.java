package taskweave.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import taskweave.model.Task;
import taskweave.model.Workflow;

// checks if a workflow can actually run: every prerequisite exists and there is no cycle
// (graph: each task is a node, each "Chop waits for Wash" is an edge Wash -> Chop)
// if it is fine, it also gives back an execution order (prerequisites always come first)
public class DependencyChecker {

    // marks used by the depth-first search in findCycle()
    // VISITING: the task is on the path we are walking right now (we started it but haven't finished it)
    // DONE: the task and all its prerequisites were checked, no cycle below it
    // (a task that is not in the map yet has not been visited at all)
    private enum State { VISITING, DONE }

    // checks the workflow in 3 steps, and stops at the first problem it finds
    // static: it only needs the workflow passed in, no data fields, so no object has to be created
    public static ValidationResult check(Workflow w) {
        // 1. every prerequisite has to be a real task
        // e.g. Chop waits for "Wahs" (a typo) -> invalid, "Chop depends on Wahs, which doesn't exist"
        // done first, because findCycle() calls w.getTask(p) and would get null for a missing task
        for (Task t : w.getTasks()) {
            for (String p : t.getPrerequisites()) {
                if (!w.contains(p)) {
                    return ValidationResult.invalid(t.getName() + " depends on " + p + ", which doesn't exist");
                }
            }
        }

        // 2. look for a cycle with depth-first search
        // Map: task name -> VISITING or DONE, HashMap because only lookups are needed (order doesn't matter)
        Map<String, State> states = new HashMap<>();
        // the tasks on the current search path, in the order they were visited
        // (when a cycle is found, it is cut out of this list)
        List<String> path = new ArrayList<>();
        // start a search from every task that hasn't been visited yet,
        // because the graph can have parts that are not connected (e.g. Rice and Soup have no links)
        for (Task t : w.getTasks()) {
            // containsKey: true if the task already has a state, i.e. an earlier search already checked it
            if (!states.containsKey(t.getName())) {
                List<String> cycle = findCycle(w, t.getName(), states, path);
                if (cycle != null) {
                    // the search finds the cycle backwards, so turn it into the direction tasks would run
                    return ValidationResult.cycle(toExecutionOrder(w, cycle));
                }
            }
        }

        // 3. no cycle, so build the execution order
        List<String> order = topologicalOrder(w);
        // safety check: with no cycle every task should be in the order,
        // if some are missing they could never start
        if (order.size() < w.size()) {
            return ValidationResult.invalid("Could not order all tasks");
        }
        return ValidationResult.valid(order);
    }

    // returns the tasks on a cycle, or null if there is no cycle below this task
    // recursion (depth-first search): walk from a task to its prerequisites, then to their prerequisites, ...
    // - recursive step: for every prerequisite not visited yet, call findCycle() on it
    // - base cases: a prerequisite that is VISITING means we came back to a task on our own path -> cycle;
    //   a task with no unvisited prerequisites left (e.g. Wash with none) ends the call and returns null
    // e.g. cooking with the wrong link "Wash waits for Stir-fry":
    //   findCycle(Wash) -> path [Wash], go to Stir-fry
    //   findCycle(Stir-fry) -> path [Wash, Stir-fry], go to Chop
    //   findCycle(Chop) -> path [Wash, Stir-fry, Chop], its prerequisite Wash is VISITING
    //   -> cycle is [Wash, Stir-fry, Chop]
    private static List<String> findCycle(Workflow w, String name, Map<String, State> states, List<String> path) {
        // mark this task as "in progress" and put it on the path
        states.put(name, State.VISITING);
        path.add(name);
        for (String p : w.getTask(name).getPrerequisites()) {
            // get() returns null if p has no state yet (never visited)
            State s = states.get(p);
            // base case: p is still on the current path, so following the edges led back to it -> cycle
            if (s == State.VISITING) {
                // the cycle is the part of the path from p to the end
                // subList(from, to): a view of the list from index "from" up to (not including) "to",
                // copied into a new ArrayList, because path keeps changing after we return
                return new ArrayList<>(path.subList(path.indexOf(p), path.size()));
            }
            // recursive step: p not visited yet, search below it
            // (a DONE prerequisite is skipped, it was already checked and has no cycle below it)
            if (s == null) {
                List<String> cycle = findCycle(w, p, states, path);
                // pass a found cycle straight up to the first caller, no need to keep searching
                if (cycle != null) {
                    return cycle;
                }
            }
        }
        // every prerequisite was checked with no cycle:
        // take this task off the path (back to the caller's path) and mark it DONE,
        // so later searches that reach it again can skip it
        path.remove(path.size() - 1);
        states.put(name, State.DONE);
        return null;
    }

    // the search walks from a task to its prerequisites, so flip the list,
    // then start from the task that was added first
    // e.g. [Wash, Stir-fry, Chop] -> flipped [Chop, Stir-fry, Wash] -> start at Wash -> [Wash, Chop, Stir-fry]
    // (so the message reads "Wash -> Chop -> Stir-fry -> Wash", the same way the tasks would run)
    private static List<String> toExecutionOrder(Workflow w, List<String> cycle) {
        // copy first, so the list passed in is not changed
        List<String> flipped = new ArrayList<>(cycle);
        Collections.reverse(flipped);   // Collections.reverse: reverses the list in place
        // find the position of the task with the smallest input index (the one added first)
        int start = 0;
        for (int i = 1; i < flipped.size(); i++) {
            if (w.indexOf(flipped.get(i)) < w.indexOf(flipped.get(start))) {
                start = i;
            }
        }
        // rotate the list so it begins at "start"
        // % size wraps around to the front, e.g. size 3, start 2: indexes 2, 0, 1
        List<String> result = new ArrayList<>();
        for (int i = 0; i < flipped.size(); i++) {
            result.add(flipped.get((start + i) % flipped.size()));
        }
        return result;
    }

    // kahn's algorithm: keep taking tasks that have no unfinished prerequisites
    // (topological sort, uses a queue)
    // e.g. cooking: in-degree Wash 0, Chop 1, Stir-fry 1, Rice 0, Soup 0
    //   queue starts as [Wash, Rice, Soup]
    //   take Wash -> Chop drops to 0, queue [Rice, Soup, Chop]
    //   take Rice, take Soup, take Chop -> Stir-fry drops to 0, queue [Stir-fry]
    //   take Stir-fry -> order Wash, Rice, Soup, Chop, Stir-fry
    // only called after the cycle check, because tasks on a cycle never reach 0 and would be left out
    private static List<String> topologicalOrder(Workflow w) {
        DependencyGraph g = new DependencyGraph(w);
        // Map: task name -> how many of its prerequisites are not taken yet (starts as the in-degree)
        Map<String, Integer> remaining = new HashMap<>();
        // ArrayDeque: used as a queue, add() puts at the end, poll() takes from the front (first in, first out)
        // the variable type is the Queue interface, so only queue methods are used on it
        Queue<String> queue = new ArrayDeque<>();
        // tasks with in-degree 0 have no prerequisites, so they can go first
        // (looping w.getTasks() keeps input order, so tasks that are ready together stay in input order)
        for (Task t : w.getTasks()) {
            int d = g.getInDegree(t.getName());
            remaining.put(t.getName(), d);
            if (d == 0) {
                queue.add(t.getName());
            }
        }

        List<String> order = new ArrayList<>();
        while (!queue.isEmpty()) {
            // take the next ready task and put it in the order
            String name = queue.poll();
            order.add(name);
            // every task waiting for it now has one less prerequisite left
            for (String next : g.getDependents(name)) {
                int left = remaining.get(next) - 1;
                remaining.put(next, left);
                // all its prerequisites are in the order now, so it is ready too
                if (left == 0) {
                    queue.add(next);
                }
            }
        }
        return order;
    }
}
