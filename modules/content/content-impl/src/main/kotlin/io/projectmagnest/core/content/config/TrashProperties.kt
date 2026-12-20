package io.projectmagnest.core.content.config

import io.projectmagnest.core.content.domain.TrashPeriod
import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * Settings of the trash (CORE-TRASH-6), in the settings file as MAGNEST_TRASH_*.
 *
 * @property days how long things stay in the trash before they are deleted for good, for all users: 2 to 90 days
 *   (`MAGNEST_TRASH_DAYS`, default 30). A change applies to what is moved to the trash from then on.
 */
@ConfigurationProperties(prefix = "magnest.trash")
data class TrashProperties(
    val days: Int = TrashPeriod.DEFAULT_DAYS,
) {
    init {
        if (days !in TrashPeriod.RANGE) throw TrashDaysInvalidException(days)
    }

    val period: TrashPeriod get() = TrashPeriod(days)
}

/** `MAGNEST_TRASH_DAYS` is outside 2 to 90: the server does not start (CORE-TRASH-6). */
class TrashDaysInvalidException(
    val days: Int,
) : IllegalStateException(
        "MAGNEST_TRASH_DAYS (magnest.trash.days) is $days, but the trash keeps things for " +
            "${TrashPeriod.MIN_DAYS} to ${TrashPeriod.MAX_DAYS} days.",
    )
