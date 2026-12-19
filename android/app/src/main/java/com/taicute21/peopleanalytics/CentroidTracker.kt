package com.taicute21.peopleanalytics

import android.graphics.PointF
import android.graphics.RectF
import kotlin.math.hypot
import kotlin.math.max

/**
 * Centroid-based tracker with vertical line crossing detection.
 * Kotlin port of utils/tracker.py.
 */
class CentroidTracker(
    private val maxDisappeared: Int = 25,
    private val maxDistanceRatio: Float = 0.16f
) {
    private var nextId = 0
    private val objects = LinkedHashMap<Int, PointF>()
    private val disappeared = LinkedHashMap<Int, Int>()
    private val crossedIds = mutableSetOf<Int>()
    private val recentCrossings = mutableListOf<CrossingEvent>()

    var countIn: Int = 0
        private set
    var countOut: Int = 0
        private set

    fun getInside(): Int = max(0, countIn - countOut)

    fun resetCounts() {
        countIn = 0
        countOut = 0
        crossedIds.clear()
        recentCrossings.clear()
        objects.clear()
        disappeared.clear()
        nextId = 0
    }

    fun consumeRecentCrossings(): List<CrossingEvent> {
        if (recentCrossings.isEmpty()) return emptyList()
        val copy = recentCrossings.toList()
        recentCrossings.clear()
        return copy
    }

    fun activeIds(): Set<Int> = objects.keys.toSet()

    fun update(detections: List<Detection>, lineX: Float, frameWidth: Int): List<TrackedPerson> {
        val maxDistance = max(60f, frameWidth * maxDistanceRatio)

        if (detections.isEmpty()) {
            val ids = disappeared.keys.toList()
            for (id in ids) {
                val miss = (disappeared[id] ?: 0) + 1
                disappeared[id] = miss
                if (miss > maxDisappeared) {
                    deregister(id)
                }
            }
            return emptyList()
        }

        val inputCentroids = detections.map { d ->
            PointF(d.rect.centerX(), d.rect.centerY())
        }

        if (objects.isEmpty()) {
            val tracked = ArrayList<TrackedPerson>(detections.size)
            for (i in detections.indices) {
                val id = register(inputCentroids[i])
                val d = detections[i]
                tracked.add(TrackedPerson(id, inputCentroids[i].x, inputCentroids[i].y, d.rect))
            }
            return tracked
        }

        val objectIds = objects.keys.toList()
        val objectCentroids = objectIds.map { objects[it]!! }

        // Compute distance matrix and greedily match smallest distances first
        val pairs = ArrayList<Triple<Int, Int, Float>>(objectIds.size * inputCentroids.size)
        for (i in objectIds.indices) {
            for (j in inputCentroids.indices) {
                val dist = hypot(
                    (objectCentroids[i].x - inputCentroids[j].x).toDouble(),
                    (objectCentroids[i].y - inputCentroids[j].y).toDouble()
                ).toFloat()
                if (dist <= maxDistance) {
                    pairs.add(Triple(i, j, dist))
                }
            }
        }
        pairs.sortBy { it.third }

        val usedRows = mutableSetOf<Int>()
        val usedCols = mutableSetOf<Int>()
        val tracked = ArrayList<TrackedPerson>(detections.size)

        for ((row, col, _) in pairs) {
            if (row in usedRows || col in usedCols) continue
            usedRows.add(row)
            usedCols.add(col)

            val objectId = objectIds[row]
            val oldCentroid = objects[objectId]!!
            val newCentroid = inputCentroids[col]

            checkLineCrossing(objectId, oldCentroid.x, newCentroid.x, lineX)

            objects[objectId] = newCentroid
            disappeared[objectId] = 0
            tracked.add(
                TrackedPerson(
                    id = objectId,
                    cx = newCentroid.x,
                    cy = newCentroid.y,
                    rect = detections[col].rect
                )
            )
        }

        for (row in objectIds.indices) {
            if (row !in usedRows) {
                val id = objectIds[row]
                val miss = (disappeared[id] ?: 0) + 1
                disappeared[id] = miss
                if (miss > maxDisappeared) {
                    deregister(id)
                }
            }
        }

        for (col in inputCentroids.indices) {
            if (col !in usedCols) {
                val id = register(inputCentroids[col])
                tracked.add(
                    TrackedPerson(
                        id = id,
                        cx = inputCentroids[col].x,
                        cy = inputCentroids[col].y,
                        rect = detections[col].rect
                    )
                )
            }
        }

        return tracked
    }

    private fun register(centroid: PointF): Int {
        val id = nextId++
        objects[id] = centroid
        disappeared[id] = 0
        return id
    }

    private fun deregister(id: Int) {
        objects.remove(id)
        disappeared.remove(id)
        crossedIds.remove(id)
    }

    private fun checkLineCrossing(id: Int, oldX: Float, newX: Float, lineX: Float) {
        if (id in crossedIds) return
        if (oldX < lineX && newX >= lineX) {
            countIn++
            crossedIds.add(id)
            recentCrossings.add(CrossingEvent(id, "in"))
        } else if (oldX > lineX && newX <= lineX) {
            countOut++
            crossedIds.add(id)
            recentCrossings.add(CrossingEvent(id, "out"))
        }
    }
}
