package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.AccessTokenRepository
import io.projectmagnest.core.auth.application.port.AuthorizationCodeRepository
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.AccessToken
import io.projectmagnest.core.auth.domain.AuthorizationCode
import io.projectmagnest.core.auth.domain.TokenHash
import java.time.Instant
import java.util.UUID

class InMemoryAccessTokenRepository : AccessTokenRepository {
    val tokens = linkedMapOf<UUID, AccessToken>()

    override fun insert(token: AccessToken) {
        tokens[token.id] = token
    }

    override fun findByTokenHash(hash: TokenHash): AccessToken? = tokens.values.firstOrNull { it.tokenHash == hash }

    override fun recordUse(
        id: UUID,
        at: Instant,
    ) {
        tokens.computeIfPresent(id) { _, token -> token.copy(lastUsedAt = at) }
    }

    override fun delete(id: UUID): Boolean = tokens.remove(id) != null

    override fun findByUser(userId: UUID): List<AccessToken> =
        tokens.values.filter { it.userId == userId }.sortedByDescending { it.lastUsedAt }

    override fun deleteByUserExcept(
        userId: UUID,
        keep: UUID?,
    ): Int {
        val ids = tokens.values.filter { it.userId == userId && it.id != keep }.map { it.id }
        ids.forEach(tokens::remove)
        return ids.size
    }

    override fun deleteOfUser(
        id: UUID,
        userId: UUID,
    ): Boolean = tokens[id]?.takeIf { it.userId == userId }?.let { tokens.remove(id) } != null

    override fun deleteUnusedSince(before: Instant): Int {
        val ids = tokens.values.filter { it.lastUsedAt.isBefore(before) }.map { it.id }
        ids.forEach(tokens::remove)
        return ids.size
    }

    override fun deleteAll(): Int = tokens.size.also { tokens.clear() }
}

class InMemoryAuthorizationCodeRepository : AuthorizationCodeRepository {
    val codes = mutableListOf<AuthorizationCode>()

    override fun insert(code: AuthorizationCode) {
        codes += code
    }

    override fun lock(hash: TokenHash): AuthorizationCode? = codes.firstOrNull { it.codeHash == hash }

    override fun markUsed(
        hash: TokenHash,
        at: Instant,
        accessTokenId: UUID,
    ) {
        codes.replaceAll { if (it.codeHash == hash) it.copy(usedAt = at, accessTokenId = accessTokenId) else it }
    }

    override fun deleteExpiredSince(before: Instant): Int {
        val old = codes.filter { it.expiresAt.isBefore(before) }
        codes.removeAll(old)
        return old.size
    }

    override fun deleteByUser(userId: UUID) {
        codes.removeAll { it.userId == userId }
    }
}

fun signOutEverywhere(
    sessions: WebSessionRepository,
    pendingSignIns: PendingSignInRepository,
    tokens: AccessTokenRepository = InMemoryAccessTokenRepository(),
    codes: AuthorizationCodeRepository = InMemoryAuthorizationCodeRepository(),
) = SignOutEverywhereUseCase(sessions, pendingSignIns, tokens, codes)
