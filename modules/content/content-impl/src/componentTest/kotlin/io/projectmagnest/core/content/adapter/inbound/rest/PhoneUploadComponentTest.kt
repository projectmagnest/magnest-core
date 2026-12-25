package io.projectmagnest.core.content.adapter.inbound.rest

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.ResultActionsDsl

/** What the Android app sends with a shared screenshot (MOB-IMG-4, CORE-ITEM-5). */
@ComponentTest
@Tag("MOB-IMG-4")
class PhoneUploadComponentTest : ContentComponentTestBase() {
    @Test
    @Tag("CORE-ITEM-5")
    fun `a screenshot keeps the app it was taken in, shown in its details`() {
        // given
        val id = idOf(api.upload(mark, "shot", screenshot = true, screenshotApp = "  Instagram\u0007 "))
        val unknown = idOf(api.upload(mark, "shot without app", screenshot = true))
        val empty = idOf(api.upload(mark, "shot with empty app", screenshot = true, screenshotApp = " "))

        // then
        api.get(mark, "/api/v1/items/$id").andExpect {
            jsonPath("$.screenshot") { value(true) }
            jsonPath("$.screenshotApp") { value("Instagram") }
        }
        listOf(unknown, empty).forEach {
            api.get(mark, "/api/v1/items/$it").andExpect {
                jsonPath("$.screenshot") { value(true) }
                jsonPath("$.screenshotApp") { doesNotExist() }
            }
        }
    }

    @Test
    fun `an app name without a screenshot is not kept`() {
        val id = idOf(api.upload(mark, "photo", screenshotApp = "Instagram"))
        api.get(mark, "/api/v1/items/$id").andExpect {
            jsonPath("$.screenshot") { value(false) }
            jsonPath("$.screenshotApp") { doesNotExist() }
        }
    }

    @Test
    fun `an app name longer than 100 characters is refused and nothing is saved`() {
        // when
        api.upload(mark, "shot", screenshot = true, screenshotApp = "x".repeat(101)).andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("content.screenshot-app-invalid") }
        }

        // then
        storage.stored.size shouldBe 0
        idOf(api.upload(mark, "shot", screenshot = true, screenshotApp = "é".repeat(100))).isNotEmpty() shouldBe true
    }

    private fun idOf(result: ResultActionsDsl): String =
        api.read(result.andExpect { status { isCreated() } })["item"]["id"].asString()
}
