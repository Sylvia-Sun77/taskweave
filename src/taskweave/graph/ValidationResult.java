package taskweave.graph;

import java.util.ArrayList;
import java.util.List;

// the answer DependencyChecker gives back: valid or not, the execution order or the cycle,
// and a message to show to the user
// all fields are final, so a result can't change after it is created
public class ValidationResult {

    private final boolean valid;
    private final List<String> order;
    private final List<String> cycle;
    private final String message;

    // use the three static methods below instead of new
    // (private, so every result is made in one of the 3 ways and the fields always match,
    // e.g. a valid result never has a cycle)
    private ValidationResult(boolean valid, List<String> order, List<String> cycle, String message) {
        this.valid = valid;
        // List.copyOf: makes a read-only copy, so changing the list passed in doesn't change this result
        this.order = List.copyOf(order);
        this.cycle = List.copyOf(cycle);
        this.message = message;
    }

    // the workflow can run, order is the execution order
    public static ValidationResult valid(List<String> order) {
        String msg;
        if (order.isEmpty()) {
            msg = "No tasks yet";
        } else {
            // String.join: puts " -> " between the names, e.g. "Wash -> Rice -> Soup -> Chop -> Stir-fry"
            msg = "No cycles. Valid order: " + String.join(" -> ", order);
        }
        return new ValidationResult(true, order, new ArrayList<>(), msg);
    }

    // the workflow has a cycle, so no order can be given
    public static ValidationResult cycle(List<String> cycle) {
        // add the first task again at the end, so the message shows the loop closing
        // e.g. "Cycle found: Wash -> Chop -> Stir-fry -> Wash"
        String msg = "Cycle found: " + String.join(" -> ", cycle) + " -> " + cycle.get(0);
        return new ValidationResult(false, new ArrayList<>(), cycle, msg);
    }

    // any other problem (e.g. a prerequisite that doesn't exist), the message explains it
    public static ValidationResult invalid(String message) {
        return new ValidationResult(false, new ArrayList<>(), new ArrayList<>(), message);
    }

    public boolean isValid() {
        return valid;
    }

    // true only for a cycle, false for a valid result and for other problems
    public boolean hasCycle() {
        return !cycle.isEmpty();
    }

    // execution order, empty when the workflow is not valid
    public List<String> getOrder() {
        return order;
    }

    // tasks on the cycle in execution direction, empty when there is no cycle
    public List<String> getCycle() {
        return cycle;
    }

    public String getMessage() {
        return message;
    }

    // printing a result shows its message
    @Override
    public String toString() {
        return message;
    }
}
