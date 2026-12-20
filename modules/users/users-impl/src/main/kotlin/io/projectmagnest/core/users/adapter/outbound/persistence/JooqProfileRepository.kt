package io.projectmagnest.core.users.adapter.outbound.persistence

import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.ProfileRepository
import io.projectmagnest.core.users.domain.AccountTakenException
import io.projectmagnest.core.users.domain.DisplayName
import io.projectmagnest.core.users.domain.EmailAddress
import io.projectmagnest.core.users.domain.ImageSaveMode
import io.projectmagnest.core.users.domain.Profile
import org.jooq.DSLContext
import org.jooq.impl.DSL.lower
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Repository

/** Display name, email address and image save mode in `users.app_user`. */
@Repository
class JooqProfileRepository(
    private val dsl: DSLContext,
) : ProfileRepository {
    override fun find(id: UserId): Profile? =
        dsl
            .select(APP_USER.USERNAME, APP_USER.DISPLAY_NAME, APP_USER.EMAIL, APP_USER.IMAGE_SAVE_MODE)
            .from(APP_USER)
            .where(APP_USER.ID.eq(id.value))
            .and(APP_USER.DISABLED_AT.isNull)
            .and(APP_USER.DELETED_AT.isNull)
            .fetchOne { Profile(it.value1()!!, it.value2()!!, it.value3(), ImageSaveMode.ofStored(it.value4()!!)) }

    override fun updateDisplayName(
        id: UserId,
        displayName: DisplayName,
    ) {
        dsl
            .update(APP_USER)
            .set(APP_USER.DISPLAY_NAME, displayName.value)
            .where(APP_USER.ID.eq(id.value))
            .execute()
    }

    override fun updateImageSaveMode(
        id: UserId,
        mode: ImageSaveMode,
    ) {
        dsl
            .update(APP_USER)
            .set(APP_USER.IMAGE_SAVE_MODE, mode.stored)
            .where(APP_USER.ID.eq(id.value))
            .execute()
    }

    override fun emailInUseByOther(
        id: UserId,
        email: EmailAddress,
    ): Boolean =
        dsl.fetchExists(
            dsl
                .selectOne()
                .from(APP_USER)
                .where(lower(APP_USER.EMAIL).eq(email.value.lowercase()))
                .and(APP_USER.ID.ne(id.value)),
        )

    override fun updateEmail(
        id: UserId,
        email: EmailAddress?,
    ) {
        try {
            dsl
                .update(APP_USER)
                .set(APP_USER.EMAIL, email?.value)
                .where(APP_USER.ID.eq(id.value))
                .execute()
        } catch (_: DuplicateKeyException) {
            // Another account took the address since the caller checked (unique index).
            throw AccountTakenException.emailTaken()
        }
    }
}
