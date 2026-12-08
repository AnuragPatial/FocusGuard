package com.example.core.time

import android.os.SystemClock
import java.util.Calendar
import java.util.Locale

interface ClockProvider {
    fun elapsedRealtimeMs(): Long
    fun currentTimeMillis(): Long
    fun localDateKey(wallTimeMillis: Long = currentTimeMillis()): String
    fun nextLocalDateKey(wallTimeMillis: Long = currentTimeMillis()): String
    fun millisUntilNextMidnight(wallTimeMillis: Long = currentTimeMillis()): Long
    fun recentDateKeys(days: Int, wallTimeMillis: Long = currentTimeMillis()): List<String>
}

class SystemClockProvider : ClockProvider {
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

    override fun currentTimeMillis(): Long = System.currentTimeMillis()

    override fun localDateKey(wallTimeMillis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = wallTimeMillis }
        return formatDateKey(cal)
    }

    override fun nextLocalDateKey(wallTimeMillis: Long): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = wallTimeMillis
            add(Calendar.DAY_OF_YEAR, 1)
        }
        return formatDateKey(cal)
    }

    override fun millisUntilNextMidnight(wallTimeMillis: Long): Long {
        val nextMidnight = Calendar.getInstance().apply {
            timeInMillis = wallTimeMillis
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return (nextMidnight.timeInMillis - wallTimeMillis).coerceAtLeast(1_000L)
    }

    override fun recentDateKeys(days: Int, wallTimeMillis: Long): List<String> {
        val count = days.coerceAtLeast(1)
        val result = ArrayList<String>(count)
        for (offset in (count - 1) downTo 0) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = wallTimeMillis
                add(Calendar.DAY_OF_YEAR, -offset)
            }
            result.add(formatDateKey(cal))
        }
        return result
    }

    companion object {
        fun formatDateKey(cal: Calendar): String {
            val year = cal.get(Calendar.YEAR)
            val month = cal.get(Calendar.MONTH) + 1
            val day = cal.get(Calendar.DAY_OF_MONTH)
            return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
        }
    }
}
