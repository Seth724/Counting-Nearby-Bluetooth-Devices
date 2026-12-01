package com.group4.blecount.core

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

/** Creates readable, unique run IDs such as "R20261123-143205-7f3a". */
object RunIds {
    private val idFormat = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US)
    private val localFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)

    /** Date-time makes it readable; 4 random hex characters make retries in the same second unique. */
    fun newRunId(now: ZonedDateTime, random: Random = Random.Default): String {
        val suffix = random.nextInt(0, 0x10000).toString(16).padStart(4, '0')
        return "R" + now.format(idFormat) + "-" + suffix
    }

    /** ISO-8601 local time with UTC offset, e.g. 2026-11-23T14:32:05+05:30. */
    fun localTimestamp(now: ZonedDateTime): String = now.format(localFormat)
}
