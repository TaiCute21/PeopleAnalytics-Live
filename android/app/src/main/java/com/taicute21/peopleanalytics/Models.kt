package com.taicute21.peopleanalytics

import android.graphics.RectF
import java.util.Calendar
import java.util.Locale

data class Detection(
    val rect: RectF,
    val confidence: Float
)

data class GenderAgeResult(
    val gender: String,     // "Nam" or "Nữ"
    val ageGroup: String,   // "<12", "13-25", "26-45", "46-60", ">60"
    val ageRaw: Int
)

data class TrackedPerson(
    val id: Int,
    val cx: Float,
    val cy: Float,
    val rect: RectF,
    val faceRect: RectF? = null,
    val genderAge: GenderAgeResult? = null
)

data class CrossingEvent(
    val id: Int,
    val direction: String   // "in" or "out"
)

class SessionStats {
    @Synchronized
    fun reset() {
        totalIn = 0
        totalOut = 0
        genderCounts["Nam"] = 0
        genderCounts["Nữ"] = 0
        for (k in AGE_GROUPS) {
            ageCounts[k] = 0
        }
        hourlyIn.clear()
        hourlyOut.clear()
        pendingKeys.clear()
        countedKeys.clear()
    }

    var totalIn: Int = 0
        private set
    var totalOut: Int = 0
        private set

    val genderCounts: LinkedHashMap<String, Int> = linkedMapOf(
        "Nam" to 0,
        "Nữ" to 0
    )

    val ageCounts: LinkedHashMap<String, Int> = linkedMapOf(
        "<12" to 0,
        "13-25" to 0,
        "26-45" to 0,
        "46-60" to 0,
        ">60" to 0
    )

    private val hourlyIn = linkedMapOf<Int, Int>()
    private val hourlyOut = linkedMapOf<Int, Int>()
    private val countedKeys = mutableSetOf<String>()
    private val pendingKeys = mutableMapOf<String, Int>() // crossingKey -> personId

    @Synchronized
    fun recordCrossing(personId: Int, direction: String, ga: GenderAgeResult?) {
        val key = "${personId}_$direction"
        if (!countedKeys.add(key)) return

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (direction == "in") {
            totalIn++
            hourlyIn[hour] = (hourlyIn[hour] ?: 0) + 1
        } else {
            totalOut++
            hourlyOut[hour] = (hourlyOut[hour] ?: 0) + 1
        }

        if (ga != null) {
            genderCounts[ga.gender] = (genderCounts[ga.gender] ?: 0) + 1
            ageCounts[ga.ageGroup] = (ageCounts[ga.ageGroup] ?: 0) + 1
        } else {
            pendingKeys[key] = personId
        }
    }

    @Synchronized
    fun updatePending(cache: Map<Int, GenderAgeResult>) {
        if (pendingKeys.isEmpty()) return
        val iter = pendingKeys.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            val ga = cache[entry.value]
            if (ga != null) {
                genderCounts[ga.gender] = (genderCounts[ga.gender] ?: 0) + 1
                ageCounts[ga.ageGroup] = (ageCounts[ga.ageGroup] ?: 0) + 1
                iter.remove()
            }
        }
    }

    @Synchronized
    fun getHourlySnapshot(): List<Triple<Int, Int, Int>> {
        val hours = (hourlyIn.keys + hourlyOut.keys).toSortedSet()
        return hours.map { h -> Triple(h, hourlyIn[h] ?: 0, hourlyOut[h] ?: 0) }
    }

    @Synchronized
    fun toCsv(): String {
        val sb = StringBuilder()
        sb.appendLine("Mục,Giá trị")
        sb.appendLine("Tổng VÀO,$totalIn")
        sb.appendLine("Tổng RA,$totalOut")
        sb.appendLine("Đang bên trong,${(totalIn - totalOut).coerceAtLeast(0)}")
        sb.appendLine()
        sb.appendLine("Giới tính,Số lượng")
        for ((k, v) in genderCounts) {
            sb.appendLine("$k,$v")
        }
        sb.appendLine()
        sb.appendLine("Nhóm tuổi,Số lượng")
        for ((k, v) in ageCounts) {
            sb.appendLine("$k,$v")
        }
        sb.appendLine()
        sb.appendLine("Giờ,VÀO,RA")
        for ((h, inCnt, outCnt) in getHourlySnapshot()) {
            sb.appendLine(String.format(Locale.US, "%02d:00,%d,%d", h, inCnt, outCnt))
        }
        return sb.toString()
    }

    companion object {
        val AGE_GROUPS = listOf("<12", "13-25", "26-45", "46-60", ">60")
    }
}
