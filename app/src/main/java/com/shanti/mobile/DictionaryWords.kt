package com.shanti.mobile

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Flatten the bundled phonetic dictionary into the word list the Rust engine
 * uses for prefix suggestions.
 *
 * `dictionary.json` groups words by phonetic key (`{"d":["দ",...], ...}`),
 * matching the desktop data file. The engine only needs the words, so merge
 * every group, drop blanks, and remove duplicates while keeping file order.
 */
object DictionaryWords {

    fun parse(text: String): List<String> {
        val groups = mutableListOf<List<String>>()
        when (val root = JSONTokener(text).nextValue()) {
            is JSONObject -> {
                for (key in root.keys()) {
                    val group = root.optJSONArray(key) ?: continue
                    groups.add(group.toStringList())
                }
            }
            is JSONArray -> groups.add(root.toStringList())
        }
        return flatten(groups)
    }

    fun flatten(groups: Collection<List<String>>): List<String> {
        val words = LinkedHashSet<String>()
        for (group in groups) {
            for (word in group) {
                val trimmed = word.trim()
                if (trimmed.isNotEmpty()) words.add(trimmed)
            }
        }
        return words.toList()
    }

    private fun JSONArray.toStringList(): List<String> {
        val out = ArrayList<String>(length())
        for (i in 0 until length()) {
            val word = optString(i, "")
            if (word.isNotEmpty()) out.add(word)
        }
        return out
    }
}
