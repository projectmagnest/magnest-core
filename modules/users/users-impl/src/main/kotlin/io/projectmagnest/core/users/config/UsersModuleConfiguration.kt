package io.projectmagnest.core.users.config

import io.projectmagnest.core.users.api.AccountAccess
import io.projectmagnest.core.users.api.PasswordConfirmation
import io.projectmagnest.core.users.api.StorageUsage
import io.projectmagnest.core.users.application.port.AccountNoticeRepository
import io.projectmagnest.core.users.application.port.InvitationRepository
import io.projectmagnest.core.users.application.port.OneTimeLinkRepository
import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.application.port.ProfileRepository
import io.projectmagnest.core.users.application.port.UserAdministrationRepository
import io.projectmagnest.core.users.application.port.UserDeletionRepository
import io.projectmagnest.core.users.application.port.UserEventPublisher
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.application.usecase.AccountNoticesUseCase
import io.projectmagnest.core.users.application.usecase.CheckPasswordUseCase
import io.projectmagnest.core.users.application.usecase.CreateFirstAdminUseCase
import io.projectmagnest.core.users.application.usecase.FindActiveUserUseCase
import io.projectmagnest.core.users.application.usecase.InvitationsUseCase
import io.projectmagnest.core.users.application.usecase.ProfileUseCase
import io.projectmagnest.core.users.application.usecase.ResetLinksUseCase
import io.projectmagnest.core.users.application.usecase.SetPasswordUseCase
import io.projectmagnest.core.users.application.usecase.SignInHelpUseCase
import io.projectmagnest.core.users.application.usecase.UserAdministrationUseCase
import io.projectmagnest.core.users.application.usecase.UserDeletionUseCase
import org.springframework.beans.factory.ObjectProvider
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Wires the users context. Domain and application classes are plain Kotlin and created here. */
@Configuration(proxyBeanMethods = false)
class UsersModuleConfiguration {
    @Bean
    fun createFirstAdminUseCase(
        repository: UserRepository,
        passwordHasher: PasswordHasher,
        clock: Clock,
    ) = CreateFirstAdminUseCase(repository, passwordHasher, clock)

    @Bean
    fun findActiveUserUseCase(repository: UserRepository) = FindActiveUserUseCase(repository)

    @Bean
    fun checkPasswordUseCase(
        repository: UserRepository,
        passwordHasher: PasswordHasher,
    ) = CheckPasswordUseCase(repository, passwordHasher)

    @Bean
    fun setPasswordUseCase(
        repository: UserRepository,
        passwordHasher: PasswordHasher,
    ) = SetPasswordUseCase(repository, passwordHasher)

    @Bean
    fun resetLinksUseCase(
        repository: UserRepository,
        links: OneTimeLinkRepository,
        notices: AccountNoticeRepository,
        passwordHasher: PasswordHasher,
        clock: Clock,
    ) = ResetLinksUseCase(repository, links, notices, passwordHasher, clock)

    @Bean
    fun accountNoticesUseCase(
        notices: AccountNoticeRepository,
        clock: Clock,
    ) = AccountNoticesUseCase(notices, clock)

    @Bean
    fun invitationsUseCase(
        invitations: InvitationRepository,
        repository: UserRepository,
        passwordHasher: PasswordHasher,
        clock: Clock,
    ) = InvitationsUseCase(invitations, repository, passwordHasher, clock)

    /**
     * [StorageUsage] comes from the context that stores content; until there is one, every library takes 0 bytes.
     */
    @Bean
    fun userAdministrationUseCase(
        users: UserAdministrationRepository,
        invitations: InvitationRepository,
        events: UserEventPublisher,
        storage: ObjectProvider<StorageUsage>,
        access: AccountAccess,
        clock: Clock,
    ) = UserAdministrationUseCase(users, invitations, events, storage.getIfAvailable { NO_STORAGE }, access, clock)

    @Bean
    fun userDeletionUseCase(
        users: UserAdministrationRepository,
        deletions: UserDeletionRepository,
        invitations: InvitationRepository,
        links: OneTimeLinkRepository,
        events: UserEventPublisher,
        clock: Clock,
    ) = UserDeletionUseCase(users, deletions, invitations, links, events, clock)

    /** [AccountAccess] is implemented by the auth context, which owns second factors. */
    @Bean
    fun signInHelpUseCase(
        users: UserAdministrationRepository,
        resetLinks: ResetLinksUseCase,
        access: AccountAccess,
    ) = SignInHelpUseCase(users, resetLinks, access)

    /** [PasswordConfirmation] is implemented by the auth context, which counts wrong passwords. */
    @Bean
    fun profileUseCase(
        profiles: ProfileRepository,
        passwords: PasswordConfirmation,
    ) = ProfileUseCase(profiles, passwords)

    private companion object {
        val NO_STORAGE = StorageUsage { emptyMap() }
    }
}
