package com.maticcm.openwebuiclient.ui

import android.content.Context

/** Stores counts only. No prompt text, command, credential or server address is persisted. */
internal class PromptImportJournal(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("prompt_import_recovery", Context.MODE_PRIVATE)

    data class Pending(val confirmed: Int, val total: Int)

    fun read(owner: String): Pending? {
        val parts = preferences.getString(owner, null)?.split(":") ?: return null
        if (parts.size != 2) return null
        val confirmed = parts[0].toIntOrNull() ?: return null
        val total = parts[1].toIntOrNull() ?: return null
        return if (confirmed >= 0 && total > 0 && confirmed <= total) Pending(confirmed, total) else null
    }

    /** Commit synchronously before another server request so process death cannot hide uncertainty. */
    fun save(owner: String, confirmed: Int, total: Int): Boolean {
        require(confirmed >= 0 && total > 0 && confirmed <= total)
        return preferences.edit().putString(owner, "$confirmed:$total").commit()
    }

    fun clear(owner: String): Boolean = preferences.edit().remove(owner).commit()
}
