package dev.lciszewski27.whereismymoney.domain.util

import java.util.Locale

/**
 * Pure decision logic for importing people from the device address book.
 *
 * Kept separate from the ViewModel so the de-duplication rules are testable
 * without Android: it is the part that decides whether a picked contact
 * becomes a new person or is skipped as already tracked.
 */
object ContactNameFilter {

    data class Selection(
        val toCreate: List<String>,
        val skipped: Int
    )

    /**
     * Resolve [picked] contact names against [existingNames].
     *
     * Rules:
     *  - trims whitespace and drops blank names (contacts without a name
     *    cannot become a person);
     *  - matches case-insensitively, locale-invariantly, so "Alice" and
     *    "alice" are the same person and importing twice is idempotent;
     *  - keeps the first occurrence within the picked list as well, so a
     *    multi-select that returns the same person twice creates one row.
     */
    fun select(picked: List<String>, existingNames: List<String>): Selection {
        val seen = existingNames
            .mapTo(HashSet()) { it.trim().lowercase(Locale.ROOT) }
        val toCreate = mutableListOf<String>()
        var skipped = 0
        for (raw in picked) {
            val name = raw.trim()
            if (name.isEmpty()) {
                skipped++
                continue
            }
            val key = name.lowercase(Locale.ROOT)
            if (!seen.add(key)) {
                skipped++
                continue
            }
            toCreate.add(name)
        }
        return Selection(toCreate, skipped)
    }
}