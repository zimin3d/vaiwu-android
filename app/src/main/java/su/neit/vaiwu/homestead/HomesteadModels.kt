package su.neit.vaiwu.homestead

/** Active map inside the Homestead screen. */
enum class HomesteadZone {
    HouseInterior,
    YardExterior,
}

/** Tabs for the Homestead backpack inventory and furniture shop. */
enum class HomesteadItemCategory {
    Furniture,
    Decor,
    Surface,
    Resources,
}

/** Interactive behavior triggered when the heroine approaches or taps an object. */
enum class FurnitureAction {
    None,
    Sleep,
    Feed,
    Wardrobe,
    Inventory,
    DoorToYard,
    DoorToHouse,
    Mailbox,
}

/** Selectable interior floor finishes. */
enum class FloorStyle(
    val id: String,
    val assetFile: String,
    val price: Int,
    val fallbackColor: Long,
) {
    WarmWood("warm_wood", "homestead_floor_warm_wood.png", price = 0, fallbackColor = 0xFF6B4C35L),
    DarkParquet("dark_parquet", "homestead_floor_dark_parquet.png", price = 45, fallbackColor = 0xFF3E2B22L),
    CozyCarpet("cozy_carpet", "homestead_floor_cozy_carpet.png", price = 55, fallbackColor = 0xFF362C52L),
    StoneTiles("stone_tiles", "survival_floor_tile.png", price = 65, fallbackColor = 0xFF282040L),
    ;

    companion object {
        fun fromId(id: String): FloorStyle = entries.firstOrNull { it.id == id } ?: WarmWood
    }
}

/** Selectable interior wall paint, tile texture & trim palettes. */
enum class WallStyle(
    val id: String,
    val assetFile: String,
    val wallColor: Long,
    val wainscotColor: Long,
    val trimColor: Long,
    val price: Int,
) {
    TwilightViolet(
        id = "twilight_violet",
        assetFile = "homestead_wall_twilight.png",
        wallColor = 0xFF2B2246L,
        wainscotColor = 0xFF201836L,
        trimColor = 0xFF4A3D70L,
        price = 0,
    ),
    WarmCream(
        id = "warm_cream",
        assetFile = "homestead_wall_cream.png",
        wallColor = 0xFF4A3D39L,
        wainscotColor = 0xFF362A26L,
        trimColor = 0xFF7A6357L,
        price = 40,
    ),
    ForestSage(
        id = "forest_sage",
        assetFile = "homestead_wall_sage.png",
        wallColor = 0xFF243834L,
        wainscotColor = 0xFF192926L,
        trimColor = 0xFF406159L,
        price = 50,
    ),
    ;

    companion object {
        fun fromId(id: String): WallStyle = entries.firstOrNull { it.id == id } ?: TwilightViolet
    }
}

/** Placeable interior furniture and decor catalog items. */
enum class FurnitureKind(
    val id: String,
    val assetFile: String,
    val category: HomesteadItemCategory,
    val widthTiles: Int,
    val heightTiles: Int,
    val walkable: Boolean,
    val price: Int,
    val action: FurnitureAction = FurnitureAction.None,
    val visualScale: Float = 1.15f,
) {
    Bed(
        id = "bed",
        assetFile = "homestead_bed.png",
        category = HomesteadItemCategory.Furniture,
        widthTiles = 2,
        heightTiles = 2,
        walkable = false,
        price = 80,
        action = FurnitureAction.Sleep,
        visualScale = 1.10f,
    ),
    Table(
        id = "table",
        assetFile = "homestead_table.png",
        category = HomesteadItemCategory.Furniture,
        widthTiles = 2,
        heightTiles = 1,
        walkable = false,
        price = 45,
        action = FurnitureAction.Feed,
        visualScale = 0.96f,
    ),
    Chair(
        id = "chair",
        assetFile = "homestead_chair.png",
        category = HomesteadItemCategory.Furniture,
        widthTiles = 1,
        heightTiles = 1,
        walkable = false,
        price = 25,
        action = FurnitureAction.None,
        visualScale = 1.20f,
    ),
    Wardrobe(
        id = "wardrobe",
        assetFile = "homestead_wardrobe.png",
        category = HomesteadItemCategory.Furniture,
        widthTiles = 1,
        heightTiles = 1,
        walkable = false,
        price = 70,
        action = FurnitureAction.Wardrobe,
        visualScale = 2.15f,
    ),
    Chest(
        id = "chest",
        assetFile = "homestead_chest.png",
        category = HomesteadItemCategory.Furniture,
        widthTiles = 1,
        heightTiles = 1,
        walkable = false,
        price = 40,
        action = FurnitureAction.Inventory,
        visualScale = 0.96f,
    ),
    Bookshelf(
        id = "bookshelf",
        assetFile = "homestead_bookshelf.png",
        category = HomesteadItemCategory.Furniture,
        widthTiles = 1,
        heightTiles = 1,
        walkable = false,
        price = 55,
        action = FurnitureAction.None,
        visualScale = 2.15f,
    ),
    Fireplace(
        id = "fireplace",
        assetFile = "homestead_fireplace.png",
        category = HomesteadItemCategory.Furniture,
        widthTiles = 2,
        heightTiles = 1,
        walkable = false,
        price = 95,
        action = FurnitureAction.None,
        visualScale = 1.12f,
    ),
    Plant(
        id = "plant",
        assetFile = "homestead_plant.png",
        category = HomesteadItemCategory.Decor,
        widthTiles = 1,
        heightTiles = 1,
        walkable = false,
        price = 20,
        action = FurnitureAction.None,
        visualScale = 1.12f,
    ),
    Lamp(
        id = "lamp",
        assetFile = "homestead_lamp.png",
        category = HomesteadItemCategory.Decor,
        widthTiles = 1,
        heightTiles = 1,
        walkable = false,
        price = 30,
        action = FurnitureAction.None,
        visualScale = 1.85f,
    ),
    Rug(
        id = "rug",
        assetFile = "homestead_rug.png",
        category = HomesteadItemCategory.Decor,
        widthTiles = 2,
        heightTiles = 2,
        walkable = true,
        price = 35,
        action = FurnitureAction.None,
        visualScale = 1.05f,
    ),
    Plushie(
        id = "plushie",
        assetFile = "homestead_plushie.png",
        category = HomesteadItemCategory.Decor,
        widthTiles = 1,
        heightTiles = 1,
        walkable = false,
        price = 30,
        action = FurnitureAction.None,
        visualScale = 0.78f,
    ),
    ;

    companion object {
        fun fromId(id: String): FurnitureKind? = entries.firstOrNull { it.id == id }
    }
}

/** A furniture or decor item currently placed inside the house. */
data class PlacedFurniture(
    val instanceId: Int,
    val kind: FurnitureKind,
    val tileX: Int,
    val tileY: Int,
)

/** Static prop rendered in the exterior yard (cottage facade, mailbox, trees, bushes). */
data class YardProp(
    val id: String,
    val assetFile: String,
    val tileX: Int,
    val tileY: Int,
    val widthTiles: Int,
    val heightTiles: Int,
    val solid: Boolean = true,
    val visualScale: Float = 1.2f,
    val anchorYOffsetTiles: Float = 0f,
    val action: FurnitureAction = FurnitureAction.None,
)

/** Persistent Homestead state serialized by [HomesteadStore]. */
data class HomesteadSaveState(
    val floorStyle: FloorStyle = FloorStyle.WarmWood,
    val wallStyle: WallStyle = WallStyle.TwilightViolet,
    val unlockedFloors: Set<FloorStyle> = setOf(FloorStyle.WarmWood),
    val unlockedWalls: Set<WallStyle> = setOf(WallStyle.TwilightViolet),
    val placed: List<PlacedFurniture> = emptyList(),
    val inventory: Map<FurnitureKind, Int> = emptyMap(),
)

/** Event emitted by [HomesteadEngine] when the heroine interacts with an object or crosses a door. */
enum class HomesteadEvent {
    EnteredYard,
    EnteredHouse,
    OpenSleep,
    OpenFeed,
    OpenWardrobe,
    OpenInventory,
    CheckMailbox,
}

/** Immutable frame snapshot rendered by [HomesteadCanvas] and [HomesteadScreen]. */
data class HomesteadSnapshot(
    val zone: HomesteadZone,
    val gridWidth: Int,
    val gridHeight: Int,
    val wallRows: Int,
    val doorTileX: Int,
    val doorTileY: Int,
    val playerX: Float,
    val playerY: Float,
    val facingLeft: Boolean,
    val isMoving: Boolean,
    val walkCycleSec: Float,
    val targetTileX: Int?,
    val targetTileY: Int?,
    val floorStyle: FloorStyle,
    val wallStyle: WallStyle,
    val unlockedFloors: Set<FloorStyle>,
    val unlockedWalls: Set<WallStyle>,
    val placedFurniture: List<PlacedFurniture>,
    val yardProps: List<YardProp>,
    val inventory: Map<FurnitureKind, Int>,
)
