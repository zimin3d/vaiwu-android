package su.neit.vaiwu.homestead

import su.neit.vaiwu.characterIds

/**
 * Static geometry, starter furnishings, and exterior yard layout for Homestead.
 */
object HomesteadCatalog {
    // Interior room dimensions (tiles)
    const val HOUSE_WIDTH = 10
    const val HOUSE_HEIGHT = 8
    const val HOUSE_WALL_ROWS = 2
    // Left-wall arched wooden door threshold
    const val HOUSE_DOOR_X = 0
    const val HOUSE_DOOR_Y = 4

    // Exterior yard dimensions (tiles)
    const val YARD_WIDTH = 14
    const val YARD_HEIGHT = 12
    // Rows 0..4 are sky, cottage roof, tree & wooden fence — strictly non-walkable!
    const val YARD_HORIZON_ROWS = 5
    // Cobblestone steps right in front of the cottage's real wooden door on the left
    const val YARD_DOOR_X = 1
    const val YARD_DOOR_Y = 5

    const val YARD_GRASS_ASSET = "homestead_yard_grass.png"
    const val YARD_PATH_ASSET = "survival_floor_forest_path.png"
    const val YARD_CLOVER_ASSET = "survival_floor_forest_clover.png"
    const val HOUSE_WINDOW_ASSET = "homestead_window.png"
    const val HOUSE_DOOR_ASSET = "homestead_door.png"
    const val DIORAMA_YARD_ASSET = "homestead_bg_yard.png"

    /** Full widescreen 2.5D anime diorama room backdrop matching [wallStyle]. */
    fun dioramaRoomAsset(wallStyle: WallStyle): String = when (wallStyle) {
        WallStyle.TwilightViolet -> "homestead_bg_room_twilight.png"
        WallStyle.WarmCream -> "homestead_bg_room_cream.png"
        WallStyle.ForestSage -> "homestead_bg_room_sage.png"
    }

    /** Cozy starter room so the player immediately sees a lived-in home + 1 spare chair to place. */
    fun defaultSaveState(): HomesteadSaveState = HomesteadSaveState(
        floorStyle = FloorStyle.WarmWood,
        wallStyle = WallStyle.TwilightViolet,
        unlockedFloors = setOf(FloorStyle.WarmWood),
        unlockedWalls = setOf(WallStyle.TwilightViolet),
        placed = listOf(
            PlacedFurniture(1, FurnitureKind.Rug, tileX = 4, tileY = 4),
            PlacedFurniture(2, FurnitureKind.Bed, tileX = 1, tileY = 2),
            PlacedFurniture(3, FurnitureKind.Wardrobe, tileX = 8, tileY = 2),
            PlacedFurniture(4, FurnitureKind.Chest, tileX = 7, tileY = 2),
            PlacedFurniture(5, FurnitureKind.Table, tileX = 4, tileY = 4),
            PlacedFurniture(6, FurnitureKind.Lamp, tileX = 6, tileY = 2),
            PlacedFurniture(7, FurnitureKind.Plant, tileX = 9, tileY = 2),
        ),
        inventory = mapOf(
            FurnitureKind.Chair to 1,
        ),
    )

    /** Exterior yard props: cottage facade with front door, mailbox, trees, bushes, boulders. */
    val yardProps: List<YardProp> = listOf(
        YardProp(
            id = "cottage",
            assetFile = "homestead_cottage.png",
            tileX = 0,
            tileY = 2,
            widthTiles = 3,
            heightTiles = 3,
            solid = true,
            visualScale = 1.04f,
            anchorYOffsetTiles = 0.08f,
            action = FurnitureAction.DoorToHouse,
        ),
        YardProp(
            id = "mailbox",
            assetFile = "homestead_mailbox.png",
            tileX = 4,
            tileY = 6,
            widthTiles = 1,
            heightTiles = 1,
            solid = true,
            visualScale = 1.15f,
            action = FurnitureAction.Mailbox,
        ),
        YardProp(
            id = "tree_sakura_left",
            assetFile = "survival_obs_tree_sakura.png",
            tileX = 1,
            tileY = 2,
            widthTiles = 1,
            heightTiles = 1,
            solid = true,
            visualScale = 2.25f,
            anchorYOffsetTiles = 0f,
        ),
        YardProp(
            id = "tree_oak_right",
            assetFile = "survival_obs_tree_oak.png",
            tileX = 12,
            tileY = 2,
            widthTiles = 1,
            heightTiles = 1,
            solid = true,
            visualScale = 2.25f,
            anchorYOffsetTiles = 0f,
        ),
        YardProp(
            id = "tree_pine_bl",
            assetFile = "survival_obs_tree_pine.png",
            tileX = 1,
            tileY = 9,
            widthTiles = 1,
            heightTiles = 1,
            solid = true,
            visualScale = 2.35f,
            anchorYOffsetTiles = 0f,
        ),
        YardProp(
            id = "tree_pine_br",
            assetFile = "survival_obs_tree_pine.png",
            tileX = 12,
            tileY = 9,
            widthTiles = 1,
            heightTiles = 1,
            solid = true,
            visualScale = 2.35f,
            anchorYOffsetTiles = 0f,
        ),
        YardProp(
            id = "bush_1",
            assetFile = "survival_obs_bush.png",
            tileX = 4,
            tileY = 3,
            widthTiles = 1,
            heightTiles = 1,
            solid = true,
            visualScale = 1.15f,
        ),
        YardProp(
            id = "bush_2",
            assetFile = "survival_obs_bush.png",
            tileX = 10,
            tileY = 3,
            widthTiles = 1,
            heightTiles = 1,
            solid = true,
            visualScale = 1.15f,
        ),
        YardProp(
            id = "boulder_1",
            assetFile = "cover_boulder.png",
            tileX = 3,
            tileY = 8,
            widthTiles = 1,
            heightTiles = 1,
            solid = true,
            visualScale = 1.10f,
        ),
    )

    /** True if exterior tile `(tx, ty)` is part of the stone walkway leading from the cottage door. */
    fun isYardPathTile(tx: Int, ty: Int): Boolean {
        if (tx in 6..7 && ty in 4..11) return true
        if (ty == 5 && tx == 8) return true
        return false
    }

    /** True if exterior tile `(tx, ty)` gets decorative wildflowers/clover. */
    fun isYardCloverTile(tx: Int, ty: Int): Boolean {
        if (isYardPathTile(tx, ty)) return false
        val h = ((tx * 73856093) xor (ty * 19349663)) and 0x7FFFFFFF
        return (h % 5) == 0
    }

    /** Returns the sleeping-in-bed sprite filename for a built-in character [characterSlug]. */
    fun bedSleepAssetFor(characterSlug: String): String = "sprite_${characterSlug}_bed_sleep.png"

    /** All required Homestead-specific asset filenames for [AssetCatalogTest]. */
    fun allAssetFiles(): List<String> = buildList {
        add(YARD_GRASS_ASSET)
        add(YARD_PATH_ASSET)
        add(YARD_CLOVER_ASSET)
        add(HOUSE_WINDOW_ASSET)
        add(HOUSE_DOOR_ASSET)
        add(DIORAMA_YARD_ASSET)
        WallStyle.entries.forEach { add(dioramaRoomAsset(it)) }
        FloorStyle.entries.forEach { add(it.assetFile) }
        WallStyle.entries.forEach { add(it.assetFile) }
        FurnitureKind.entries.forEach { add(it.assetFile) }
        yardProps.forEach { add(it.assetFile) }
        characterIds.forEach { add(bedSleepAssetFor(it)) }
    }.distinct()
}
