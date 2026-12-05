package taskweave.graph;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import taskweave.model.Workflow;

// works out which column each task is drawn in on the graph,
// so every arrow goes from a left column to a column further right
public class LayoutCalculator {

    // column for each task: 0 if it has no prerequisites,
    // otherwise one more than its deepest prerequisite.
    // order must be a valid execution order, so prerequisites come first
    // (that is why levels.get(p) below is never null: p was already put in the map)
    // e.g. cooking: Wash, Rice, Soup -> 0, Chop -> 1, Stir-fry -> 2
    // e.g. diamond A -> B, A -> C, B -> D, C -> D: A 0, B 1, C 1, D 2
    public static Map<String, Integer> computeLevels(Workflow w, List<String> order) {
        // LinkedHashMap: keeps the tasks in execution order
        Map<String, Integer> levels = new LinkedHashMap<>();
        for (String name : order) {
            int level = 0;
            // Math.max keeps the largest, so the task goes right of all its prerequisites
            for (String p : w.getTask(name).getPrerequisites()) {
                level = Math.max(level, levels.get(p) + 1);
            }
            levels.put(name, level);
        }
        return levels;
    }
}
