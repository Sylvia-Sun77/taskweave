package taskweave.graph;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import taskweave.model.Task;
import taskweave.model.Workflow;

// the workflow seen as a graph: each task is a node, an edge goes from a prerequisite to the task waiting for it
// e.g. "Chop waits for Wash" is the edge Wash -> Chop
// a Task only stores its prerequisites (edges pointing in), this class also builds the other direction
// (who is waiting for me), which Kahn's algorithm in DependencyChecker needs
public class DependencyGraph {

    // task name -> tasks that are waiting for it
    // e.g. cooking: Wash -> [Chop], Chop -> [Stir-fry], Rice -> []
    // LinkedHashMap keeps input order, so the lists are filled in the same order every time
    private final Map<String, List<String>> dependents = new LinkedHashMap<>();
    // task name -> how many prerequisites it has
    // (in-degree: the number of edges pointing into a node, e.g. Chop 1, Wash 0)
    private final Map<String, Integer> inDegree = new HashMap<>();

    // builds both maps from the workflow
    public DependencyGraph(Workflow w) {
        // first give every task an empty list and in-degree 0,
        // so a task with no links (e.g. Rice) is still in the maps
        for (Task t : w.getTasks()) {
            dependents.put(t.getName(), new ArrayList<>());
            inDegree.put(t.getName(), 0);
        }
        // then add one edge for every prerequisite: p -> t
        for (Task t : w.getTasks()) {
            for (String p : t.getPrerequisites()) {
                // skip a prerequisite that is not a task (e.g. a typo), otherwise get(p) would be null
                // (DependencyChecker reports this as an error before building the graph)
                if (dependents.containsKey(p)) {
                    dependents.get(p).add(t.getName());
                    inDegree.put(t.getName(), inDegree.get(t.getName()) + 1);
                }
            }
        }
    }

    // tasks that are waiting for this task, e.g. getDependents("Wash") gives [Chop]
    public List<String> getDependents(String name) {
        List<String> d = dependents.get(name);
        // unknown name: give back an empty list instead of null, so callers can loop over it safely
        if (d == null) {
            return Collections.emptyList();
        }
        // unmodifiableList: read-only view, so code outside can't change the graph
        return Collections.unmodifiableList(d);
    }

    // how many prerequisites this task has, e.g. getInDegree("Stir-fry") is 1
    public int getInDegree(String name) {
        // getOrDefault: gives 0 when the name is not in the map, instead of null
        return inDegree.getOrDefault(name, 0);
    }
}
