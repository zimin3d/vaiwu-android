package su.neit.vaiwu

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists [ProfileStats] and claimed/announced achievement IDs in SharedPreferences.
 * Uses pure JSON encoding via `org.json` so round-trip serialization stays lean and deterministic.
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
            val root = JSONObject()
                .put("careActions", s.careActions)
                .put("feeds", s.feeds)
                .put("hugsAndTalks", s.hugsAndTalks)
                .put("cures", s.cures)
                .put("maxDaysTogether", s.maxDaysTogether)
                .put("perfectCareReached", s.perfectCareReached)
                .put("coinsEarned", s.coinsEarned)
                .put("coinsSpent", s.coinsSpent)
                .put("itemsBought", s.itemsBought)
                .put("potionsBought", s.potionsBought)
                .put("fullEquipReached", s.fullEquipReached)
                .put("battlesWon", s.battlesWon)
                .put("battlesLost", s.battlesLost)
                .put("dungeonsCleared", s.dungeonsCleared)
                .put("flawlessBattleWins", s.flawlessBattleWins)
                .put("survivalRuns", s.survivalRuns)
                .put("survivalWins", s.survivalWins)
                .put("survivalBestTimeSec", s.survivalBestTimeSec)
                .put("survivalTotalKills", s.survivalTotalKills)
                .put("survivalBestKills", s.survivalBestKills)
                .put("survivalTotalEvolutions", s.survivalTotalEvolutions)
                .put("survivalBestEvolutions", s.survivalBestEvolutions)
                .put("miniGamesWon", s.miniGamesWon)
                .put("rpsCurrentStreak", s.rpsCurrentStreak)
                .put("rpsBestStreak", s.rpsBestStreak)
                .put("chatMessagesSent", s.chatMessagesSent)
                .put("claimed", JSONArray(progress.claimedIds.sorted()))
                .put("announced", JSONArray(progress.announcedIds.sorted()))
            return root.toString()
        }

        internal fun decode(raw: String): StoredProgress {
            val root = JSONObject(raw)
            val stats = ProfileStats(
                careActions = root.optInt("careActions", 0),
                feeds = root.optInt("feeds", 0),
                hugsAndTalks = root.optInt("hugsAndTalks", 0),
                cures = root.optInt("cures", 0),
                maxDaysTogether = root.optInt("maxDaysTogether", 1).coerceAtLeast(1),
                perfectCareReached = root.optBoolean("perfectCareReached", false),
                coinsEarned = root.optInt("coinsEarned", 0),
                coinsSpent = root.optInt("coinsSpent", 0),
                itemsBought = root.optInt("itemsBought", 0),
                potionsBought = root.optInt("potionsBought", 0),
                fullEquipReached = root.optBoolean("fullEquipReached", false),
                battlesWon = root.optInt("battlesWon", 0),
                battlesLost = root.optInt("battlesLost", 0),
                dungeonsCleared = root.optInt("dungeonsCleared", 0),
                flawlessBattleWins = root.optInt("flawlessBattleWins", 0),
                survivalRuns = root.optInt("survivalRuns", 0),
                survivalWins = root.optInt("survivalWins", 0),
                survivalBestTimeSec = root.optInt("survivalBestTimeSec", 0),
                survivalTotalKills = root.optInt("survivalTotalKills", 0),
                survivalBestKills = root.optInt("survivalBestKills", 0),
                survivalTotalEvolutions = root.optInt("survivalTotalEvolutions", 0),
                survivalBestEvolutions = root.optInt("survivalBestEvolutions", 0),
                miniGamesWon = root.optInt("miniGamesWon", 0),
                rpsCurrentStreak = root.optInt("rpsCurrentStreak", 0),
                rpsBestStreak = root.optInt("rpsBestStreak", 0),
                chatMessagesSent = root.optInt("chatMessagesSent", 0),
            )
            return StoredProgress(
                stats = stats,
                claimedIds = decodeStringSet(root.optJSONArray("claimed")),
                announcedIds = decodeStringSet(root.optJSONArray("announced")),
            )
        }

        private fun decodeStringSet(arr: JSONArray?): Set<String> {
            if (arr == null) return emptySet()
            val out = LinkedHashSet<String>(arr.length())
            for (i in 0 until arr.length()) {
                val value = arr.optString(i, "")
                if (value.isNotEmpty()) out.add(value)
            }
            return out
        }
    }
}
