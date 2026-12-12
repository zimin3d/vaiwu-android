package su.neit.vaiwu.party

import android.content.SharedPreferences
import su.neit.vaiwu.R

/**
 * Class-specific weapon categories: each heroine specialty can only equip
 * weapons of her matching [PartyWeaponType].
 */
enum class PartyWeaponType(
    val id: String,
    val nameRes: Int,
    val iconRes: Int,
) {
    Staff(
        id = "staff",
        nameRes = R.string.party_wtype_staff,
        iconRes = R.drawable.party_weapon_staff,
    ),
    Sword(
        id = "sword",
        nameRes = R.string.party_wtype_sword,
        iconRes = R.drawable.party_weapon_sword,
    ),
    Dagger(
        id = "dagger",
        nameRes = R.string.party_wtype_dagger,
        iconRes = R.drawable.party_weapon_dagger,
    ),
    Scepter(
        id = "scepter",
        nameRes = R.string.party_wtype_scepter,
        iconRes = R.drawable.party_weapon_scepter,
    ),
    ShieldHammer(
        id = "shield",
        nameRes = R.string.party_wtype_shield,
        iconRes = R.drawable.party_weapon_shield,
    ),
}

/** Rarity tier for display styling and upgrade cost scaling. */
enum class PartyWeaponRarity(val colorArgb: Long, val upgradeBaseCost: Int) {
    Common(0xFFB4B6D6L, 35),
    Rare(0xFF56C2FFL, 55),
    Epic(0xFFFFB74DL, 80),
}

/** Resolved effective stat bonuses of a weapon at a given upgrade level (`1..MAX_WEAPON_LEVEL`). */
data class PartyWeaponStats(
    val atk: Int,
    val hp: Int,
    val def: Int,
    val agi: Float,
    val superBonusPct: Float,
    val healBonusPct: Float,
)

/** Static definition of a craftable & upgradeable party weapon. */
data class PartyWeaponDef(
    val id: String,
    val type: PartyWeaponType,
    val rarity: PartyWeaponRarity,
    val nameRes: Int,
    val iconRes: Int,
    /** Coin cost to forge/unlock. `0` means starter weapon owned by default. */
    val craftPrice: Int,
    val baseAtk: Int,
    val atkPerLevel: Int,
    val baseHp: Int,
    val hpPerLevel: Int,
    val baseDef: Int,
    val defPerLevel: Int,
    val baseAgi: Float,
    val agiPerLevel: Float,
    val superBonusPct: Float = 0f,
    val healBonusPct: Float = 0f,
) {
    val isStarter: Boolean get() = craftPrice == 0

    fun statsAtLevel(level: Int): PartyWeaponStats {
        val clamped = level.coerceIn(1, PartyWeaponCatalog.MAX_WEAPON_LEVEL)
        val extra = clamped - 1
        return PartyWeaponStats(
            atk = baseAtk + atkPerLevel * extra,
            hp = baseHp + hpPerLevel * extra,
            def = baseDef + defPerLevel * extra,
            agi = baseAgi + agiPerLevel * extra,
            superBonusPct = superBonusPct + if (superBonusPct > 0f) extra * 3f else 0f,
            healBonusPct = healBonusPct + if (healBonusPct > 0f) extra * 4f else 0f,
        )
    }

    /** Coin cost to upgrade from [currentLevel] to `currentLevel + 1`, or `0` if already maxed. */
    fun upgradeCost(currentLevel: Int): Int {
        if (currentLevel >= PartyWeaponCatalog.MAX_WEAPON_LEVEL) return 0
        val lvl = currentLevel.coerceAtLeast(1)
        return rarity.upgradeBaseCost * lvl
    }
}

/** Resolved weapon + upgrade level equipped by a heroine entering battle. */
data class PartyEquippedWeapon(
    val weapon: PartyWeaponDef,
    val level: Int,
) {
    val stats: PartyWeaponStats get() = weapon.statsAtLevel(level)
}

/**
 * Catalog of all 12 class-specific weapons across the 5 specialties (`Staff`, `Sword`,
 * `Dagger`, `Scepter`, `ShieldHammer`).
 */
object PartyWeaponCatalog {
    const val MAX_WEAPON_LEVEL = 5

    val weapons: List<PartyWeaponDef> = listOf(
        // --- Staves (Mages: Aoi, Rin, Vesper) ---
        PartyWeaponDef(
            id = "staff_apprentice",
            type = PartyWeaponType.Staff,
            rarity = PartyWeaponRarity.Common,
            nameRes = R.string.party_weapon_staff_apprentice,
            iconRes = R.drawable.party_weapon_staff,
            craftPrice = 0,
            baseAtk = 6, atkPerLevel = 4,
            baseHp = 12, hpPerLevel = 8,
            baseDef = 1, defPerLevel = 1,
            baseAgi = 0.02f, agiPerLevel = 0.01f,
            superBonusPct = 5f,
        ),
        PartyWeaponDef(
            id = "staff_crimson",
            type = PartyWeaponType.Staff,
            rarity = PartyWeaponRarity.Rare,
            nameRes = R.string.party_weapon_staff_crimson,
            iconRes = R.drawable.survival_icon_w_aura,
            craftPrice = 90,
            baseAtk = 14, atkPerLevel = 6,
            baseHp = 16, hpPerLevel = 10,
            baseDef = 2, defPerLevel = 1,
            baseAgi = 0.03f, agiPerLevel = 0.015f,
            superBonusPct = 12f,
        ),
        PartyWeaponDef(
            id = "staff_astral",
            type = PartyWeaponType.Staff,
            rarity = PartyWeaponRarity.Epic,
            nameRes = R.string.party_weapon_staff_astral,
            iconRes = R.drawable.survival_icon_w_orbitals,
            craftPrice = 180,
            baseAtk = 20, atkPerLevel = 8,
            baseHp = 26, hpPerLevel = 14,
            baseDef = 3, defPerLevel = 2,
            baseAgi = 0.05f, agiPerLevel = 0.02f,
            superBonusPct = 18f,
        ),

        // --- Swords (Striker: Hina) ---
        PartyWeaponDef(
            id = "sword_steel",
            type = PartyWeaponType.Sword,
            rarity = PartyWeaponRarity.Common,
            nameRes = R.string.party_weapon_sword_steel,
            iconRes = R.drawable.party_weapon_sword,
            craftPrice = 0,
            baseAtk = 7, atkPerLevel = 4,
            baseHp = 18, hpPerLevel = 10,
            baseDef = 2, defPerLevel = 1,
            baseAgi = 0.04f, agiPerLevel = 0.015f,
        ),
        PartyWeaponDef(
            id = "sword_moon",
            type = PartyWeaponType.Sword,
            rarity = PartyWeaponRarity.Epic,
            nameRes = R.string.party_weapon_sword_moon,
            iconRes = R.drawable.shop_moon_blade,
            craftPrice = 160,
            baseAtk = 18, atkPerLevel = 7,
            baseHp = 32, hpPerLevel = 14,
            baseDef = 4, defPerLevel = 2,
            baseAgi = 0.08f, agiPerLevel = 0.025f,
            superBonusPct = 10f,
        ),

        // --- Daggers (Assassin: Akane) ---
        PartyWeaponDef(
            id = "dagger_wind",
            type = PartyWeaponType.Dagger,
            rarity = PartyWeaponRarity.Common,
            nameRes = R.string.party_weapon_dagger_wind,
            iconRes = R.drawable.party_weapon_dagger,
            craftPrice = 0,
            baseAtk = 7, atkPerLevel = 4,
            baseHp = 10, hpPerLevel = 7,
            baseDef = 1, defPerLevel = 1,
            baseAgi = 0.07f, agiPerLevel = 0.02f,
        ),
        PartyWeaponDef(
            id = "dagger_mirage",
            type = PartyWeaponType.Dagger,
            rarity = PartyWeaponRarity.Epic,
            nameRes = R.string.party_weapon_dagger_mirage,
            iconRes = R.drawable.survival_icon_w_daggers,
            craftPrice = 155,
            baseAtk = 17, atkPerLevel = 7,
            baseHp = 22, hpPerLevel = 10,
            baseDef = 2, defPerLevel = 1,
            baseAgi = 0.13f, agiPerLevel = 0.03f,
            superBonusPct = 8f,
        ),

        // --- Scepters (Healers / Light Supports: Yuki, Unicorn) ---
        PartyWeaponDef(
            id = "scepter_dawn",
            type = PartyWeaponType.Scepter,
            rarity = PartyWeaponRarity.Common,
            nameRes = R.string.party_weapon_scepter_dawn,
            iconRes = R.drawable.party_weapon_scepter,
            craftPrice = 0,
            baseAtk = 5, atkPerLevel = 3,
            baseHp = 24, hpPerLevel = 12,
            baseDef = 3, defPerLevel = 2,
            baseAgi = 0.02f, agiPerLevel = 0.01f,
            healBonusPct = 10f,
        ),
        PartyWeaponDef(
            id = "scepter_aurora",
            type = PartyWeaponType.Scepter,
            rarity = PartyWeaponRarity.Rare,
            nameRes = R.string.party_weapon_scepter_aurora,
            iconRes = R.drawable.survival_icon_w_pulse,
            craftPrice = 110,
            baseAtk = 11, atkPerLevel = 5,
            baseHp = 40, hpPerLevel = 18,
            baseDef = 5, defPerLevel = 2,
            baseAgi = 0.04f, agiPerLevel = 0.015f,
            healBonusPct = 22f,
            superBonusPct = 8f,
        ),
        PartyWeaponDef(
            id = "scepter_seraph",
            type = PartyWeaponType.Scepter,
            rarity = PartyWeaponRarity.Epic,
            nameRes = R.string.party_weapon_scepter_seraph,
            iconRes = R.drawable.survival_icon_w_lightning,
            craftPrice = 175,
            baseAtk = 15, atkPerLevel = 6,
            baseHp = 52, hpPerLevel = 22,
            baseDef = 7, defPerLevel = 3,
            baseAgi = 0.06f, agiPerLevel = 0.02f,
            healBonusPct = 32f,
            superBonusPct = 14f,
        ),

        // --- Shield-Hammers (Tank: Kolobok) ---
        PartyWeaponDef(
            id = "shield_oak",
            type = PartyWeaponType.ShieldHammer,
            rarity = PartyWeaponRarity.Common,
            nameRes = R.string.party_weapon_shield_oak,
            iconRes = R.drawable.party_weapon_shield,
            craftPrice = 0,
            baseAtk = 5, atkPerLevel = 3,
            baseHp = 38, hpPerLevel = 18,
            baseDef = 6, defPerLevel = 3,
            baseAgi = 0.01f, agiPerLevel = 0.01f,
        ),
        PartyWeaponDef(
            id = "shield_titan",
            type = PartyWeaponType.ShieldHammer,
            rarity = PartyWeaponRarity.Epic,
            nameRes = R.string.party_weapon_shield_titan,
            iconRes = R.drawable.shop_iron_armor,
            craftPrice = 165,
            baseAtk = 14, atkPerLevel = 5,
            baseHp = 78, hpPerLevel = 28,
            baseDef = 13, defPerLevel = 5,
            baseAgi = 0.03f, agiPerLevel = 0.015f,
            superBonusPct = 10f,
        ),
    )

    private val byIdMap: Map<String, PartyWeaponDef> = weapons.associateBy { it.id }

    fun byId(id: String): PartyWeaponDef? = byIdMap[id]

    fun weaponsForType(type: PartyWeaponType): List<PartyWeaponDef> =
        weapons.filter { it.type == type }

    fun starterWeapon(type: PartyWeaponType): PartyWeaponDef =
        weapons.first { it.type == type && it.isStarter }
}

/**
 * Immutable snapshot of owned weapon levels (`1..5`) and equipped weapon per heroine (`0..7`).
 */
data class PartyArmoryState(
    val weaponLevels: Map<String, Int>,
    val equippedByHero: Map<Int, String>,
) {
    fun isOwned(weaponId: String): Boolean = weaponLevels.containsKey(weaponId)

    fun levelOf(weaponId: String): Int = weaponLevels[weaponId] ?: 0

    fun equippedWeaponFor(characterId: Int): PartyEquippedWeapon {
        val spec = PartyBattleCatalog.heroSpec(characterId)
        val equippedId = equippedByHero[characterId]
        val weapon = equippedId
            ?.let { PartyWeaponCatalog.byId(it) }
            ?.takeIf { it.type == spec.weaponType && isOwned(it.id) }
            ?: PartyWeaponCatalog.starterWeapon(spec.weaponType)
        val level = (weaponLevels[weapon.id] ?: 1).coerceIn(1, PartyWeaponCatalog.MAX_WEAPON_LEVEL)
        return PartyEquippedWeapon(weapon = weapon, level = level)
    }

    fun canEquip(characterId: Int, weaponId: String): Boolean {
        val spec = PartyBattleCatalog.heroSpec(characterId)
        val weapon = PartyWeaponCatalog.byId(weaponId) ?: return false
        return weapon.type == spec.weaponType && isOwned(weaponId)
    }

    fun withCrafted(weaponId: String): PartyArmoryState {
        if (PartyWeaponCatalog.byId(weaponId) == null || isOwned(weaponId)) return this
        return copy(weaponLevels = weaponLevels + (weaponId to 1))
    }

    fun withUpgraded(weaponId: String): PartyArmoryState {
        val cur = weaponLevels[weaponId] ?: return this
        if (cur >= PartyWeaponCatalog.MAX_WEAPON_LEVEL) return this
        return copy(weaponLevels = weaponLevels + (weaponId to (cur + 1)))
    }

    fun withEquipped(characterId: Int, weaponId: String): PartyArmoryState {
        if (!canEquip(characterId, weaponId)) return this
        return copy(equippedByHero = equippedByHero + (characterId to weaponId))
    }

    fun loadoutMap(): Map<Int, PartyEquippedWeapon> =
        PartyBattleCatalog.heroSpecs.associate { spec ->
            spec.characterId to equippedWeaponFor(spec.characterId)
        }

    companion object {
        fun defaultState(): PartyArmoryState {
            val starters = PartyWeaponType.entries.associate { type ->
                PartyWeaponCatalog.starterWeapon(type).id to 1
            }
            val equipped = PartyBattleCatalog.heroSpecs.associate { spec ->
                spec.characterId to PartyWeaponCatalog.starterWeapon(spec.weaponType).id
            }
            return PartyArmoryState(weaponLevels = starters, equippedByHero = equipped)
        }
    }
}

/**
 * Pure-Kotlin SharedPreferences persistence for [PartyArmoryState] (zero `org.json`
 * dependency so JVM unit tests run cleanly).
 */
class PartyArmoryStore(private val prefs: SharedPreferences) {

    fun load(): PartyArmoryState {
        val raw = prefs.getString(KEY_ARMORY, null) ?: return PartyArmoryState.defaultState()
        return runCatching { decode(raw) }.getOrDefault(PartyArmoryState.defaultState())
    }

    fun save(state: PartyArmoryState) {
        prefs.edit().putString(KEY_ARMORY, encode(state)).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_ARMORY).apply()
    }

    companion object {
        private const val KEY_ARMORY = "party_armory_v1"

        internal fun encode(state: PartyArmoryState): String {
            val levelsPart = state.weaponLevels.entries
                .sortedBy { it.key }
                .joinToString(",") { "${it.key}=${it.value}" }
            val eqPart = state.equippedByHero.entries
                .sortedBy { it.key }
                .joinToString(",") { "${it.key}:${it.value}" }
            return "$levelsPart|$eqPart"
        }

        internal fun decode(raw: String): PartyArmoryState {
            val defaults = PartyArmoryState.defaultState()
            val parts = raw.split("|")
            if (parts.size != 2) return defaults

            val levels = defaults.weaponLevels.toMutableMap()
            parts[0].split(",").forEach { token ->
                val eqIdx = token.indexOf('=')
                if (eqIdx > 0) {
                    val id = token.substring(0, eqIdx)
                    val lvl = token.substring(eqIdx + 1).toIntOrNull()
                    if (PartyWeaponCatalog.byId(id) != null && lvl != null) {
                        levels[id] = lvl.coerceIn(1, PartyWeaponCatalog.MAX_WEAPON_LEVEL)
                    }
                }
            }

            val equipped = defaults.equippedByHero.toMutableMap()
            parts[1].split(",").forEach { token ->
                val colIdx = token.indexOf(':')
                if (colIdx > 0) {
                    val heroId = token.substring(0, colIdx).toIntOrNull()
                    val wId = token.substring(colIdx + 1)
                    if (heroId != null && heroId in PartyBattleCatalog.heroSpecs.indices) {
                        val weapon = PartyWeaponCatalog.byId(wId)
                        val spec = PartyBattleCatalog.heroSpec(heroId)
                        if (weapon != null && weapon.type == spec.weaponType && levels.containsKey(wId)) {
                            equipped[heroId] = wId
                        }
                    }
                }
            }

            return PartyArmoryState(weaponLevels = levels, equippedByHero = equipped)
        }
    }
}
