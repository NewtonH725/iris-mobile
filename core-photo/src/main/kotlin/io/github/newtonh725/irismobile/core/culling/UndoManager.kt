package io.github.newtonh725.irismobile.core.culling

/**
 * Bounded LIFO undo stack (default 30 levels) for culling metadata changes,
 * trash operations, and `Selezionate/` copies/moves.
 */
public class UndoManager(
    public val maxSize: Int = 30,
) {
    private val stack = ArrayDeque<UndoAction>()

    init {
        require(maxSize > 0) { "maxSize must be positive, got $maxSize" }
    }

    public val size: Int
        get() = stack.size

    public val canUndo: Boolean
        get() = stack.isNotEmpty()

    public fun push(action: UndoAction) {
        while (stack.size >= maxSize) {
            stack.removeFirst()
        }
        stack.addLast(action)
    }

    public fun pop(): UndoAction? = stack.removeLastOrNull()

    public fun peek(): UndoAction? = stack.lastOrNull()

    public fun clear() {
        stack.clear()
    }
}
