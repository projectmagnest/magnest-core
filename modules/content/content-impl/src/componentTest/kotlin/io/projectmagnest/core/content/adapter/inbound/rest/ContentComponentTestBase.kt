package io.projectmagnest.core.content.adapter.inbound.rest

import io.projectmagnest.core.content.ContentClient
import io.projectmagnest.core.content.FakeStorage
import io.projectmagnest.core.content.FakeUsers
import io.projectmagnest.core.content.TestClock
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID

/** Shared setup of content's component tests: two users, a fake storage, a clock to move, a clean schema. */
abstract class ContentComponentTestBase {
    @Autowired protected lateinit var api: ContentClient

    @Autowired protected lateinit var storage: FakeStorage

    @Autowired protected lateinit var clock: TestClock

    @Autowired protected lateinit var dsl: DSLContext

    @Autowired protected lateinit var users: FakeUsers

    protected val mark: UUID = UUID.randomUUID()
    protected val anna: UUID = UUID.randomUUID()

    @AfterEach
    fun cleanUp() {
        dsl.execute("DELETE FROM content.collection")
        dsl.execute("DELETE FROM content.item")
        dsl.execute("DELETE FROM content.upload_request")
        dsl.execute("DELETE FROM content.compression_run")
        storage.clear()
        users.clear()
        clock.reset()
    }

    /** Saves images one second apart, the first one oldest. */
    protected fun saveAll(
        user: UUID,
        vararg bytes: String,
        collectionId: UUID? = null,
    ): List<UUID> =
        bytes.map {
            clock.advance()
            api.save(user, it, collectionId)
        }
}
