package com.example.core.operation

/**
 * Standard operation verbs supported by the Blank AI Host Operation Engine.
 */
enum class OperationType {
    ADD,
    REMOVE,
    UPDATE,
    MOVE,
    REORDER,
    CREATE,
    EXECUTE,
    CONFIGURE
}

/**
 * Originating actor for operations or interactions.
 */
enum class Actor {
    USER,
    AGENT,
    MODEL,
    SYSTEM,
    EXTERNAL
}
