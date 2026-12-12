package su.neit.vaiwu.homestead

import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Pure-Kotlin simulation engine for the interactive Homestead (House + Yard).
 *
 * Supports Stardew-style hybrid controls:
 * - Tap any tile or interactive object -> shortest-path walk (BFS on tile grid)
 *   followed by triggering the object's [HomesteadEvent] upon arrival.
 * - Hold & drag virtual joystick -> smooth directional movement with tile collision.
 * - Room editor operations: validate placement, place from inventory, move, pick up,
 *   and change floor/wall styles.
 */
class HomesteadEngine(
    initialState: HomesteadSaveState = HomesteadCatalog.defaultSaveState(),
    initialZone: HomesteadZone = HomesteadZone.HouseInterior,
) {
    private var zone: HomesteadZone = initialZone
    private var floorStyle: FloorStyle = initialState.floorStyle
    private var wallStyle: WallStyle = initialState.wallStyle
    private val unlockedFloors = initialState.unlockedFloors.toMutableSet().apply { add(FloorStyle.WarmWood) }
    private val unlockedWalls = initialState.unlockedWalls.toMutableSet().apply { add(WallStyle.TwilightViolet) }
    private val placed = initialState.placed.toMutableList()
    private val inventory = initialState.inventory.toMutableMap()
    private var nextInstanceId: Int = (initialState.placed.maxOfOrNull { it.instanceId } ?: 0) + 1

    // Player position in continuous tile coordinates (center of tile (x,y) is (x + 0.5, y + 0.5))
    private var playerX: Float = if (initialZone == HomesteadZone.HouseInterior) 5.0f else 2.5f
    private var playerY: Float = if (initialZone == HomesteadZone.HouseInterior) 6.2f else 6.8f
    private var facingLeft: Boolean = false
    private var isMoving: Boolean = false
    private var walkCycleSec: Float = 0f

    // Tap-to-walk path state
    private val pathQueue = ArrayDeque<Pair<Int, Int>>()
    private var targetTileX: Int? = null
    private var targetTileY: Int? = null
    private var pendingEventOnArrival: HomesteadEvent? = null
    private var doorCooldownSec: Float = 0f

    val currentZone: HomesteadZone get() = zone

    fun exportSaveState(): HomesteadSaveState = HomesteadSaveState(
        floorStyle = floorStyle,
        wallStyle = wallStyle,
        unlockedFloors = unlockedFloors.toSet(),
        unlockedWalls = unlockedWalls.toSet(),
        placed = placed.toList(),
        inventory = inventory.filterValues { it > 0 }.toMap(),
    )

    fun snapshot(): HomesteadSnapshot = HomesteadSnapshot(
        zone = zone,
        gridWidth = gridWidth(),
        gridHeight = gridHeight(),
        wallRows = if (zone == HomesteadZone.HouseInterior) HomesteadCatalog.HOUSE_WALL_ROWS else HomesteadCatalog.YARD_HORIZON_ROWS,
        doorTileX = doorTileX(),
        doorTileY = doorTileY(),
        playerX = playerX,
        playerY = playerY,
        facingLeft = facingLeft,
        isMoving = isMoving,
        walkCycleSec = walkCycleSec,
        targetTileX = targetTileX,
        targetTileY = targetTileY,
        floorStyle = floorStyle,
        wallStyle = wallStyle,
        unlockedFloors = unlockedFloors.toSet(),
        unlockedWalls = unlockedWalls.toSet(),
        placedFurniture = placed.toList(),
        yardProps = HomesteadCatalog.yardProps,
        inventory = inventory.filterValues { it > 0 }.toMap(),
    )

    /** Advances movement by [rawDtSec] with optional joystick input `(joyX, joyY)` in `[-1, 1]`. */
    fun step(rawDtSec: Float, joyX: Float = 0f, joyY: Float = 0f): List<HomesteadEvent> {
        val dt = rawDtSec.coerceIn(0f, MAX_DT_SEC)
        if (dt <= 0f) return emptyList()
        if (doorCooldownSec > 0f) {
            doorCooldownSec = (doorCooldownSec - dt).coerceAtLeast(0f)
        }

        val events = ArrayList<HomesteadEvent>(2)
        val joyMag = hypot(joyX, joyY)

        if (joyMag > JOYSTICK_DEADZONE) {
            // Manual joystick overrides tap-to-walk path
            clearPath()
            val scale = joyMag.coerceAtMost(1f) / joyMag
            val dx = joyX * scale * MOVE_SPEED_TILES * dt
            val dy = joyY * scale * MOVE_SPEED_TILES * dt
            moveWithCollision(dx, dy)
            if (abs(dx) > 0.001f) facingLeft = dx < 0f
            isMoving = true
            walkCycleSec += dt
        } else if (pathQueue.isNotEmpty()) {
            val next = pathQueue.peekFirst()!!
            val goalX = next.first + 0.5f
            val goalY = next.second + 0.5f
            val dx = goalX - playerX
            val dy = goalY - playerY
            val dist = hypot(dx, dy)
            val stepDist = MOVE_SPEED_TILES * dt
            if (dist <= stepDist + 0.04f) {
                playerX = goalX
                playerY = goalY
                pathQueue.pollFirst()
                if (pathQueue.isEmpty()) {
                    targetTileX = null
                    targetTileY = null
                    isMoving = false
                    pendingEventOnArrival?.let { ev ->
                        pendingEventOnArrival = null
                        if (ev == HomesteadEvent.EnteredYard || ev == HomesteadEvent.EnteredHouse) {
                            switchZone(if (ev == HomesteadEvent.EnteredYard) HomesteadZone.YardExterior else HomesteadZone.HouseInterior)
                        }
                        events.add(ev)
                    }
                }
            } else {
                val mx = (dx / dist) * stepDist
                val my = (dy / dist) * stepDist
                playerX += mx
                playerY += my
                if (abs(mx) > 0.001f) facingLeft = mx < 0f
                isMoving = true
                walkCycleSec += dt
            }
        } else {
            isMoving = false
        }

        // Automatic door trigger when walking onto the doorway with joystick
        if (doorCooldownSec <= 0f && events.none { it == HomesteadEvent.EnteredYard || it == HomesteadEvent.EnteredHouse }) {
            val curTx = floor(playerX).toInt()
            val curTy = floor(playerY).toInt()
            if (isDoorTile(curTx, curTy)) {
                if (zone == HomesteadZone.HouseInterior) {
                    switchZone(HomesteadZone.YardExterior)
                    events.add(HomesteadEvent.EnteredYard)
                } else {
                    switchZone(HomesteadZone.HouseInterior)
                    events.add(HomesteadEvent.EnteredHouse)
                }
            }
        }

        return events
    }

    /**
     * Handles a tap on tile `(tx, ty)` in normal play mode:
     * - If the tile contains an interactive object (bed, table, wardrobe, chest, door, mailbox),
     *   walks to the closest walkable adjacent tile (or onto the door) and triggers its event.
     * - Otherwise walks directly to `(tx, ty)` if walkable.
     */
    fun tapTile(tx: Int, ty: Int): Boolean {
        if (tx !in 0 until gridWidth() || ty !in 0 until gridHeight()) return false
        clearPath()

        val action = actionAtTile(tx, ty)
        val startX = floor(playerX).toInt().coerceIn(0, gridWidth() - 1)
        val startY = floor(playerY).toInt().coerceIn(0, gridHeight() - 1)

        if (action == FurnitureAction.DoorToYard || action == FurnitureAction.DoorToHouse) {
            val destX = doorTileX()
            val destY = doorTileY()
            val path = findPath(startX, startY, destX, destY) ?: return false
            enqueuePath(path, destX, destY, if (action == FurnitureAction.DoorToYard) HomesteadEvent.EnteredYard else HomesteadEvent.EnteredHouse)
            return true
        }

        if (action != FurnitureAction.None) {
            val adj = findClosestWalkableAdjacent(tx, ty, startX, startY) ?: return false
            val path = findPath(startX, startY, adj.first, adj.second) ?: return false
            enqueuePath(path, adj.first, adj.second, eventForAction(action))
            return true
        }

        if (!isTileWalkable(tx, ty)) return false
        val path = findPath(startX, startY, tx, ty) ?: return false
        enqueuePath(path, tx, ty, null)
        return true
    }

    /** Immediately toggles between HouseInterior and YardExterior (for the quick-exit button). */
    fun toggleZone(): HomesteadEvent {
        return if (zone == HomesteadZone.HouseInterior) {
            switchZone(HomesteadZone.YardExterior)
            HomesteadEvent.EnteredYard
        } else {
            switchZone(HomesteadZone.HouseInterior)
            HomesteadEvent.EnteredHouse
        }
    }

    // --- Furniture & Interior Editor ---

    /** Returns true if [kind] can be placed at `(tileX, tileY)` inside the house. */
    fun canPlace(kind: FurnitureKind, tileX: Int, tileY: Int, ignoreInstanceId: Int? = null): Boolean {
        if (tileX < 0 || tileY < HomesteadCatalog.HOUSE_WALL_ROWS) return false
        if (tileX + kind.widthTiles > HomesteadCatalog.HOUSE_WIDTH) return false
        if (tileY + kind.heightTiles > HomesteadCatalog.HOUSE_HEIGHT) return false

        for (x in tileX until tileX + kind.widthTiles) {
            for (y in tileY until tileY + kind.heightTiles) {
                // Protect the doorway mat so the player can never wall off the exit
                if (x in HomesteadCatalog.HOUSE_DOOR_X..(HomesteadCatalog.HOUSE_DOOR_X + 1) &&
                    y == HomesteadCatalog.HOUSE_DOOR_Y
                ) {
                    return false
                }
            }
        }

        for (existing in placed) {
            if (existing.instanceId == ignoreInstanceId) continue
            // Rugs (walkable) can coexist underneath solid furniture, but two rugs or two solid items cannot overlap.
            val bothSolid = !kind.walkable && !existing.kind.walkable
            val bothWalkable = kind.walkable && existing.kind.walkable
            if ((bothSolid || bothWalkable) && rectsOverlap(
                    tileX, tileY, kind.widthTiles, kind.heightTiles,
                    existing.tileX, existing.tileY, existing.kind.widthTiles, existing.kind.heightTiles,
                )
            ) {
                return false
            }
        }
        return true
    }

    /** Places one copy of [kind] from inventory at `(tileX, tileY)`. */
    fun placeFromInventory(kind: FurnitureKind, tileX: Int, tileY: Int): Boolean {
        val count = inventory[kind] ?: 0
        if (count <= 0) return false
        if (!canPlace(kind, tileX, tileY)) return false
        if (count == 1) inventory.remove(kind) else inventory[kind] = count - 1
        placed.add(PlacedFurniture(nextInstanceId++, kind, tileX, tileY))
        return true
    }

    /** Moves an already-placed item to `(tileX, tileY)`. */
    fun movePlaced(instanceId: Int, tileX: Int, tileY: Int): Boolean {
        val idx = placed.indexOfFirst { it.instanceId == instanceId }
        if (idx < 0) return false
        val item = placed[idx]
        if (!canPlace(item.kind, tileX, tileY, ignoreInstanceId = instanceId)) return false
        placed[idx] = item.copy(tileX = tileX, tileY = tileY)
        return true
    }

    /** Picks up a placed item and returns it to the player's inventory. */
    fun pickUpToInventory(instanceId: Int): Boolean {
        val idx = placed.indexOfFirst { it.instanceId == instanceId }
        if (idx < 0) return false
        val removed = placed.removeAt(idx)
        inventory[removed.kind] = (inventory[removed.kind] ?: 0) + 1
        return true
    }

    /** Returns the top-most placed furniture covering `(tileX, tileY)` (solid items beat rugs). */
    fun furnitureAtTile(tileX: Int, tileY: Int): PlacedFurniture? {
        val matches = placed.filter {
            tileX in it.tileX until (it.tileX + it.kind.widthTiles) &&
                tileY in it.tileY until (it.tileY + it.kind.heightTiles)
        }
        return matches.firstOrNull { !it.kind.walkable } ?: matches.firstOrNull()
    }

    /**
     * Visual hit-test for touch selection in Edit Mode: checks the exact tile footprint first,
     * then checks 1 tile above tall furniture (`visualScale >= 1.3f`) so tapping the upper half
     * of a wardrobe, lamp, bookshelf, or fireplace still selects it cleanly.
     */
    fun furnitureHitAt(tileX: Int, tileY: Int): PlacedFurniture? {
        furnitureAtTile(tileX, tileY)?.let { return it }
        return placed.firstOrNull { item ->
            !item.kind.walkable &&
                item.kind.visualScale >= 1.3f &&
                tileX in item.tileX until (item.tileX + item.kind.widthTiles) &&
                tileY == item.tileY - 1
        }
    }

    /** Clamps a tapped or dragged target tile so multi-tile furniture stays inside the room floor. */
    fun clampedPlacementOrigin(kind: FurnitureKind, rawTileX: Int, rawTileY: Int): Pair<Int, Int> {
        val maxX = (HomesteadCatalog.HOUSE_WIDTH - kind.widthTiles).coerceAtLeast(0)
        val minY = HomesteadCatalog.HOUSE_WALL_ROWS
        val maxY = (HomesteadCatalog.HOUSE_HEIGHT - kind.heightTiles).coerceAtLeast(minY)
        return rawTileX.coerceIn(0, maxX) to rawTileY.coerceIn(minY, maxY)
    }

    fun addPurchasedFurniture(kind: FurnitureKind, quantity: Int = 1) {
        if (quantity <= 0) return
        inventory[kind] = (inventory[kind] ?: 0) + quantity
    }

    fun unlockAndApplyFloor(style: FloorStyle) {
        unlockedFloors.add(style)
        floorStyle = style
    }

    fun unlockAndApplyWall(style: WallStyle) {
        unlockedWalls.add(style)
        wallStyle = style
    }

    fun setFloorStyle(style: FloorStyle): Boolean {
        if (style !in unlockedFloors) return false
        floorStyle = style
        return true
    }

    fun setWallStyle(style: WallStyle): Boolean {
        if (style !in unlockedWalls) return false
        wallStyle = style
        return true
    }

    // --- Internal Helpers ---

    private fun gridWidth(): Int = if (zone == HomesteadZone.HouseInterior) HomesteadCatalog.HOUSE_WIDTH else HomesteadCatalog.YARD_WIDTH

    private fun gridHeight(): Int = if (zone == HomesteadZone.HouseInterior) HomesteadCatalog.HOUSE_HEIGHT else HomesteadCatalog.YARD_HEIGHT

    private fun doorTileX(): Int = if (zone == HomesteadZone.HouseInterior) HomesteadCatalog.HOUSE_DOOR_X else HomesteadCatalog.YARD_DOOR_X

    private fun doorTileY(): Int = if (zone == HomesteadZone.HouseInterior) HomesteadCatalog.HOUSE_DOOR_Y else HomesteadCatalog.YARD_DOOR_Y

    private fun isDoorTile(tx: Int, ty: Int): Boolean =
        if (zone == HomesteadZone.HouseInterior) {
            tx in HomesteadCatalog.HOUSE_DOOR_X..(HomesteadCatalog.HOUSE_DOOR_X + 1) && ty == HomesteadCatalog.HOUSE_DOOR_Y
        } else {
            tx in HomesteadCatalog.YARD_DOOR_X..(HomesteadCatalog.YARD_DOOR_X + 1) && ty == HomesteadCatalog.YARD_DOOR_Y
        }

    private fun switchZone(target: HomesteadZone) {
        clearPath()
        zone = target
        if (target == HomesteadZone.YardExterior) {
            playerX = HomesteadCatalog.YARD_DOOR_X + 0.5f
            playerY = HomesteadCatalog.YARD_DOOR_Y + 1.4f
        } else {
            playerX = HomesteadCatalog.HOUSE_DOOR_X + 2.2f
            playerY = HomesteadCatalog.HOUSE_DOOR_Y + 0.5f
        }
        isMoving = false
        doorCooldownSec = 0.75f
    }

    private fun clearPath() {
        pathQueue.clear()
        targetTileX = null
        targetTileY = null
        pendingEventOnArrival = null
    }

    private fun enqueuePath(path: List<Pair<Int, Int>>, goalX: Int, goalY: Int, onArrival: HomesteadEvent?) {
        pathQueue.clear()
        // Skip the very first tile if the player is already standing on it
        val startX = floor(playerX).toInt()
        val startY = floor(playerY).toInt()
        for (step in path) {
            if (pathQueue.isEmpty() && step.first == startX && step.second == startY && path.size > 1) continue
            pathQueue.addLast(step)
        }
        if (pathQueue.isEmpty()) {
            pathQueue.addLast(goalX to goalY)
        }
        targetTileX = goalX
        targetTileY = goalY
        pendingEventOnArrival = onArrival
    }

    private fun moveWithCollision(dx: Float, dy: Float) {
        val nx = playerX + dx
        if (canStandAt(nx, playerY)) playerX = nx
        val ny = playerY + dy
        if (canStandAt(playerX, ny)) playerY = ny
    }

    private fun canStandAt(x: Float, y: Float): Boolean {
        val r = 0.28f
        val minY = if (zone == HomesteadZone.HouseInterior) {
            HomesteadCatalog.HOUSE_WALL_ROWS.toFloat()
        } else {
            HomesteadCatalog.YARD_HORIZON_ROWS.toFloat()
        }
        if (x - r < 0f || x + r >= gridWidth().toFloat()) return false
        if (y - r < minY || y + r >= gridHeight().toFloat()) return false
        val corners = arrayOf(
            floor(x - r).toInt() to floor(y - r).toInt(),
            floor(x + r).toInt() to floor(y - r).toInt(),
            floor(x - r).toInt() to floor(y + r).toInt(),
            floor(x + r).toInt() to floor(y + r).toInt(),
        )
        return corners.all { (tx, ty) -> isTileWalkable(tx, ty) }
    }

    internal fun isTileWalkable(tx: Int, ty: Int): Boolean {
        if (tx !in 0 until gridWidth() || ty !in 0 until gridHeight()) return false
        if (zone == HomesteadZone.HouseInterior) {
            if (ty < HomesteadCatalog.HOUSE_WALL_ROWS) return false
            for (item in placed) {
                if (item.kind.walkable) continue
                if (tx in item.tileX until (item.tileX + item.kind.widthTiles) &&
                    ty in item.tileY until (item.tileY + item.kind.heightTiles)
                ) {
                    return false
                }
            }
            return true
        } else {
            // Rows above YARD_HORIZON_ROWS are sky, cottage facade, trees, and fence — never walkable!
            if (ty < HomesteadCatalog.YARD_HORIZON_ROWS) return false
            for (prop in HomesteadCatalog.yardProps) {
                if (!prop.solid) continue
                if (tx in prop.tileX until (prop.tileX + prop.widthTiles) &&
                    ty in prop.tileY until (prop.tileY + prop.heightTiles)
                ) {
                    return false
                }
            }
            return true
        }
    }

    private fun actionAtTile(tx: Int, ty: Int): FurnitureAction {
        if (isDoorTile(tx, ty)) {
            return if (zone == HomesteadZone.HouseInterior) FurnitureAction.DoorToYard else FurnitureAction.DoorToHouse
        }
        if (zone == HomesteadZone.HouseInterior) {
            // Tapping anywhere on the left-wall arched wooden door triggers exiting to the yard
            if (tx == HomesteadCatalog.HOUSE_DOOR_X && ty in 1..HomesteadCatalog.HOUSE_DOOR_Y) {
                return FurnitureAction.DoorToYard
            }
            return furnitureAtTile(tx, ty)?.kind?.action ?: FurnitureAction.None
        }
        // Tapping on the cottage door facade on the left of the yard triggers entering the house
        if (tx in 0..2 && ty in 2..HomesteadCatalog.YARD_DOOR_Y) {
            return FurnitureAction.DoorToHouse
        }
        val prop = HomesteadCatalog.yardProps.firstOrNull {
            tx in it.tileX until (it.tileX + it.widthTiles) &&
                ty in it.tileY until (it.tileY + it.heightTiles)
        }
        return prop?.action ?: FurnitureAction.None
    }

    private fun eventForAction(action: FurnitureAction): HomesteadEvent? = when (action) {
        FurnitureAction.Sleep -> HomesteadEvent.OpenSleep
        FurnitureAction.Feed -> HomesteadEvent.OpenFeed
        FurnitureAction.Wardrobe -> HomesteadEvent.OpenWardrobe
        FurnitureAction.Inventory -> HomesteadEvent.OpenInventory
        FurnitureAction.Mailbox -> HomesteadEvent.CheckMailbox
        FurnitureAction.DoorToYard -> HomesteadEvent.EnteredYard
        FurnitureAction.DoorToHouse -> HomesteadEvent.EnteredHouse
        FurnitureAction.None -> null
    }

    private fun findClosestWalkableAdjacent(tx: Int, ty: Int, fromX: Int, fromY: Int): Pair<Int, Int>? {
        val rect = objectRectAtTile(tx, ty)
        val candidates = LinkedHashSet<Pair<Int, Int>>()
        for (x in rect.x until (rect.x + rect.w)) {
            candidates.add(x to (rect.y - 1))
            candidates.add(x to (rect.y + rect.h))
        }
        for (y in rect.y until (rect.y + rect.h)) {
            candidates.add((rect.x - 1) to y)
            candidates.add((rect.x + rect.w) to y)
        }
        return candidates
            .filter { (cx, cy) -> isTileWalkable(cx, cy) }
            .minByOrNull { (cx, cy) -> abs(cx - fromX) + abs(cy - fromY) }
    }

    private data class TileRect(val x: Int, val y: Int, val w: Int, val h: Int)

    private fun objectRectAtTile(tx: Int, ty: Int): TileRect {
        if (zone == HomesteadZone.HouseInterior) {
            furnitureAtTile(tx, ty)?.let {
                return TileRect(it.tileX, it.tileY, it.kind.widthTiles, it.kind.heightTiles)
            }
        } else {
            HomesteadCatalog.yardProps.firstOrNull {
                tx in it.tileX until (it.tileX + it.widthTiles) &&
                    ty in it.tileY until (it.tileY + it.heightTiles)
            }?.let {
                return TileRect(it.tileX, it.tileY, it.widthTiles, it.heightTiles)
            }
        }
        return TileRect(tx, ty, 1, 1)
    }

    /** Shortest-path BFS on the 4-connected tile grid. */
    private fun findPath(sx: Int, sy: Int, gx: Int, gy: Int): List<Pair<Int, Int>>? {
        if (sx == gx && sy == gy) return listOf(sx to sy)
        val w = gridWidth()
        val h = gridHeight()
        val visited = BooleanArray(w * h)
        val parent = IntArray(w * h) { -1 }
        val queue = ArrayDeque<Int>()
        val startIdx = sy * w + sx
        val goalIdx = gy * w + gx
        visited[startIdx] = true
        queue.addLast(startIdx)
        val dirs = intArrayOf(1, 0, -1, 0, 0, 1, 0, -1)

        while (queue.isNotEmpty()) {
            val cur = queue.pollFirst()!!
            if (cur == goalIdx) {
                val rev = ArrayList<Pair<Int, Int>>()
                var p = cur
                while (p != -1) {
                    rev.add((p % w) to (p / w))
                    p = parent[p]
                }
                rev.reverse()
                return rev
            }
            val cx = cur % w
            val cy = cur / w
            for (d in 0 until 4) {
                val nx = cx + dirs[d * 2]
                val ny = cy + dirs[d * 2 + 1]
                if (nx !in 0 until w || ny !in 0 until h) continue
                val nIdx = ny * w + nx
                if (visited[nIdx]) continue
                if (!isTileWalkable(nx, ny)) continue
                visited[nIdx] = true
                parent[nIdx] = cur
                queue.addLast(nIdx)
            }
        }
        return null
    }

    private fun rectsOverlap(
        ax: Int, ay: Int, aw: Int, ah: Int,
        bx: Int, by: Int, bw: Int, bh: Int,
    ): Boolean = ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by

    companion object {
        private const val MAX_DT_SEC = 0.05f
        private const val MOVE_SPEED_TILES = 3.8f
        private const val JOYSTICK_DEADZONE = 0.08f
    }
}
