package su.neit.vaiwu

import android.content.SharedPreferences

/**
 * Persists [ProfileStats] and claimed/announced achievement IDs in SharedPreferences.
 * Uses a self-contained pure-Kotlin JSON codec so round-trip serialization works
 * identically on Android and in plain JVM unit tests (where `org.json` is stubbed).
 */
class ProgressStore(private val prefs: SharedPreferences) {

    data class StoredProgress(
        val stats: ProfileStats = ProfileStats(),
        val claimedIds: Set<String> = emptySet(),
        val announcedIds: Set<String> = emptySet(),
    )

    fun load(): StoredProgress {
        val raw = prefs.getString(KEY_PROGRESS_JSON, null) ?: return StoredProgress()
        return runCatching { decode(raw) }.getOrDefault(StoredProgress())
    }

    fun save(progress: StoredProgress) {
        prefs.edit().putString(KEY_PROGRESS_JSON, encode(progress)).apply()
    }

    companion object {
        private const val KEY_PROGRESS_JSON = "profile_progress_v1"

        internal fun encode(progress: StoredProgress): String {
            val s = progress.stats
            val sb = StringBuilder(512)
            sb.append('{')
            var first = true
            fun appendKey(key: String) {
                if (!first) sb.append(',')
                first = false
                appendJsonString(sb, key)
                sb.append(':')
            }
            fun putInt(key: String, value: Int) {
                appendKey(key)
                sb.append(value)
            }
            fun putBool(key: String, value: Boolean) {
                appendKey(key)
                sb.append(if (value) "true" else "false")
            }
            fun putStringSet(key: String, values: Set<String>) {
                appendKey(key)
                sb.append('[')
                values.sorted().forEachIndexed { idx, item ->
                    if (idx > 0) sb.append(',')
                    appendJsonString(sb, item)
                }
                sb.append(']')
            }

            putInt("careActions", s.careActions)
            putInt("feeds", s.feeds)
            putInt("hugsAndTalks", s.hugsAndTalks)
            putInt("cures", s.cures)
            putInt("maxDaysTogether", s.maxDaysTogether)
            putBool("perfectCareReached", s.perfectCareReached)
            putInt("coinsEarned", s.coinsEarned)
            putInt("coinsSpent", s.coinsSpent)
            putInt("itemsBought", s.itemsBought)
            putInt("potionsBought", s.potionsBought)
            putBool("fullEquipReached", s.fullEquipReached)
            putInt("battlesWon", s.battlesWon)
            putInt("battlesLost", s.battlesLost)
            putInt("dungeonsCleared", s.dungeonsCleared)
            putInt("flawlessBattleWins", s.flawlessBattleWins)
            putInt("survivalRuns", s.survivalRuns)
            putInt("survivalWins", s.survivalWins)
            putInt("survivalBestTimeSec", s.survivalBestTimeSec)
            putInt("survivalTotalKills", s.survivalTotalKills)
            putInt("survivalBestKills", s.survivalBestKills)
            putInt("survivalTotalEvolutions", s.survivalTotalEvolutions)
            putInt("survivalBestEvolutions", s.survivalBestEvolutions)
            putInt("miniGamesWon", s.miniGamesWon)
            putInt("rpsCurrentStreak", s.rpsCurrentStreak)
            putInt("rpsBestStreak", s.rpsBestStreak)
            putInt("chatMessagesSent", s.chatMessagesSent)
            putStringSet("claimed", progress.claimedIds)
            putStringSet("announced", progress.announcedIds)
            sb.append('}')
            return sb.toString()
        }

        internal fun decode(raw: String): StoredProgress {
            val map = parseFlatJsonObject(raw)
            fun optInt(key: String, default: Int): Int =
                (map[key] as? Number)?.toInt() ?: default
            fun optBool(key: String, default: Boolean): Boolean =
                (map[key] as? Boolean) ?: default
            fun optStringSet(key: String): Set<String> =
                (map[key] as? List<*>)?.mapNotNull { (it as? String)?.takeIf(String::isNotEmpty) }?.toCollection(LinkedHashSet())
                    ?: emptySet()

            val stats = ProfileStats(
                careActions = optInt("careActions", 0),
                feeds = optInt("feeds", 0),
                hugsAndTalks = optInt("hugsAndTalks", 0),
                cures = optInt("cures", 0),
                maxDaysTogether = optInt("maxDaysTogether", 1).coerceAtLeast(1),
                perfectCareReached = optBool("perfectCareReached", false),
                coinsEarned = optInt("coinsEarned", 0),
                coinsSpent = optInt("coinsSpent", 0),
                itemsBought = optInt("itemsBought", 0),
                potionsBought = optInt("potionsBought", 0),
                fullEquipReached = optBool("fullEquipReached", false),
                battlesWon = optInt("battlesWon", 0),
                battlesLost = optInt("battlesLost", 0),
                dungeonsCleared = optInt("dungeonsCleared", 0),
                flawlessBattleWins = optInt("flawlessBattleWins", 0),
                survivalRuns = optInt("survivalRuns", 0),
                survivalWins = optInt("survivalWins", 0),
                survivalBestTimeSec = optInt("survivalBestTimeSec", 0),
                survivalTotalKills = optInt("survivalTotalKills", 0),
                survivalBestKills = optInt("survivalBestKills", 0),
                survivalTotalEvolutions = optInt("survivalTotalEvolutions", 0),
                survivalBestEvolutions = optInt("survivalBestEvolutions", 0),
                miniGamesWon = optInt("miniGamesWon", 0),
                rpsCurrentStreak = optInt("rpsCurrentStreak", 0),
                rpsBestStreak = optInt("rpsBestStreak", 0),
                chatMessagesSent = optInt("chatMessagesSent", 0),
            )
            return StoredProgress(
                stats = stats,
                claimedIds = optStringSet("claimed"),
                announcedIds = optStringSet("announced"),
            )
        }

        private fun appendJsonString(sb: StringBuilder, value: String) {
            sb.append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    '\b' -> sb.append("\\b")
                    '\u000C' -> sb.append("\\f")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> if (ch.code < 0x20) {
                        sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
            sb.append('"')
        }

        private fun parseFlatJsonObject(raw: String): Map<String, Any?> {
            var pos = 0
            val len = raw.length

            fun skipWs() {
                while (pos < len && raw[pos].isWhitespace()) pos++
            }

            fun parseString(): String {
                if (pos >= len || raw[pos] != '"') throw IllegalArgumentException("Expected '\"' at $pos")
                pos++
                val sb = StringBuilder()
                while (pos < len) {
                    val ch = raw[pos++]
                    if (ch == '"') return sb.toString()
                    if (ch == '\\') {
                        if (pos >= len) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = raw[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > len) throw IllegalArgumentException("Invalid unicode escape")
                                sb.append(raw.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    } else {
                        sb.append(ch)
                    }
                }
                throw IllegalArgumentException("Unterminated string")
            }

            fun parseValue(): Any? {
                skipWs()
                if (pos >= len) throw IllegalArgumentException("Unexpected end of JSON")
                return when (raw[pos]) {
                    '"' -> parseString()
                    '[' -> {
                        pos++
                        val list = ArrayList<Any?>()
                        skipWs()
                        if (pos < len && raw[pos] == ']') {
                            pos++
                            return list
                        }
                        while (pos < len) {
                            list.add(parseValue())
                            skipWs()
                            if (pos < len && raw[pos] == ',') {
                                pos++
                            } else if (pos < len && raw[pos] == ']') {
                                pos++
                                return list
                            } else {
                                throw IllegalArgumentException("Expected ',' or ']' at $pos")
                            }
                        }
                        throw IllegalArgumentException("Unterminated array")
                    }
                    '{' -> {
                        pos++
                        val nested = LinkedHashMap<String, Any?>()
                        skipWs()
                        if (pos < len && raw[pos] == '}') {
                            pos++
                            return nested
                        }
                        while (pos < len) {
                            skipWs()
                            val k = parseString()
                            skipWs()
                            if (pos >= len || raw[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
                            pos++
                            nested[k] = parseValue()
                            skipWs()
                            if (pos < len && raw[pos] == ',') {
                                pos++
                            } else if (pos < len && raw[pos] == '}') {
                                pos++
                                return nested
                            } else {
                                throw IllegalArgumentException("Expected ',' or '}' at $pos")
                            }
                        }
                        throw IllegalArgumentException("Unterminated object")
                    }
                    't' -> {
                        if (!raw.startsWith("true", pos)) throw IllegalArgumentException("Invalid token at $pos")
                        pos += 4
                        true
                    }
                    'f' -> {
                        if (!raw.startsWith("false", pos)) throw IllegalArgumentException("Invalid token at $pos")
                        pos += 5
                        false
                    }
                    'n' -> {
                        if (!raw.startsWith("null", pos)) throw IllegalArgumentException("Invalid token at $pos")
                        pos += 4
                        null
                    }
                    else -> {
                        val start = pos
                        while (pos < len && raw[pos] in "-0123456789.eE+") pos++
                        if (pos == start) throw IllegalArgumentException("Unexpected char '${raw[pos]}' at $pos")
                        val token = raw.substring(start, pos)
                        token.toLongOrNull() ?: token.toDoubleOrNull()
                            ?: throw IllegalArgumentException("Invalid number '$token'")
                    }
                }
            }

            val parsed = parseValue()
            @Suppress("UNCHECKED_CAST")
            return parsed as? Map<String, Any?> ?: throw IllegalArgumentException("Expected JSON object")
        }
    }
}
