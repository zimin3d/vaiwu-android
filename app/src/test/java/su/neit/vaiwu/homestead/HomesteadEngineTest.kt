package su.neit.vaiwu.homestead

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomesteadEngineTest {

    @Test
    fun defaultRoomHasStarterFurnitureAndClearDoorway() {
        val engine = HomesteadEngine(HomesteadCatalog.defaultSaveState())
        val snap = engine.snapshot()
        assertEquals(HomesteadZone.HouseInterior, snap.zone)
        assertTrue(snap.placedFurniture.isNotEmpty())
        assertTrue(engine.isTileWalkable(HomesteadCatalog.HOUSE_DOOR_X, HomesteadCatalog.HOUSE_DOOR_Y))
        assertTrue(engine.isTileWalkable(HomesteadCatalog.HOUSE_DOOR_X + 1, HomesteadCatalog.HOUSE_DOOR_Y))
        assertFalse(engine.canPlace(FurnitureKind.Chair, HomesteadCatalog.HOUSE_DOOR_X, HomesteadCatalog.HOUSE_DOOR_Y))
        assertFalse(engine.canPlace(FurnitureKind.Chair, 2, 0)) // wall row
    }

    @Test
    fun tapWalkTriggersDoorTransitionToYardAndBack() {
        val engine = HomesteadEngine(HomesteadCatalog.defaultSaveState())
        assertTrue(engine.tapTile(HomesteadCatalog.HOUSE_DOOR_X, HomesteadCatalog.HOUSE_DOOR_Y))

        var enteredYard = false
        for (i in 0 until 120) {
            val events = engine.step(0.05f)
            if (HomesteadEvent.EnteredYard in events) {
                enteredYard = true
                break
            }
        }
        assertTrue("Heroine should walk to door and enter yard", enteredYard)
        assertEquals(HomesteadZone.YardExterior, engine.currentZone)

        // Tap cottage door to return inside
        assertTrue(engine.tapTile(HomesteadCatalog.YARD_DOOR_X, HomesteadCatalog.YARD_DOOR_Y))
        var enteredHouse = false
        for (i in 0 until 120) {
            val events = engine.step(0.05f)
            if (HomesteadEvent.EnteredHouse in events) {
                enteredHouse = true
                break
            }
        }
        assertTrue("Heroine should walk back into house", enteredHouse)
        assertEquals(HomesteadZone.HouseInterior, engine.currentZone)
    }

    @Test
    fun tapInteractiveFurnitureWalksAdjacentAndEmitsAction() {
        val engine = HomesteadEngine(HomesteadCatalog.defaultSaveState())
        // Starter bed is at (1, 2) 2x2
        assertTrue(engine.tapTile(1, 2))
        var sleepTriggered = false
        for (i in 0 until 200) {
            val events = engine.step(0.05f)
            if (HomesteadEvent.OpenSleep in events) {
                sleepTriggered = true
                break
            }
        }
        assertTrue("Tapping bed should emit OpenSleep upon arrival", sleepTriggered)

        // Switch to yard and tap mailbox
        engine.toggleZone()
        val mailbox = HomesteadCatalog.yardProps.first { it.action == FurnitureAction.Mailbox }
        assertTrue(engine.tapTile(mailbox.tileX, mailbox.tileY))
        var mailboxChecked = false
        for (i in 0 until 200) {
            val events = engine.step(0.05f)
            if (HomesteadEvent.CheckMailbox in events) {
                mailboxChecked = true
                break
            }
        }
        assertTrue("Tapping mailbox in yard should emit CheckMailbox", mailboxChecked)
        // Regression guard: yard props must stay grounded with their shadows (no large negative Y offset)
        for (prop in HomesteadCatalog.yardProps) {
            assertTrue(
                "Yard prop ${prop.id} anchorYOffsetTiles=${prop.anchorYOffsetTiles} should stay grounded",
                prop.anchorYOffsetTiles >= -0.2f,
            )
        }
    }

    @Test
    fun editorPlacementMovePickupAndRugLayering() {
        val engine = HomesteadEngine(HomesteadCatalog.defaultSaveState())
        // Starter inventory has 1 Chair
        assertEquals(1, engine.snapshot().inventory[FurnitureKind.Chair])
        // Place Chair on open tile (3, 5)
        assertTrue(engine.placeFromInventory(FurnitureKind.Chair, 3, 5))
        assertEquals(null, engine.snapshot().inventory[FurnitureKind.Chair])

        val placedChair = engine.furnitureAtTile(3, 5)
        assertNotNull(placedChair)
        assertEquals(FurnitureKind.Chair, placedChair!!.kind)

        // Cannot place another solid item on the same tile
        engine.addPurchasedFurniture(FurnitureKind.Plushie, 1)
        assertFalse(engine.placeFromInventory(FurnitureKind.Plushie, 3, 5))

        // Can place solid Plushie on top of walkable Rug at (4, 5) where Table (4..5, 4) is not covering
        assertTrue(engine.placeFromInventory(FurnitureKind.Plushie, 4, 5))

        // Move Chair to (2, 5)
        assertTrue(engine.movePlaced(placedChair.instanceId, 2, 5))
        assertEquals(FurnitureKind.Chair, engine.furnitureAtTile(2, 5)?.kind)

        // Pick up Chair back to inventory
        assertTrue(engine.pickUpToInventory(placedChair.instanceId))
        assertEquals(1, engine.snapshot().inventory[FurnitureKind.Chair])
    }

    @Test
    fun homesteadStoreRoundTripsJsonCleanly() {
        val original = HomesteadSaveState(
            floorStyle = FloorStyle.DarkParquet,
            wallStyle = WallStyle.ForestSage,
            unlockedFloors = setOf(FloorStyle.WarmWood, FloorStyle.DarkParquet, FloorStyle.CozyCarpet),
            unlockedWalls = setOf(WallStyle.TwilightViolet, WallStyle.ForestSage),
            placed = listOf(
                PlacedFurniture(1, FurnitureKind.Bed, 1, 2),
                PlacedFurniture(2, FurnitureKind.Fireplace, 4, 2),
                PlacedFurniture(3, FurnitureKind.Rug, 3, 4),
            ),
            inventory = mapOf(
                FurnitureKind.Chair to 2,
                FurnitureKind.Plushie to 1,
            ),
        )
        val decoded = HomesteadStore.decode(HomesteadStore.encode(original))
        assertEquals(original, decoded)
    }

    @Test
    fun furnitureHitAtSelectsTallFurnitureAndClampedOriginStaysInRoom() {
        val engine = HomesteadEngine(HomesteadCatalog.defaultSaveState())
        // Wardrobe is tall (visualScale 1.45) at (8, 2): tapping upper visual tile (8, 1) must still hit it
        val hitUpper = engine.furnitureHitAt(8, 1)
        assertNotNull("Tapping upper half of tall wardrobe should select it", hitUpper)
        assertEquals(FurnitureKind.Wardrobe, hitUpper!!.kind)

        // Clamping a 2x2 Bed dragged past right/bottom/top bounds stays cleanly inside floor
        assertEquals(8 to 6, engine.clampedPlacementOrigin(FurnitureKind.Bed, 12, 12))
        assertEquals(0 to HomesteadCatalog.HOUSE_WALL_ROWS, engine.clampedPlacementOrigin(FurnitureKind.Bed, -2, 0))
    }

    @Test
    fun furnitureProportionsAndHouseArchitectureAssetsAreBalanced() {
        // Tall 1x1 furniture must stand taller than the 1.75-tile heroine
        assertTrue(FurnitureKind.Wardrobe.visualScale >= 2.0f)
        assertTrue(FurnitureKind.Bookshelf.visualScale >= 2.0f)
        assertTrue(FurnitureKind.Lamp.visualScale >= 1.75f)
        // 2x1 furniture must not balloon wildly past its 2-tile footprint
        assertTrue(FurnitureKind.Table.visualScale <= 1.05f)
        assertTrue(FurnitureKind.Fireplace.visualScale <= 1.25f)
        // All 3 wall styles, window, door, and 8 character sleeping-in-bed sprites must be registered
        val assets = HomesteadCatalog.allAssetFiles().toSet()
        assertTrue(HomesteadCatalog.HOUSE_WINDOW_ASSET in assets)
        assertTrue(HomesteadCatalog.HOUSE_DOOR_ASSET in assets)
        WallStyle.entries.forEach { assertTrue("${it.assetFile} missing", it.assetFile in assets) }
        su.neit.vaiwu.characterIds.forEach { slug ->
            val bedSleep = HomesteadCatalog.bedSleepAssetFor(slug)
            assertTrue("$bedSleep missing from catalog", bedSleep in assets)
        }
    }
}
