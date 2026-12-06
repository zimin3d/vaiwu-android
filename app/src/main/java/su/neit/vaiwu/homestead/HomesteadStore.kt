package su.neit.vaiwu.homestead

import android.content.SharedPreferences

/**
 * Persists [HomesteadSaveState] in SharedPreferences using a self-contained
 * pure-Kotlin JSON codec (zero `org.json` dependency so JVM unit tests run natively).
 */
class HomesteadStore(private val prefs: SharedPreferences) {

    fun load(): HomesteadSaveState {
        val raw = prefs.getString(KEY_HOMESTEAD_JSON, null) ?: return HomesteadCatalog.defaultSaveState()
        return runCatching { decode(raw) }.getOrDefault(HomesteadCatalog.defaultSaveState())
    }

    fun save(state: HomesteadSaveState) {
        prefs.edit().putString(KEY_HOMESTEAD_JSON, encode(state)).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_HOMESTEAD_JSON).apply()
    }

    companion object {
        private const val KEY_HOMESTEAD_JSON = "homestead_state_v1"

        internal fun encode(state: HomesteadSaveState): String {
            val sb = StringBuilder(512)
            sb.append('{')
            sb.append("\"floor\":\"").append(state.floorStyle.id).append("\",")
            sb.append("\"wall\":\"").append(state.wallStyle.id).append("\",")
            sb.append("\"unlockedFloors\":[")
            state.unlockedFloors.sortedBy { it.ordinal }.forEachIndexed { idx, f ->
                if (idx > 0) sb.append(',')
                sb.append('"').append(f.id).append('"')
            }
            sb.append("],\"unlockedWalls\":[")
            state.unlockedWalls.sortedBy { it.ordinal }.forEachIndexed { idx, w ->
                if (idx > 0) sb.append(',')
                sb.append('"').append(w.id).append('"')
            }
            sb.append("],\"placed\":[")
            state.placed.forEachIndexed { idx, p ->
                if (idx > 0) sb.append(',')
                sb.append("{\"id\":").append(p.instanceId)
                    .append(",\"k\":\"").append(p.kind.id)
                    .append("\",\"x\":").append(p.tileX)
                    .append(",\"y\":").append(p.tileY)
                    .append('}')
            }
            sb.append("],\"inv\":{")
            state.inventory.entries.filter { it.value > 0 }.sortedBy { it.key.ordinal }.forEachIndexed { idx, (k, v) ->
                if (idx > 0) sb.append(',')
                sb.append('"').append(k.id).append("\":").append(v)
            }
            sb.append("}}")
            return sb.toString()
        }

        internal fun decode(raw: String): HomesteadSaveState {
            val root = parseJsonObject(raw)
            val floor = FloorStyle.fromId(root["floor"] as? String ?: "")
            val wall = WallStyle.fromId(root["wall"] as? String ?: "")

            val unlockedFloors = ((root["unlockedFloors"] as? List<*>)
                ?.mapNotNull { id -> (id as? String)?.let { FloorStyle.fromId(it) } }
                ?.toMutableSet() ?: mutableSetOf()).apply {
                add(FloorStyle.WarmWood)
                add(floor)
            }

            val unlockedWalls = ((root["unlockedWalls"] as? List<*>)
                ?.mapNotNull { id -> (id as? String)?.let { WallStyle.fromId(it) } }
                ?.toMutableSet() ?: mutableSetOf()).apply {
                add(WallStyle.TwilightViolet)
                add(wall)
            }

            val placed = (root["placed"] as? List<*>)?.mapNotNull { entry ->
                @Suppress("UNCHECKED_CAST")
                val obj = entry as? Map<String, Any?> ?: return@mapNotNull null
                val id = (obj["id"] as? Number)?.toInt() ?: return@mapNotNull null
                val kind = FurnitureKind.fromId(obj["k"] as? String ?: "") ?: return@mapNotNull null
                val x = (obj["x"] as? Number)?.toInt() ?: return@mapNotNull null
                val y = (obj["y"] as? Number)?.toInt() ?: return@mapNotNull null
                PlacedFurniture(instanceId = id, kind = kind, tileX = x, tileY = y)
            } ?: emptyList()

            val inv = LinkedHashMap<FurnitureKind, Int>()
            @Suppress("UNCHECKED_CAST")
            val invObj = root["inv"] as? Map<String, Any?>
            invObj?.forEach { (k, v) ->
                val kind = FurnitureKind.fromId(k) ?: return@forEach
                val count = (v as? Number)?.toInt() ?: return@forEach
                if (count > 0) inv[kind] = count
            }

            return HomesteadSaveState(
                floorStyle = floor,
                wallStyle = wall,
                unlockedFloors = unlockedFloors,
                unlockedWalls = unlockedWalls,
                placed = placed,
                inventory = inv,
            )
        }

        private fun parseJsonObject(raw: String): Map<String, Any?> {
            var pos = 0
            val len = raw.length
            fun skipWs() { while (pos < len && raw[pos].isWhitespace()) pos++ }
            fun parseString(): String {
                if (pos >= len || raw[pos] != '"') throw IllegalArgumentException("Expected '\"'")
                pos++
                val sb = StringBuilder()
                while (pos < len) {
                    val ch = raw[pos++]
                    if (ch == '"') return sb.toString()
                    if (ch == '\\' && pos < len) sb.append(raw[pos++]) else sb.append(ch)
                }
                throw IllegalArgumentException("Unterminated string")
            }
            fun parseValue(): Any? {
                skipWs()
                if (pos >= len) throw IllegalArgumentException("Unexpected EOF")
                return when (raw[pos]) {
                    '"' -> parseString()
                    '[' -> {
                        pos++
                        val list = ArrayList<Any?>()
                        skipWs()
                        if (pos < len && raw[pos] == ']') { pos++; return list }
                        while (pos < len) {
                            list.add(parseValue())
                            skipWs()
                            if (pos < len && raw[pos] == ',') pos++
                            else if (pos < len && raw[pos] == ']') { pos++; return list }
                            else throw IllegalArgumentException("Expected ',' or ']'")
                        }
                        throw IllegalArgumentException("Unterminated array")
                    }
                    '{' -> {
                        pos++
                        val map = LinkedHashMap<String, Any?>()
                        skipWs()
                        if (pos < len && raw[pos] == '}') { pos++; return map }
                        while (pos < len) {
                            skipWs()
                            val k = parseString()
                            skipWs()
                            if (pos >= len || raw[pos] != ':') throw IllegalArgumentException("Expected ':'")
                            pos++
                            map[k] = parseValue()
                            skipWs()
                            if (pos < len && raw[pos] == ',') pos++
                            else if (pos < len && raw[pos] == '}') { pos++; return map }
                            else throw IllegalArgumentException("Expected ',' or '}'")
                        }
                        throw IllegalArgumentException("Unterminated object")
                    }
                    't' -> { pos += 4; true }
                    'f' -> { pos += 5; false }
                    'n' -> { pos += 4; null }
                    else -> {
                        val start = pos
                        while (pos < len && raw[pos] in "-0123456789.eE+") pos++
                        val token = raw.substring(start, pos)
                        token.toLongOrNull() ?: token.toDoubleOrNull()
                            ?: throw IllegalArgumentException("Invalid number '$token'")
                    }
                }
            }
            @Suppress("UNCHECKED_CAST")
            return parseValue() as? Map<String, Any?> ?: throw IllegalArgumentException("Expected JSON object")
        }
    }
}
