package su.neit.vaiwu

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Every image the code can ask for must be in the shipped asset folder. A
 * missing file does not crash the app: the sprite just stays an empty box.
 * This test makes that failure visible in CI instead.
 */
class AssetCatalogTest {

    private val assets = File("src/main/assets")

    private fun missing(names: Collection<String>): List<String> =
        names.distinct().filterNot { File(assets, it).isFile }

    @Test
    fun everyCharacterEmotionSpriteExists() {
        val names = characterIds.flatMap { character ->
            emotionIds.map { emotion -> "sprite_${character}_$emotion.png" }
        }
        assertEquals(emptyList<String>(), missing(names))
    }

    @Test
    fun everyCharacterHasTwoWalkFrames() {
        val names = characterIds.flatMap { character ->
            listOf("sprite_${character}_walk_01.png", "sprite_${character}_walk_02.png")
        }
        assertEquals(emptyList<String>(), missing(names))
    }

    @Test
    fun everyMonsterSpriteExists() {
        val names = (0 until 6).map { monsterAsset(it) }
        assertEquals(emptyList<String>(), missing(names))
    }

    @Test
    fun everyHomeAndBattleBackgroundExists() {
        val names = (0 until 24).flatMap { hour ->
            listOf(homeBackgroundForHour(hour), battleBackgroundForHour(hour))
        }
        assertEquals(emptyList<String>(), missing(names))
    }

    @Test
    fun everyTacticalCoverAndArenaAssetExists() {
        val coverNames = su.neit.vaiwu.combat.CoverKind.entries.map {
            su.neit.vaiwu.combat.coverAssetName(it)
        }
        val arenaNames = su.neit.vaiwu.combat.ArenaTheme.entries.mapNotNull {
            su.neit.vaiwu.combat.arenaBackdropAssetName(it)
        }
        assertEquals(emptyList<String>(), missing(coverNames + arenaNames))
    }

    @Test
    fun animatedSpriteSequencesExistForAkaneAndAoi() {
        val available = assets.list()?.toSet().orEmpty()
        assertEquals(4, resolveSpriteFrames("sprite_akane_idle", available).size)
        assertEquals(3, resolveSpriteFrames("sprite_akane_happy", available).size)
        assertEquals(3, resolveSpriteFrames("sprite_akane_sleepy", available).size)
        assertEquals(3, resolveSpriteFrames("sprite_aoi_idle", available).size)
    }

    @Test
    fun everySurvivalPickupFloorAndIconAssetExists() {
        val pickupNames = su.neit.vaiwu.survival.SurvivalPickupKind.entries.map {
            su.neit.vaiwu.survival.pickupAssetName(it)
        }
        val enemyNames = su.neit.vaiwu.survival.SurvivalEnemyKind.entries.map { it.assetFile }
        val floorNames = su.neit.vaiwu.survival.SurvivalMapKind.entries.flatMap { it.floorTiles + it.previewTile }
        val obstacleNames = su.neit.vaiwu.survival.SurvivalObstacleKind.entries.map { it.assetFile }
        assertEquals(emptyList<String>(), missing(pickupNames + enemyNames + floorNames + obstacleNames))

        val drawables = File("src/main/res/drawable")
        val requiredDrawables = listOf(
            "survival_icon_w_pulse.png",
            "survival_icon_w_blade.png",
            "survival_icon_w_bolt.png",
            "survival_icon_w_orbitals.png",
            "survival_icon_w_daggers.png",
            "survival_icon_w_lightning.png",
            "survival_icon_w_aura.png",
            "survival_icon_p_boots.png",
            "survival_icon_p_magnet.png",
            "survival_icon_p_haste.png",
            "survival_icon_p_heart.png",
            "survival_icon_p_power.png",
            "survival_icon_p_multishot.png",
            "survival_skill_aoi.png",
            "survival_skill_hina.png",
            "survival_skill_rin.png",
            "survival_skill_yuki.png",
            "survival_skill_akane.png",
            "survival_skill_uni.png",
            "survival_skill_kolobok.png",
            "survival_skill_vesper.png",
        )
        val missingDrawables = requiredDrawables.filterNot { File(drawables, it).isFile }
        assertEquals(emptyList<String>(), missingDrawables)
    }

    @Test
    fun everyMonsterHasFourAnimationFrames() {
        val available = assets.list()?.toSet().orEmpty()
        val incomplete = su.neit.vaiwu.survival.SurvivalEnemyKind.entries.mapNotNull { kind ->
            val base = kind.assetFile.removeSuffix(".png")
            val count = resolveSpriteFrames(base, available).size
            if (count < 4) "$base=$count" else null
        }
        assertEquals("Every monster must ship 4 animation frames: $incomplete", emptyList<String>(), incomplete)
    }

    @Test
    fun everyHomesteadAssetExists() {
        val names = su.neit.vaiwu.homestead.HomesteadCatalog.allAssetFiles()
        assertEquals(emptyList<String>(), missing(names))
    }

    @Test
    fun everyPartyHeroineHasEightBattleIdleFrames() {
        val available = assets.list()?.toSet().orEmpty()
        val incomplete = su.neit.vaiwu.party.PartyBattleCatalog.heroSpecs.mapNotNull { spec ->
            val base = "sprite_${spec.slug}_battle_idle"
            val count = resolveSpriteFrames(base, available).size
            if (count < 8) "$base=$count" else null
        }
        assertEquals("Every party heroine must ship 8 battle idle frames: $incomplete", emptyList<String>(), incomplete)
    }

    @Test
    fun everyPartyHeroineHasEightBattleAttackFrames() {
        val available = assets.list()?.toSet().orEmpty()
        val incomplete = su.neit.vaiwu.party.PartyBattleCatalog.heroSpecs.mapNotNull { spec ->
            val base = "sprite_${spec.slug}_battle_attack"
            val count = resolveSpriteFrames(base, available).size
            if (count < 8) "$base=$count" else null
        }
        assertEquals("Every party heroine must ship 8 battle attack frames: $incomplete", emptyList<String>(), incomplete)
    }
}
