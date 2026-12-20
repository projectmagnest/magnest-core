package io.projectmagnest.core.auth.adapter.outbound.persistence

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.AuthComponentTest
import io.projectmagnest.core.auth.adapter.inbound.schedule.SignInCleanupJob
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID

@AuthComponentTest
class SignInCleanupComponentTest(
    @Autowired private val job: SignInCleanupJob,
    @Autowired private val dsl: DSLContext,
) {
    @AfterEach
    fun cleanUp() {
        dsl.execute("DELETE FROM auth.failed_sign_in")
        dsl.execute("DELETE FROM auth.web_session")
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `old counts of wrong attempts and unused sessions are removed`() {
        // given
        dsl.execute(
            "INSERT INTO auth.failed_sign_in (login_key, address, failed_count, last_failed_at) VALUES " +
                "('login:old', '10.0.0.1', 7, now() - interval '25 hours'), ('login:new', '10.0.0.1', 2, now())",
        )
        val old = UUID.randomUUID()
        val recent = UUID.randomUUID()
        dsl.execute(
            "INSERT INTO auth.web_session (id, user_id, token_hash, created_at, last_used_at) VALUES " +
                "(?, gen_random_uuid(), decode(md5(random()::text), 'hex'), now(), now() - interval '31 days'), " +
                "(?, gen_random_uuid(), decode(md5(random()::text), 'hex'), now(), now() - interval '1 day')",
            old,
            recent,
        )

        // when
        job.run()

        // then
        dsl.fetchValues("SELECT login_key FROM auth.failed_sign_in WHERE login_key LIKE 'login:%'") shouldBe
            listOf("login:new")
        dsl.fetchValues("SELECT id FROM auth.web_session WHERE id IN (?, ?)", old, recent) shouldBe listOf(recent)
    }
}
