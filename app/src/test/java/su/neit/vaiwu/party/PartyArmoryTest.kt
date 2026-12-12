package su.neit.vaiwu.party

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyArmoryTest {

    @Test
    fun everyWeaponTypeHasStarterAndMultipleWeapons() {
        for (type in PartyWeaponType.entries) {
            val weapons = PartyWeaponCatalog.weaponsForType(type)
            assertTrue("Expected >= 2 weapons for $type", weapons.size >= 2)
            assertEquals(1, weapons.count { it.isStarter })
            assertTrue(PartyWeaponCatalog.starterWeapon(type).isStarter)
        }
        assertEquals(12, PartyWeaponCatalog.weapons.size)
        assertEquals(12, PartyWeaponCatalog.weapons.map { it.id }.toSet().size)
    }

    @Test
    fun heroSpecialtyEnforcesMatchingWeaponTypeOnly() {
        // Rin (id=2) is a Staff mage; Hina (id=1) is a Sword striker; Kolobok (id=6) is a ShieldHammer tank.
        assertEquals(PartyWeaponType.Staff, PartyBattleCatalog.heroSpec(2).weaponType)
        assertEquals(PartyWeaponType.Sword, PartyBattleCatalog.heroSpec(1).weaponType)
        assertEquals(PartyWeaponType.Dagger, PartyBattleCatalog.heroSpec(4).weaponType)
        assertEquals(PartyWeaponType.Scepter, PartyBattleCatalog.heroSpec(3).weaponType)
        assertEquals(PartyWeaponType.ShieldHammer, PartyBattleCatalog.heroSpec(6).weaponType)

        var state = PartyArmoryState.defaultState()
        state = state.withCrafted("staff_crimson").withCrafted("sword_moon").withCrafted("shield_titan")

        assertTrue("Mage Rin can equip Staff", state.canEquip(2, "staff_crimson"))
        assertFalse("Mage Rin cannot equip Sword", state.canEquip(2, "sword_moon"))
        assertFalse("Mage Rin cannot equip ShieldHammer", state.canEquip(2, "shield_titan"))

        assertTrue("Striker Hina can equip Sword", state.canEquip(1, "sword_moon"))
        assertFalse("Striker Hina cannot equip Staff", state.canEquip(1, "staff_crimson"))

        val updated = state.withEquipped(2, "sword_moon")
        assertEquals("staff_apprentice", updated.equippedWeaponFor(2).weapon.id)

        val validEquip = state.withEquipped(2, "staff_crimson")
        assertEquals("staff_crimson", validEquip.equippedWeaponFor(2).weapon.id)
    }

    @Test
    fun weaponUpgradeScalesStatsAndCapsAtMaxLevel() {
        val weapon = PartyWeaponCatalog.byId("staff_astral")!!
        var state = PartyArmoryState.defaultState().withCrafted(weapon.id)
        assertEquals(1, state.levelOf(weapon.id))

        val lvl1Stats = weapon.statsAtLevel(1)
        repeat(10) {
            state = state.withUpgraded(weapon.id)
        }
        assertEquals(PartyWeaponCatalog.MAX_WEAPON_LEVEL, state.levelOf(weapon.id))
        assertEquals(0, weapon.upgradeCost(PartyWeaponCatalog.MAX_WEAPON_LEVEL))
        assertTrue(weapon.upgradeCost(1) > 0)

        val maxStats = weapon.statsAtLevel(PartyWeaponCatalog.MAX_WEAPON_LEVEL)
        assertTrue("Upgrading must increase ATK", maxStats.atk > lvl1Stats.atk)
        assertTrue("Upgrading must increase HP", maxStats.hp > lvl1Stats.hp)
        assertTrue("Upgrading must increase super gauge bonus", maxStats.superBonusPct > lvl1Stats.superBonusPct)
    }

    @Test
    fun armoryStoreEncodeDecodeRoundTripPreservesStateAndRejectsWrongSpecialty() {
        var state = PartyArmoryState.defaultState()
            .withCrafted("staff_crimson")
            .withUpgraded("staff_crimson")
            .withUpgraded("staff_crimson")
            .withEquipped(2, "staff_crimson")
            .withCrafted("dagger_mirage")
            .withEquipped(4, "dagger_mirage")

        val encoded = PartyArmoryStore.encode(state)
        val decoded = PartyArmoryStore.decode(encoded)

        assertEquals(3, decoded.levelOf("staff_crimson"))
        assertEquals("staff_crimson", decoded.equippedWeaponFor(2).weapon.id)
        assertEquals("dagger_mirage", decoded.equippedWeaponFor(4).weapon.id)

        // Tampered payload trying to equip a Sword on Mage Rin (id=2) must fall back to starter Staff.
        val tampered = PartyArmoryStore.decode("sword_moon=5|2:sword_moon")
        assertEquals(PartyWeaponType.Staff, tampered.equippedWeaponFor(2).weapon.type)
    }

    @Test
    fun upgradedWeaponsBoostHeroHpAndDamageInLivePartyBattle() {
        val squad = listOf(2, 1, 4, 3, 6)

        val baseEngine = PartyBattleEngine(
            stage = PartyStageKind.ArenaGolem,
            partyCharacterIds = squad,
            heroLevel = 3,
            seed = 99L,
            weaponLoadout = emptyMap(),
        )

        var maxArmory = PartyArmoryState.defaultState()
            .withCrafted("staff_astral")
            .withCrafted("sword_moon")
            .withCrafted("dagger_mirage")
            .withEquipped(2, "staff_astral")
            .withEquipped(1, "sword_moon")
            .withEquipped(4, "dagger_mirage")
        repeat(4) {
            maxArmory = maxArmory
                .withUpgraded("staff_astral")
                .withUpgraded("sword_moon")
                .withUpgraded("dagger_mirage")
        }

        val armedEngine = PartyBattleEngine(
            stage = PartyStageKind.ArenaGolem,
            partyCharacterIds = squad,
            heroLevel = 3,
            seed = 99L,
            weaponLoadout = maxArmory.loadoutMap(),
        )

        // Immediate HP boost check on frontline slot 0 (Rin with Lv.5 Astral Staff)
        val baseRinHp = baseEngine.snapshot().frontline.first { it.characterId == 2 }.maxHp
        val armedRinHp = armedEngine.snapshot().frontline.first { it.characterId == 2 }.maxHp
        assertTrue("Upgraded weapon must boost hero max HP ($armedRinHp > $baseRinHp)", armedRinHp > baseRinHp)

        // Run both engines in Auto-Battle for 20s and compare damage output
        baseEngine.toggleAutoBattle()
        armedEngine.toggleAutoBattle()
        repeat(400) {
            baseEngine.step(0.05f)
            armedEngine.step(0.05f)
        }

        val baseDmg = baseEngine.snapshot().totalDamageDealt
        val armedDmg = armedEngine.snapshot().totalDamageDealt
        assertTrue("Upgraded weapons must deal significantly more damage ($armedDmg > $baseDmg)", armedDmg > baseDmg)
    }
}
