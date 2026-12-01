package com.group4.blecount.core

/*
 * Plain data types shared by the whole app. Nothing in the "core" package uses
 * Android classes, so all of it can be unit-tested on a laptop (see src/test).
 */

/** Label carried inside every project advertisement. [code] is the byte sent over the air. */
enum class Role(val code: Byte, val label: String) {
    A('A'.code.toByte(), "A"),
    B('B'.code.toByte(), "B"),

    /** Only used by the "Test advertising" button on the Device Check screen. Never counted. */
    TEST('T'.code.toByte(), "TEST");

    /** Only A and B are real experiment advertisers. */
    val isCountable: Boolean get() = this == A || this == B

    companion object {
        fun fromCode(code: Byte): Role? = entries.firstOrNull { it.code == code }
    }
}

/** The two scan modes we compare. Mapped to Android's ScanSettings constants in BleScanner. */
enum class ScanModeOption(val csvName: String, val displayName: String) {
    LOW_POWER("LOW_POWER", "Low power"),
    LOW_LATENCY("LOW_LATENCY", "Low latency");

    companion object {
        fun fromCsv(name: String): ScanModeOption = entries.first { it.csvName == name }
    }
}

/**
 * Advertising interval setting. [code] equals Android's AdvertiseSettings.ADVERTISE_MODE_* value
 * and is also written into the packet so the scanner can log what the advertiser used.
 */
enum class AdvMode(val code: Int, val csvName: String, val displayName: String) {
    LOW_POWER(0, "LOW_POWER", "Low power (about 1 packet per second)"),
    BALANCED(1, "BALANCED", "Balanced (about 4 packets per second)"),
    LOW_LATENCY(2, "LOW_LATENCY", "Low latency (about 10 packets per second)");

    companion object {
        fun fromCode(code: Int): AdvMode? = entries.firstOrNull { it.code == code }
        fun fromCsv(name: String?): AdvMode? = entries.firstOrNull { it.csvName == name }
    }
}

/** Transmit power setting. [code] equals Android's AdvertiseSettings.ADVERTISE_TX_POWER_* value. */
enum class TxPower(val code: Int, val csvName: String, val displayName: String) {
    ULTRA_LOW(0, "ULTRA_LOW", "Ultra low"),
    LOW(1, "LOW", "Low"),
    MEDIUM(2, "MEDIUM", "Medium"),
    HIGH(3, "HIGH", "High");

    companion object {
        fun fromCode(code: Int): TxPower? = entries.firstOrNull { it.code == code }
        fun fromCsv(name: String?): TxPower? = entries.firstOrNull { it.csvName == name }
    }
}

enum class RunType(val csvName: String) {
    PRACTICE("practice"),
    FORMAL("formal");

    companion object {
        fun fromCsv(name: String): RunType = entries.first { it.csvName == name }
    }
}

enum class RunStatus(val csvName: String) {
    /** Scan in progress. If the app dies, this is changed to INTERRUPTED on the next start. */
    RUNNING("running"),
    COMPLETED("completed"),
    INTERRUPTED("interrupted"),
    FAILED("failed");

    companion object {
        fun fromCsv(name: String): RunStatus = entries.first { it.csvName == name }
    }
}

/** One attempt (= one row of runs.csv), as stored in the local database. */
data class RunRecord(
    val runId: String,
    val attemptNo: Int,
    val runType: RunType,
    val scanMode: ScanModeOption,
    val distanceM: Int,
    val repetition: Int,
    /** Position in the formal schedule (1..18) of this mode/distance/repetition, or null. */
    val scheduleSlot: Int?,
    val advAConfirmed: Boolean,
    val advBConfirmed: Boolean,
    /** Wall-clock start time, only for the lab notebook. Timing maths uses the monotonic clock. */
    val startedAtLocal: String,
    val plannedDurationMs: Long,
    /** How long the scan actually ran. While running it is the last saved progress. */
    val actualDurationMs: Long?,
    val status: RunStatus,
    /** Why the run was interrupted or failed. Empty for completed runs. */
    val endReason: String,
    /** true = Android ScanFilter used (normal). false = troubleshooting mode, app filters alone. */
    val osScanFilter: Boolean,
    val scannerModel: String,
    val scannerAndroid: String,
    val appVersion: String,
    val notes: String,
) {
    /** Ground truth: how many advertisers the operator confirmed were advertising. */
    val trueCount: Int get() = (if (advAConfirmed) 1 else 0) + (if (advBConfirmed) 1 else 0)
}

/** One received project advertisement (= one row of observations.csv). */
data class ObservationRecord(
    val runId: String,
    /**
     * ms since scan start, from ScanResult.getTimestampNanos(): the time Android's Bluetooth stack
     * handled the packet (monotonic clock), a few ms after the radio received it.
     */
    val elapsedMs: Long,
    /** Time our app's callback ran, ms since scan start. Usually a few ms after [elapsedMs]. */
    val receivedElapsedMs: Long,
    val role: Role,
    /** Salted SHA-256 of the advertiser's temporary token. The raw token is never saved. */
    val hashedToken: String,
    val rssiDbm: Int,
    val scanMode: ScanModeOption,
    val distanceM: Int,
    val advMode: AdvMode?,
    val txPower: TxPower?,
)
