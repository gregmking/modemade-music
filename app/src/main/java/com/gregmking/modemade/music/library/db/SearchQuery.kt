package com.gregmking.modemade.music.library.db

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.gregmking.modemade.music.library.model.TagNormalizer

/**
 * Search queries over the search table, which holds each name folded by
 * TagNormalizer.searchKey. Every word must appear somewhere in the name ("light" finds
 * "Lanternlight"); names with a word that starts with the first one come first, then by name.
 */
internal object SearchQuery {
    enum class Kind(val table: String, val kind: String, val sort: String) {
        Song("song", "song", "sortTitle"),
        Album("album", "album", "sortTitle"),
        Artist("artist", "artist", "sortName"),
    }

    /** [words] are already folded and hold only letters and digits, so LIKE needs no escaping. */
    fun build(kind: Kind, words: List<String>, limit: Int): SupportSQLiteQuery {
        val t = kind.table
        // Raw callers cannot create an over-limit SQLite expression or LIKE argument either.
        if (!TagNormalizer.validSearchWords(words)) return SimpleSQLiteQuery("SELECT $t.* FROM $t WHERE 0")
        val sql = buildString {
            append("SELECT $t.* FROM $t JOIN search ON search.refId = $t.id WHERE search.kind = ?")
            repeat(words.size) { append(" AND search.text LIKE ?") }
            append(" ORDER BY instr(' ' || search.text, ?) = 0, $t.${kind.sort} LIMIT ?")
        }
        val args = buildList<Any> {
            add(kind.kind)
            words.forEach { add("%$it%") }
            add(" " + words.first())
            add(limit)
        }
        return SimpleSQLiteQuery(sql, args.toTypedArray())
    }
}
