package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import javax.sql.DataSource

/** User management across the users and auth contexts, over HTTP, with every answer checked against the contract. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
class UserManagementIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
) {
    private lateinit var admin: ApiClient

    @BeforeEach
    fun firstAdmin() {
        dataSource.resetToFreshInstallation()
        admin = ApiClient(port)
        admin.post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
    }

    @Test
    @Tag("CORE-USER-1")
    @Tag("CORE-USER-2")
    @Tag("CORE-USER-3")
    fun `an admin invites, the invited person joins as a signed-in Member, and the link is gone`() {
        // given
        val created = admin.post(INVITATIONS, "")
        created.status shouldBe 201
        created.shouldMatchContract(INVITATIONS, Request.Method.POST)
        val token = JsonPath.read<String>(created.body, "$.path").removePrefix("/join/")
        val listed = admin.get(INVITATIONS)
        listed.shouldMatchContract(INVITATIONS, Request.Method.GET)
        JsonPath.read<String>(listed.body, "$.items[0].createdBy.displayName") shouldBe "Robin"

        // when
        val guest = ApiClient(port)
        val check = guest.post("/api/v1/auth/join/check", """{"token":"$token"}""")
        val joined =
            guest.post(
                "/api/v1/auth/join",
                """{"token":"$token","username":"mark","displayName":"Mark","password":"pw","email":"mark@example.com"}""",
            )

        // then
        check.shouldMatchContract("/api/v1/auth/join/check", Request.Method.POST)
        check.body shouldContain "\"invitedBy\":\"Robin\""
        joined.status shouldBe 201
        joined.shouldMatchContract("/api/v1/auth/join", Request.Method.POST)
        guest.get("/api/v1/auth/session").body shouldContain "\"roles\":[\"member\"]"
        guest.get(INVITATIONS).status shouldBe 403
        JsonPath.read<List<Any>>(admin.get(INVITATIONS).body, "$.items").size shouldBe 0
        val again = ApiClient(port).post("/api/v1/auth/join/check", """{"token":"$token"}""")
        again.status shouldBe 404
        again.shouldMatchContract("/api/v1/auth/join/check", Request.Method.POST)
        ApiClient(port).post("/api/v1/auth/sign-in", """{"login":"mark@example.com","password":"pw"}""").status shouldBe
            200
    }

    @Test
    @Tag("CORE-USER-2")
    fun `a taken username is a contract-conform conflict and leaves the link usable`() {
        val token = JsonPath.read<String>(admin.post(INVITATIONS, "").body, "$.path").removePrefix("/join/")

        val taken =
            ApiClient(port).post(
                "/api/v1/auth/join",
                """{"token":"$token","username":"ROBIN","displayName":"R","password":"pw"}""",
            )

        taken.status shouldBe 409
        taken.shouldMatchContract("/api/v1/auth/join", Request.Method.POST)
        taken.body shouldContain "users.username-taken"
        ApiClient(port).post("/api/v1/auth/join/check", """{"token":"$token"}""").status shouldBe 200
    }

    /** Invites and joins a Member; returns their browser (signed in) and id. */
    private fun joinedMember(username: String): Pair<ApiClient, String> {
        val token = JsonPath.read<String>(admin.post(INVITATIONS, "").body, "$.path").removePrefix("/join/")
        val browser = ApiClient(port)
        browser
            .post(
                "/api/v1/auth/join",
                """{"token":"$token","username":"$username","displayName":"$username","password":"pw"}""",
            ).status shouldBe 201
        return browser to JsonPath.read(browser.get("/api/v1/auth/session").body, "$.userId")
    }

    @Test
    @Tag("CORE-USER-4")
    @Tag("CORE-USER-5")
    @Tag("CORE-USER-6")
    @Tag("CORE-USER-9")
    fun `an admin sees the users, shares the Admin role, and disabling signs the user out at once`() {
        // given
        val (markBrowser, markId) = joinedMember("mark")

        // then: the list, with last use from signing in
        val list = admin.get("$USERS?q=MAR")
        list.shouldMatchContract(USERS, Request.Method.GET)
        JsonPath.read<String>(list.body, "$.items[0].username") shouldBe "mark"
        JsonPath.read<String?>(list.body, "$.items[0].lastUsedAt") shouldNotBe null
        admin.get("$USERS/counts").shouldMatchContract("$USERS/counts", Request.Method.GET)

        // when: mark becomes an admin, and the role works at once
        val granted = admin.put("$USERS/$markId/roles/admin")
        granted.shouldMatchContract("$USERS/{userId}/roles/admin", Request.Method.PUT)
        markBrowser.get(USERS).status shouldBe 200

        // when: mark takes the role from robin, then cannot lose it as the last admin
        val robinId = JsonPath.read<String>(admin.get("/api/v1/auth/session").body, "$.userId")
        markBrowser.delete("$USERS/$robinId/roles/admin").status shouldBe 200
        val last = markBrowser.delete("$USERS/$markId/roles/admin")
        last.status shouldBe 409
        last.shouldMatchContract("$USERS/{userId}/roles/admin", Request.Method.DELETE)
        last.body shouldContain "users.last-admin"
        admin.get(USERS).status shouldBe 403

        // when: robin is an admin again and disables mark
        markBrowser.put("$USERS/$robinId/roles/admin").status shouldBe 200
        val disabled = admin.post("$USERS/$markId/disable", "")
        disabled.shouldMatchContract("$USERS/{userId}/disable", Request.Method.POST)

        // then: mark is signed out at once and cannot sign in; enabling brings the account back as before
        markBrowser.get("/api/v1/auth/session").status shouldBe 401
        ApiClient(port).post("/api/v1/auth/sign-in", """{"login":"mark","password":"pw"}""").status shouldBe 401
        admin.post("$USERS/$markId/enable", "").status shouldBe 200
        val again = ApiClient(port)
        again.post("/api/v1/auth/sign-in", """{"login":"mark","password":"pw"}""").status shouldBe 200
        again.get("/api/v1/auth/session").body shouldContain "\"roles\":[\"admin\",\"member\"]"
    }

    @Test
    @Tag("CORE-USER-7")
    @Tag("CORE-USER-8")
    fun `an admin helps with a reset link and by turning off a lost second factor, and the user is told`() {
        // given: mark has a second factor
        val (markBrowser, markId) = joinedMember("mark")
        val secret = JsonPath.read<String>(markBrowser.post("/api/v1/auth/second-factor/setup", "").body, "$.secret")
        markBrowser
            .post("/api/v1/auth/second-factor/confirm", """{"code":"${totpCode(secret, 0)}"}""")
            .status shouldBe 200
        val user = admin.get("$USERS/$markId")
        user.shouldMatchContract("$USERS/{userId}", Request.Method.GET)
        JsonPath.read<String?>(user.body, "$.secondFactorSince") shouldNotBe null

        // when: the admin turns it off
        val off = admin.post("$USERS/$markId/second-factor/turn-off", "")
        off.shouldMatchContract("$USERS/{userId}/second-factor/turn-off", Request.Method.POST)
        off.body shouldNotContain "secondFactorSince"
        val again = admin.post("$USERS/$markId/second-factor/turn-off", "")
        again.status shouldBe 409
        again.shouldMatchContract("$USERS/{userId}/second-factor/turn-off", Request.Method.POST)

        // when: the admin makes a reset link and mark sets a new password with it
        val link = admin.post("$USERS/$markId/reset-link", "")
        link.shouldMatchContract("$USERS/{userId}/reset-link", Request.Method.POST)
        val token = JsonPath.read<String>(link.body, "$.path").removePrefix("/reset-password/")
        ApiClient(port)
            .post("/api/v1/auth/password-reset", """{"token":"$token","newPassword":"new secret"}""")
            .status shouldBe 204

        // then: mark signs in with the new password only, and sees both notices once
        val phone = ApiClient(port)
        phone.post("/api/v1/auth/sign-in", """{"login":"mark","password":"new secret"}""").body shouldContain
            "\"status\":\"signed-in\""
        val session = phone.get("/api/v1/auth/session").body
        session shouldContain "second-factor-off"
        session shouldContain "password-reset"
    }

    @Test
    @Tag("CORE-USER-10")
    fun `an admin deletes an account, which signs the user out at once, and restores it`() {
        // given
        val (markBrowser, markId) = joinedMember("mark")

        // when
        val mismatch = admin.post("$USERS/$markId/delete", """{"confirmUsername":"marc"}""")
        mismatch.status shouldBe 422
        mismatch.shouldMatchContract("$USERS/{userId}/delete", Request.Method.POST)
        val deleted = admin.post("$USERS/$markId/delete", """{"confirmUsername":"mark"}""")

        // then: signed out, cannot sign in, listed as deleted
        deleted.shouldMatchContract("$USERS/{userId}/delete", Request.Method.POST)
        JsonPath.read<String>(deleted.body, "$.deletion.deletedBy.displayName") shouldBe "Robin"
        markBrowser.get("/api/v1/auth/session").status shouldBe 401
        ApiClient(port).post("/api/v1/auth/sign-in", """{"login":"mark","password":"pw"}""").status shouldBe 401
        val list = admin.get("$USERS?status=deleted")
        list.shouldMatchContract(USERS, Request.Method.GET)
        JsonPath.read<String>(list.body, "$.items[0].username") shouldBe "mark"

        // when: restored, mark signs in again
        val restored = admin.post("$USERS/$markId/restore", "")
        restored.shouldMatchContract("$USERS/{userId}/restore", Request.Method.POST)
        ApiClient(port).post("/api/v1/auth/sign-in", """{"login":"mark","password":"pw"}""").status shouldBe 200
    }

    @Test
    @Tag("CORE-USER-11")
    fun `a member changes the display name, and the email address only with the password, wrong ones counted`() {
        // given
        val (mark, _) = joinedMember("mark")

        // when: the display name changes at once, also for the session
        val renamed = mark.patch(PROFILE, """{"displayName":"Mark Lysenko"}""")
        renamed.shouldMatchContract(PROFILE, Request.Method.PATCH)
        mark.get("/api/v1/auth/session").body shouldContain "\"displayName\":\"Mark Lysenko\""

        // when: an email address with the password, then the address signs in
        val added = mark.put(EMAIL, """{"email":"mark@example.com","password":"pw"}""")
        added.shouldMatchContract(EMAIL, Request.Method.PUT)
        mark.get(PROFILE).also { it.shouldMatchContract(PROFILE, Request.Method.GET) }.body shouldContain
            "mark@example.com"
        ApiClient(port)
            .post("/api/v1/auth/sign-in", """{"login":"mark@example.com","password":"pw"}""")
            .status shouldBe 200

        // then: wrong passwords count like wrong sign-ins, also though each answer changes nothing
        repeat(5) {
            val wrong = mark.put(EMAIL, """{"email":null,"password":"wrong"}""")
            wrong.status shouldBe 422
            wrong.shouldMatchContract(EMAIL, Request.Method.PUT)
        }
        val blocked = mark.put(EMAIL, """{"email":null,"password":"pw"}""")
        blocked.status shouldBe 429
        blocked.shouldMatchContract(EMAIL, Request.Method.PUT)
        mark.get(PROFILE).body shouldContain "mark@example.com"
    }

    private companion object {
        const val PROFILE = "/api/v1/users/me/profile"
        const val EMAIL = "/api/v1/users/me/email"
        const val INVITATIONS = "/api/v1/admin/invitations"
        const val USERS = "/api/v1/admin/users"
    }
}
