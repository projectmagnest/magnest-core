package io.projectmagnest.core.app

import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.app.database.DatabaseNewerThanServerException
import io.projectmagnest.core.app.database.DatabaseNewerThanServerFailureAnalyzer
import io.projectmagnest.core.app.database.DatabaseUpdateFailedException
import io.projectmagnest.core.app.database.DatabaseUpdateFailedFailureAnalyzer
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/** What the log tells the admin when the database does not fit the server (CORE-REL-3). */
@Tag("CORE-REL-3")
class DatabaseUpdateFailureAnalyzerTest {
    @Test
    fun `an older version names the version that is needed and warns that going back needs a backup`() {
        val cause = DatabaseNewerThanServerException("0.1.0-alpha.1", "0.1.0-alpha.3")

        val analysis = DatabaseNewerThanServerFailureAnalyzer().analyze(cause, cause)

        analysis.description shouldContain "updated by Magnest 0.1.0-alpha.3, which is newer than this version " +
            "(0.1.0-alpha.1)"
        analysis.action shouldContain "MAGNEST_VERSION=0.1.0-alpha.3"
        analysis.action shouldContain "only by restoring a backup"
    }

    @Test
    fun `a failed update says that nothing was changed and which version still works`() {
        val cause = DatabaseUpdateFailedException("0.1.0-alpha.2", "0.1.0-alpha.1", true, RuntimeException("boom"))

        val analysis = DatabaseUpdateFailedFailureAnalyzer().analyze(cause, cause)

        analysis.description shouldContain "nothing was changed"
        analysis.description shouldContain "boom"
        analysis.action shouldContain "Magnest 0.1.0-alpha.1 still works with this database"
        analysis.action shouldContain "MAGNEST_VERSION=0.1.0-alpha.1"
    }
}
