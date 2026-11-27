package lemon.mtl.domain

/**
 * Bounded undo/redo history. Owned by the view model, pure and testable.
 *
 * `record` is called with the state *before* an edit; `undo` swaps the current
 * state for the newest entry and pushes the current one onto the redo stack.
 */
class History<T>(private val limit: Int = 40) {

    private val undoStack = ArrayDeque<T>()
    private val redoStack = ArrayDeque<T>()

    val undoDepth: Int get() = undoStack.size
    val redoDepth: Int get() = redoStack.size
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun record(state: T) {
        undoStack.addLast(state)
        while (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo(current: T): T? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        return previous
    }

    fun redo(current: T): T? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        while (undoStack.size > limit) undoStack.removeFirst()
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
