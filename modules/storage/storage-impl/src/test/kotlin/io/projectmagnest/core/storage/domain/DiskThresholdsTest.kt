package io.projectmagnest.core.storage.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.storage.api.DiskFullException
import io.projectmagnest.core.storage.api.DiskState
import io.projectmagnest.core.storage.api.DiskStatus
import io.projectmagnest.core.storage.application.usecase.DiskSpaceUseCase
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class DiskThresholdsTest {
    private val prd = DiskThresholds(lowBytes = 10 * GB, lowPercent = 10, fullBytes = 1 * GB)

    @Test
    @Tag("CORE-IMG-11")
    fun `low below 10 GB or 10 percent free, whichever is smaller`() {
        // A 2 TB disk: 10 GB is smaller than 10 %.
        prd.stateOf(DiskReading(freeBytes = 10 * GB, totalBytes = 2_000 * GB)) shouldBe DiskState.OK
        prd.stateOf(DiskReading(freeBytes = 10 * GB - 1, totalBytes = 2_000 * GB)) shouldBe DiskState.LOW
        // A 50 GB disk: 10 % (5 GB) is smaller than 10 GB.
        prd.stateOf(DiskReading(freeBytes = 6 * GB, totalBytes = 50 * GB)) shouldBe DiskState.OK
        prd.stateOf(DiskReading(freeBytes = 4 * GB, totalBytes = 50 * GB)) shouldBe DiskState.LOW
    }

    @Test
    @Tag("CORE-IMG-12")
    fun `full below 1 GB free, even on a small disk`() {
        prd.stateOf(DiskReading(freeBytes = 1 * GB - 1, totalBytes = 2_000 * GB)) shouldBe DiskState.FULL
        prd.stateOf(DiskReading(freeBytes = GB / 2, totalBytes = 4 * GB)) shouldBe DiskState.FULL
        prd.stateOf(DiskReading(freeBytes = 1 * GB, totalBytes = 4 * GB)) shouldBe DiskState.OK
    }

    @Test
    @Tag("CORE-IMG-11")
    fun `the disk with the least room decides, media or database`() {
        val media = DiskReading(freeBytes = 500 * GB, totalBytes = 2_000 * GB)
        val database = DiskReading(freeBytes = 8 * GB, totalBytes = 100 * GB)

        prd.statusOf(listOf(media, database)) shouldBe DiskStatus(DiskState.LOW, 8 * GB, 100 * GB)
    }

    @Test
    @Tag("CORE-IMG-12")
    fun `saving needs room, browsing does not ask`() {
        var free = 5 * GB
        val diskSpace = DiskSpaceUseCase({ listOf(DiskReading(free, 100 * GB)) }, prd)

        diskSpace.requireRoom()
        free = GB / 2
        diskSpace.status().state shouldBe DiskState.FULL
        shouldThrow<DiskFullException> { diskSpace.requireRoom() }
    }

    private companion object {
        const val GB = 1_000_000_000L
    }
}
