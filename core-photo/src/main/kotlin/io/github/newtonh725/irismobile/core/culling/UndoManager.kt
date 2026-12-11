package io.github.newtonh725.irismobile.core.culling

/**
 * Bounded LIFO undo stack (default 30 levels) for culling metadata changes,
 * trash operations, and `Selezionate/` copies/moves.
 */
public class UndoManager(
    public val maxSize: Int = 30,
) {
    private val lock = Any()
    private val stack = ArrayDeque<UndoAction>()

    init {
        require(maxSize > 0) { "maxSize must be positive, got $maxSize" }
    }

    public val size: Int
        get() = synchronized(lock) { stack.size }

    public val canUndo: Boolean
        get() = synchronized(lock) { stack.isNotEmpty() }

    public fun push(action: UndoAction) {
        synchronized(lock) {
            while (stack.size >= maxSize) {
                stack.removeFirst()
            }
            stack.addLast(action)
        }
    }

    public fun pop(): UndoAction? = synchronized(lock) { stack.removeLastOrNull() }

    public fun peek(): UndoAction? = synchronized(lock) { stack.lastOrNull() }

    public fun clear() {
        synchronized(lock) { stack.clear() }
    }
}
