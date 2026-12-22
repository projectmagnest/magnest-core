package io.projectmagnest.core.storage.adapter.outbound.persistence

import io.projectmagnest.core.storage.adapter.outbound.persistence.jooq.tables.records.StoredFileRecord
import io.projectmagnest.core.storage.adapter.outbound.persistence.jooq.tables.references.STORED_FILE
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.application.port.StoredFileRepository
import io.projectmagnest.core.storage.domain.StoredFile
import org.jooq.DSLContext
import org.jooq.impl.DSL.noCondition
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** `storage.stored_file`. */
@Repository
class JooqStoredFileRepository(
    private val dsl: DSLContext,
) : StoredFileRepository {
    override fun find(id: StoredFileId): StoredFile? =
        dsl
            .selectFrom(STORED_FILE)
            .where(STORED_FILE.ID.eq(id.value))
            .fetchOne()
            ?.toStoredFile()

    override fun findBySha256(sha256: String): StoredFile? =
        dsl
            .selectFrom(STORED_FILE)
            .where(STORED_FILE.SHA256.eq(sha256))
            .fetchOne()
            ?.toStoredFile()

    override fun findByFingerprint(sha256: String): Set<StoredFileId> =
        dsl
            .select(STORED_FILE.ID)
            .from(STORED_FILE)
            .where(STORED_FILE.SHA256.eq(sha256))
            .or(STORED_FILE.UPLOAD_SHA256.eq(sha256))
            .fetch(STORED_FILE.ID)
            .mapNotNull { it?.let(::StoredFileId) }
            .toSet()

    override fun insert(file: StoredFile): Boolean =
        dsl
            .insertInto(STORED_FILE)
            .set(STORED_FILE.ID, file.id.value)
            .set(STORED_FILE.STORAGE_KEY, file.storageKey)
            .set(STORED_FILE.SHA256, file.sha256)
            .set(STORED_FILE.UPLOAD_SHA256, file.uploadSha256)
            .set(STORED_FILE.SIZE, file.size)
            .set(STORED_FILE.MIME_TYPE, file.mimeType)
            .set(STORED_FILE.CREATED_AT, file.createdAt.utc())
            .set(STORED_FILE.CLAIMED_AT, file.claimedAt.utc())
            .onConflict(STORED_FILE.SHA256)
            .doNothing()
            .execute() == 1

    override fun claim(
        id: StoredFileId,
        at: Instant,
    ) {
        dsl
            .update(STORED_FILE)
            .set(STORED_FILE.CLAIMED_AT, at.utc())
            .where(STORED_FILE.ID.eq(id.value))
            .execute()
    }

    override fun claimedBefore(
        before: Instant,
        after: StoredFileId?,
        limit: Int,
    ): List<StoredFileId> =
        dsl
            .select(STORED_FILE.ID)
            .from(STORED_FILE)
            .where(STORED_FILE.CLAIMED_AT.lt(before.utc()))
            .and(after?.let { STORED_FILE.ID.gt(it.value) } ?: noCondition())
            .orderBy(STORED_FILE.ID)
            .limit(limit)
            .fetch(STORED_FILE.ID)
            .mapNotNull { it?.let(::StoredFileId) }

    override fun deleteIfClaimedBefore(
        id: StoredFileId,
        before: Instant,
    ): Boolean =
        dsl
            .deleteFrom(STORED_FILE)
            .where(STORED_FILE.ID.eq(id.value))
            .and(STORED_FILE.CLAIMED_AT.lt(before.utc()))
            .execute() == 1

    override fun existing(ids: Collection<StoredFileId>): Set<StoredFileId> =
        if (ids.isEmpty()) {
            emptySet()
        } else {
            dsl
                .select(STORED_FILE.ID)
                .from(STORED_FILE)
                .where(STORED_FILE.ID.`in`(ids.map { it.value }))
                .fetch(STORED_FILE.ID)
                .mapNotNull { it?.let(::StoredFileId) }
                .toSet()
        }

    private fun StoredFileRecord.toStoredFile() =
        StoredFile(
            id = StoredFileId(id),
            storageKey = storageKey,
            sha256 = sha256,
            uploadSha256 = uploadSha256,
            size = size,
            mimeType = mimeType,
            createdAt = createdAt.toInstant(),
            claimedAt = claimedAt.toInstant(),
        )

    private fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)

    override fun compressed(ids: Collection<StoredFileId>): Set<StoredFileId> =
        if (ids.isEmpty()) {
            emptySet()
        } else {
            dsl
                .select(STORED_FILE.ID)
                .from(STORED_FILE)
                .where(STORED_FILE.ID.`in`(ids.map { it.value }))
                .and(STORED_FILE.SHA256.ne(STORED_FILE.UPLOAD_SHA256))
                .fetch(STORED_FILE.ID)
                .mapNotNull { it?.let(::StoredFileId) }
                .toSet()
        }
}
