package su.neit.vaiwu.survival

import kotlin.math.floor

/**
 * Lightweight 2D spatial hash grid used by [SurvivalEngine] to accelerate
 * enemy-vs-projectile hits, enemy separation, and nearest-target queries.
 */
internal class SurvivalSpatialGrid(private val cellSize: Float = 96f) {
    private val buckets = HashMap<Long, MutableList<Int>>(128)
    private val invCellSize = 1f / cellSize

    fun clear() {
        for (list in buckets.values) {
            list.clear()
        }
    }

    fun insert(index: Int, x: Float, y: Float) {
        val key = cellKey(cellCoord(x), cellCoord(y))
        val list = buckets.getOrPut(key) { ArrayList(8) }
        list.add(index)
    }

    inline fun queryCircle(x: Float, y: Float, radius: Float, action: (Int) -> Unit) {
        val minCx = cellCoord(x - radius)
        val maxCx = cellCoord(x + radius)
        val minCy = cellCoord(y - radius)
        val maxCy = cellCoord(y + radius)
        for (cy in minCy..maxCy) {
            for (cx in minCx..maxCx) {
                val bucket = buckets[cellKey(cx, cy)] ?: continue
                for (i in 0 until bucket.size) {
                    action(bucket[i])
                }
            }
        }
    }

    private fun cellCoord(value: Float): Int = floor(value * invCellSize).toInt()

    private fun cellKey(cx: Int, cy: Int): Long =
        (cx.toLong() shl 32) or (cy.toLong() and 0xFFFFFFFFL)
}
