package taskweave.storage;

import java.util.Stack;

import taskweave.model.Workflow;

// keeps snapshots of the workflow, like taking a photo before every change
// undo goes back to the last photo, redo goes forward again
public class UndoManager {

    // Stack: last in, first out, so undo always goes back to the newest snapshot first
    private final Stack<Workflow> undoStack = new Stack<>();
    // generics: Stack<Workflow> can only hold Workflow objects, so pop() returns a Workflow without casting
    // redoStack holds the states that were undone, so redo can bring them back
    private final Stack<Workflow> redoStack = new Stack<>();

    // call this right before changing the workflow
    public void beforeChange(Workflow current) {
        // push(): put on top of the stack
        // push a copy, not current itself, otherwise the snapshot would change when current changes
        undoStack.push(current.copy());
        // a new change starts a new history, the old redo steps don't match it anymore
        // e.g. add Tea -> undo -> add Rest: redo should not bring Tea back on top of Rest
        redoStack.clear();
    }

    // returns the workflow as it was before the last change
    // the caller must use the returned workflow, e.g. workflow = history.undo(workflow)
    public Workflow undo(Workflow current) {
        // validation: nothing was changed yet, there is no older state to go back to
        if (!canUndo()) {
            throw new IllegalStateException("Nothing to undo");
        }
        // save the current state to redo first, so redo() can come back to it
        redoStack.push(current.copy());
        return undoStack.pop();   // pop(): take the top (newest) snapshot off the stack and return it
    }

    // the opposite of undo: returns the workflow as it was before the last undo
    public Workflow redo(Workflow current) {
        // validation: nothing was undone, so there is nothing to redo
        if (!canRedo()) {
            throw new IllegalStateException("Nothing to redo");
        }
        // save the current state to undo first, so this redo can be undone again
        undoStack.push(current.copy());
        return redoStack.pop();
    }

    // true if there is at least one snapshot to go back to
    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    // true if there is at least one undone state to bring back
    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    // forget the whole history
    public void clear() {
        undoStack.clear();
        redoStack.clear();
    }
}
