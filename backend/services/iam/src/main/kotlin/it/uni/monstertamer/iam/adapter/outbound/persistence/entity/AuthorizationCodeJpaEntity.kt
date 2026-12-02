package it.uni.monstertamer.iam.adapter.outbound.persistence.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "authorization_codes", schema = "iam")
class AuthorizationCodeJpaEntity {
    @Id
    lateinit var id: UUID

    @Column(name = "account_id", nullable = false)
    lateinit var accountId: UUID

    @Column(name = "client_id", nullable = false, length = 128)
    lateinit var clientId: String

    @Column(name = "redirect_uri", nullable = false, length = 2048)
    lateinit var redirectUri: String

    @Column(nullable = false, length = 512)
    lateinit var scopes: String

    @Column(name = "code_challenge", nullable = false, length = 43)
    lateinit var codeChallenge: String

    @Column(name = "code_hash", nullable = false, unique = true, length = 64)
    lateinit var codeHash: String

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant

    @Column(name = "expires_at", nullable = false)
    lateinit var expiresAt: Instant

    @Column(name = "consumed_at")
    var consumedAt: Instant? = null

    @Column(name = "refresh_token_family_id")
    var refreshTokenFamilyId: UUID? = null
}
