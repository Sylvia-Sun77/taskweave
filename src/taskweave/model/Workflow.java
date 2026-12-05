package taskweave.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// the whole set of tasks and the arrows (dependencies) between them, e.g. the cooking example
// every change to the tasks goes through this class, so the checks below always run (encapsulation)
public class Workflow {

    // LinkedHashMap remembers the order tasks were added
    // Map<String, Task>: key = task name, value = the Task object, so a task can be found by its name quickly
    // (a normal HashMap would mix up the order, but the Input order rule needs the order tasks were added)
    private final Map<String, Task> tasks = new LinkedHashMap<>();

    // add a new task at the end of the input order
    public void addTask(Task task) {
        // validation: null has no name, it can't be put in the map
        if (task == null) {
            throw new IllegalArgumentException("Task can't be null");
        }
        // validation: names are the map keys, two tasks with the same name would overwrite each other
        // containsKey: true if the map already has this key, e.g. adding a second "Wash"
        if (tasks.containsKey(task.getName())) {
            throw new IllegalArgumentException("A task named " + task.getName() + " already exists");
        }
        tasks.put(task.getName(), task);   // put(key, value): store the task under its name
    }

    // delete a task by name, and also every arrow pointing to it
    public void removeTask(String name) {
        // remove() returns null when the key is not in the map, so it checks and removes in one step
        if (tasks.remove(name) == null) {
            throw new IllegalArgumentException("No task named " + name);
        }
        // no task should still depend on the removed one
        // (otherwise DependencyChecker would report "depends on X, which doesn't exist")
        // e.g. remove Chop -> Stir-fry no longer waits for Chop
        // values(): all the Task objects in the map, without the keys
        for (Task t : tasks.values()) {
            t.removePrerequisite(name);
        }
    }

    // swap a task for an edited version (new minutes, new type or a new name)
    // the task keeps its place in input order, so the Input order rule still sees it in the same spot
    // (removeTask() + addTask() would move it to the end and also drop the arrows pointing to it)
    public void replaceTask(String oldName, Task updated) {
        requireTask(oldName);   // validation: the task being edited must exist
        if (updated == null) {
            throw new IllegalArgumentException("Task can't be null");
        }
        String newName = updated.getName();
        boolean renamed = !newName.equals(oldName);
        // validation: renaming to a name another task already uses is not allowed
        // (keeping the same name is fine, then the key is just the old task's own key)
        if (renamed && tasks.containsKey(newName)) {
            throw new IllegalArgumentException("A task named " + newName + " already exists");
        }

        // a map key can't be changed in place, so rebuild the map in the same order
        // and put the updated task where the old one was
        // copy the map first, because tasks is cleared right after and the old entries are still needed
        Map<String, Task> old = new LinkedHashMap<>(tasks);
        tasks.clear();
        // entrySet(): every key + value pair, in the order they were added
        for (Map.Entry<String, Task> e : old.entrySet()) {
            if (e.getKey().equals(oldName)) {
                tasks.put(newName, updated);
            } else {
                tasks.put(e.getKey(), e.getValue());
            }
        }

        // other tasks point to a task by its name, so after a rename they must use the new name
        // e.g. rename Wash to Rinse -> Chop's prerequisite changes from "Wash" to "Rinse"
        if (renamed) {
            for (Task t : tasks.values()) {
                // removePrerequisite returns true only if t really waited for oldName
                if (t.removePrerequisite(oldName)) {
                    t.addPrerequisite(newName);
                }
            }
        }
    }

    // find a task by name, null if there is none
    public Task getTask(String name) {
        return tasks.get(name);
    }

    // true if a task with this name exists
    public boolean contains(String name) {
        return tasks.containsKey(name);
    }

    // return a new list, so code outside can't add or remove tasks without going through addTask()
    // the list is in input order, e.g. [Wash, Chop, Stir-fry, Rice, Soup]
    public List<Task> getTasks() {
        return new ArrayList<>(tasks.values());
    }

    // number of tasks
    public int size() {
        return tasks.size();
    }

    public boolean isEmpty() {
        return tasks.isEmpty();
    }

    // taskName waits for prerequisite, e.g. addDependency("Chop", "Wash"): Chop starts after Wash
    public void addDependency(String taskName, String prerequisite) {
        Task task = requireTask(taskName);
        requireTask(prerequisite);  // only to check the prerequisite exists, the result is not needed
        task.addPrerequisite(prerequisite);
    }

    // remove one arrow, e.g. removeDependency("Wash", "Stir-fry") fixes the cycle sample
    public void removeDependency(String taskName, String prerequisite) {
        requireTask(taskName).removePrerequisite(prerequisite);
    }

    // position in input order, -1 if there is no such task
    // e.g. in the cooking example indexOf("Rice") is 3 (counting from 0)
    // a map has no index like a list, so walk through the keys in order and count
    // (the schedulers and DependencyChecker use this to see which task was added first)
    public int indexOf(String name) {
        int i = 0;
        // keySet(): all the task names, in the order they were added
        for (String key : tasks.keySet()) {
            if (key.equals(name)) {
                return i;   // found it, no need to look at the rest
            }
            i++;
        }
        return -1;
    }

    // deep copy, every task is copied too
    // (a shallow copy would share the same Task objects, so changing the copy would also change
    // the original, and UndoManager's snapshots would change together with the current workflow)
    public Workflow copy() {
        Workflow c = new Workflow();
        // addTask in the same loop order, so the copy keeps the same input order
        for (Task t : tasks.values()) {
            c.addTask(t.copy());   // polymorphism: calls FixedTask.copy() or PerUnitTask.copy()
        }
        return c;
    }

    // get a task, or throw an exception if the name doesn't exist
    // private: a helper only used inside this class, so the same check isn't written many times
    private Task requireTask(String name) {
        Task t = tasks.get(name);
        // validation: get() returns null for an unknown name, e.g. addDependency("Wash", "Nope")
        if (t == null) {
            throw new IllegalArgumentException("No task named " + name);
        }
        return t;
    }

    // one line per task, e.g. "Chop (10 min) <- [Wash]", used when printing in the demos
    @Override
    public String toString() {
        // StringBuilder: builds a long String piece by piece, faster than + in a loop
        // (+ makes a new String object every time)
        StringBuilder sb = new StringBuilder();
        for (Task t : tasks.values()) {
            // append(t) uses Task.toString(), and a List prints as [a, b]
            sb.append(t).append(" <- ").append(t.getPrerequisites()).append("\n");
        }
        return sb.toString();
    }
}
