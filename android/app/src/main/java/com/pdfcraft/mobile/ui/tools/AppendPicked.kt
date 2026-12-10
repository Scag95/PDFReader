package com.pdfcraft.mobile.ui.tools

/** Appends [added] after [existing], keeping order and skipping items whose [key] is already present. */
internal fun <T, K> appendNew(existing: List<T>, added: List<T>, key: (T) -> K): List<T> {
    val seen = existing.mapTo(HashSet(), key)
    return existing + added.filter { seen.add(key(it)) }
}
