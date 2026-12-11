package com.pdfcraft.mobile.ui.tools

/** Appends [added] after [existing], keeping order and skipping items whose [key] is already present. */
internal fun <T, K> appendNew(existing: List<T>, added: List<T>, key: (T) -> K): List<T> {
    val seen = existing.mapTo(HashSet(), key)
    return existing + added.filter { seen.add(key(it)) }
}

/**
 * Entries after the scaffold input list changed: keeps [current] (order, per-entry state) that are
 * still in [inputs] and appends the inputs not yet present.
 */
internal fun <T, K> syncEntries(current: List<T>, inputs: List<T>, key: (T) -> K): List<T> {
    val wanted = inputs.mapTo(HashSet(), key)
    val kept = current.filter { key(it) in wanted }
    return appendNew(kept, inputs, key)
}

/** Maps [items] with [make]; if it throws midway, [cleanup] is applied to every result already made. */
internal fun <T, R> mapOrCleanup(items: List<T>, make: (T) -> R, cleanup: (R) -> Unit): List<R> {
    val done = ArrayList<R>()
    try {
        for (i in items) done += make(i)
    } catch (e: Throwable) {
        done.forEach { runCatching { cleanup(it) } }
        throw e
    }
    return done
}

/** Publishes every item; if one fails, the ones already published are rolled back and the error rethrown. */
internal fun <T, R> publishAllOrRollback(items: List<T>, publish: (T) -> R, rollback: (R) -> Unit): List<R> =
    mapOrCleanup(items, publish, rollback)
