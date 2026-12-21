package io.projectmagnest.core.setup.config

import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.setup.domain.InvalidServerIdentityException
import io.projectmagnest.core.setup.domain.ServerIdentityMismatchException
import io.projectmagnest.core.setup.domain.ServerIdentityMissingException
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.UUID

@Tag("EXT-CONN-4")
class ServerIdentityFailureAnalyzerTest {
    private val analyzer = ServerIdentityFailureAnalyzer()

    @Test
    fun `each case tells the admin to restore the file, and how to replace an identity lost for good`() {
        listOf(
            ServerIdentityMissingException("/data/identity.key", UUID.randomUUID()),
            ServerIdentityMismatchException("/data/identity.key", UUID.randomUUID()),
            InvalidServerIdentityException("The identity key file is damaged."),
        ).forEach { cause ->
            val analysis = analyzer.analyze(cause, cause)
            analysis.action shouldContain "MAGNEST_DATA_DIR"
            analysis.action shouldContain "MAGNEST_REPLACE_LOST_IDENTITY=true"
        }
    }
}
