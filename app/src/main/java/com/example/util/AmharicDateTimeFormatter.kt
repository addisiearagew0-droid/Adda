package com.example.util

import com.example.model.ClockFormatMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object AmharicDateTimeFormatter {

    private val amharicWeekdays = mapOf(
        Calendar.SUNDAY to "እሁድ",
        Calendar.MONDAY to "ሰኞ",
        Calendar.TUESDAY to "ማክሰኞ",
        Calendar.WEDNESDAY to "ረቡዕ",
        Calendar.THURSDAY to "ሐሙስ",
        Calendar.FRIDAY to "አርብ",
        Calendar.SATURDAY to "ቅዳሜ"
    )

    private val amharicMonths = arrayOf(
        "ጃንዋሪ",
        "ፌብሩወሪ",
        "ማርች",
        "ኤፕሪል",
        "ሜይ",
        "ጁን",
        "ጁላይ",
        "ኦገስት",
        "ሴፕቴምበር",
        "ኦክቶበር",
        "ኖቬምበር",
        "ዲሴምበር"
    )

    fun formatNaturalTime(
        calendar: Calendar = Calendar.getInstance(),
        mode: ClockFormatMode = ClockFormatMode.ETHIOPIAN_12H
    ): String {
        val hour24 = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)

        return when (mode) {
            ClockFormatMode.ETHIOPIAN_12H -> {
                val ethHour = ((hour24 + 6) % 12).let { if (it == 0) 12 else it }
                val period = getPeriodOfDay(hour24)
                val minutePart = when {
                    minute == 0 -> ""
                    minute == 30 -> " ተኩል"
                    minute == 15 -> " ከሩብ"
                    else -> " ከ$minute ደቂቃ"
                }
                "አሁን ሰዓቱ $ethHour ሰዓት$minutePart $period ነው።"
            }

            ClockFormatMode.STANDARD_24H -> {
                val formattedHour = String.format(Locale.getDefault(), "%02d", hour24)
                val formattedMinute = String.format(Locale.getDefault(), "%02d", minute)
                "አሁን ሰዓቱ $formattedHour ከ$formattedMinute ነው።"
            }
        }
    }

    fun formatNaturalDate(calendar: Calendar = Calendar.getInstance()): String {
        val dayOfWeek = amharicWeekdays[calendar.get(Calendar.DAY_OF_WEEK)].orEmpty()
        val monthName = amharicMonths.getOrElse(calendar.get(Calendar.MONTH)) { "" }
        val dayOfMonth = calendar.get(Calendar.DAY_OF_MONTH)
        val year = calendar.get(Calendar.YEAR)

        return if (dayOfWeek.isNotEmpty() && monthName.isNotEmpty()) {
            "ዛሬ $dayOfWeek፣ $monthName $dayOfMonth ቀን $year ዓ.ም (እ.ኤ.አ) ነው።"
        } else {
            val fallback = SimpleDateFormat("MMMM d, yyyy", Locale.ENGLISH).format(calendar.time)
            "ዛሬ $fallback ነው።"
        }
    }

    private fun getPeriodOfDay(hour24: Int): String {
        return when (hour24) {
            in 6..11 -> "ጠዋት"
            in 12..17 -> "ከሰዓት"
            in 18..21 -> "ማታ"
            else -> "ሌሊት"
        }
    }
}
