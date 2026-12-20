package io.projectmagnest.core.content.config

import io.projectmagnest.core.content.domain.TrashPeriod
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis

/** Explains in the log what to correct when the trash setting is out of range (CORE-TRASH-6). */
class TrashDaysFailureAnalyzer : AbstractFailureAnalyzer<TrashDaysInvalidException>() {
    public override fun analyze(
        rootFailure: Throwable,
        cause: TrashDaysInvalidException,
    ): FailureAnalysis =
        FailureAnalysis(
            cause.message ?: "The trash setting is invalid.",
            "Set MAGNEST_TRASH_DAYS in your settings file (.env next to compose.yaml) to a whole number of days from " +
                "${TrashPeriod.MIN_DAYS} to ${TrashPeriod.MAX_DAYS}, or remove it to keep things for " +
                "${TrashPeriod.DEFAULT_DAYS} days. The trash cannot be turned off. Then start Magnest again.",
            cause,
        )
}
