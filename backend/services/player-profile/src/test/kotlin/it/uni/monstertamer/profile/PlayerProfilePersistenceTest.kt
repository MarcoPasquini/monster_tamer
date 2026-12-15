package it.uni.monstertamer.profile

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import it.uni.monstertamer.profile.application.command.SendFriendRequestCommand
import it.uni.monstertamer.profile.application.command.UpdateMyProfileCommand
import it.uni.monstertamer.profile.application.exception.ProfileVersionConflictException
import it.uni.monstertamer.profile.application.port.outbound.AvatarRepository
import it.uni.monstertamer.profile.application.port.outbound.FriendshipRepository
import it.uni.monstertamer.profile.application.port.outbound.GameInitializationRepository
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileRepository
import it.uni.monstertamer.profile.application.usecase.SendFriendRequestUseCase
import it.uni.monstertamer.profile.application.usecase.TransactionRunner
import it.uni.monstertamer.profile.application.usecase.UpdateMyProfileUseCase
import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.model.CanonicalPlayerPair
import it.uni.monstertamer.profile.domain.model.DisplayName
import it.uni.monstertamer.profile.domain.model.Friendship
import it.uni.monstertamer.profile.domain.model.GameInitialization
import it.uni.monstertamer.profile.domain.model.GrantedStarterSnapshot
import it.uni.monstertamer.profile.domain.model.InitializationStatus
import it.uni.monstertamer.profile.domain.model.PatchValue
import it.uni.monstertamer.profile.domain.model.PlayerProfile
import it.uni.monstertamer.profile.domain.model.PlayerTimezone
import it.uni.monstertamer.profile.domain.model.RequestedProfilePatch
import jakarta.inject.Inject
import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@QuarkusTest
@TestProfile(PlayerProfileTestProfile::class)
class PlayerProfilePersistenceTest {
    @Inject
    lateinit var entityManager: EntityManager

    @Inject
    lateinit var transactionRunner: TransactionRunner

    @Inject
    lateinit var avatarRepository: AvatarRepository

    @Inject
    lateinit var playerProfileRepository: PlayerProfileRepository

    @Inject
    lateinit var gameInitializationRepository: GameInitializationRepository

    @Inject
    lateinit var friendshipRepository: FriendshipRepository

    @Inject
    lateinit var updateMyProfileUseCase: UpdateMyProfileUseCase

    @Inject
    lateinit var sendFriendRequestUseCase: SendFriendRequestUseCase

    @Test
    fun `flyway seeds active avatars and drops legacy factions table in player_profile schema`() {
        val avatars = avatarRepository.findAllActive()
        assertEquals(4, avatars.size)
        assertEquals(
            listOf("moon-traveler", "mushroom-scout", "cactus-ranger", "kettle-explorer"),
            avatars.map { it.code },
        )
        assertTrue(avatars.all { it.imageKey.startsWith("avatars/") && it.imageKey.endsWith(".png") })
        assertNull(avatarRepository.findActiveById(UUID.fromString("61111111-1111-4111-8111-000000000005")))
        assertNull(avatarRepository.findActiveById(UUID.fromString("61111111-1111-4111-8111-000000000006")))

        val factionsTableExists = entityManager.createNativeQuery(
            """
            SELECT COUNT(*)
            FROM information_schema.tables
            WHERE table_schema = 'player_profile' AND table_name = 'factions'
            """.trimIndent(),
        ).singleResult as Number
        assertEquals(0L, factionsTableExists.toLong())
    }

    @Test
    fun `postgresql constraints enforce profile invariants and foreign keys`() {
        val playerId = UUID.randomUUID()

        assertThrows(PersistenceException::class.java) {
            transactionRunner.inNewTransaction {
                entityManager.createNativeQuery(
                    """
                    INSERT INTO player_profile.player_profiles
                        (player_id, display_name, normalized_display_name, timezone, initialized, version, created_at, updated_at)
                    VALUES (:id, 'ab', 'ab', 'UTC', FALSE, 0, NOW(), NOW())
                    """.trimIndent(),
                ).setParameter("id", playerId).executeUpdate()
            }
        }

        assertThrows(PersistenceException::class.java) {
            transactionRunner.inNewTransaction {
                entityManager.createNativeQuery(
                    """
                    INSERT INTO player_profile.player_profiles
                        (player_id, display_name, normalized_display_name, timezone, initialized, version, created_at, updated_at)
                    VALUES (:id, 'Ash', 'DIFFERENT', 'UTC', FALSE, 0, NOW(), NOW())
                    """.trimIndent(),
                ).setParameter("id", playerId).executeUpdate()
            }
        }

        assertThrows(PersistenceException::class.java) {
            transactionRunner.inNewTransaction {
                entityManager.createNativeQuery(
                    """
                    INSERT INTO player_profile.player_profiles
                        (player_id, timezone, initialized, initialized_at, version, created_at, updated_at)
                    VALUES (:id, 'UTC', TRUE, NULL, 0, NOW(), NOW())
                    """.trimIndent(),
                ).setParameter("id", playerId).executeUpdate()
            }
        }

        assertThrows(PersistenceException::class.java) {
            transactionRunner.inNewTransaction {
                entityManager.createNativeQuery(
                    """
                    INSERT INTO player_profile.player_profiles
                        (player_id, avatar_id, timezone, initialized, version, created_at, updated_at)
                    VALUES (:id, :badAvatar, 'UTC', FALSE, 0, NOW(), NOW())
                    """.trimIndent(),
                )
                    .setParameter("id", playerId)
                    .setParameter("badAvatar", UUID.randomUUID())
                    .executeUpdate()
            }
        }

        assertThrows(PersistenceException::class.java) {
            transactionRunner.inNewTransaction {
                entityManager.createNativeQuery(
                    """
                    INSERT INTO player_profile.player_profiles
                        (player_id, username, normalized_username, timezone, initialized, version, created_at, updated_at)
                    VALUES (:id, 'Ash_User', 'WRONG_CASE', 'UTC', FALSE, 0, NOW(), NOW())
                    """.trimIndent(),
                ).setParameter("id", playerId).executeUpdate()
            }
        }

        assertThrows(PersistenceException::class.java) {
            transactionRunner.inNewTransaction {
                entityManager.createNativeQuery(
                    """
                    INSERT INTO player_profile.player_profiles
                        (player_id, username, normalized_username, timezone, initialized, version, created_at, updated_at)
                    VALUES (:id, '   ', '   ', 'UTC', FALSE, 0, NOW(), NOW())
                    """.trimIndent(),
                ).setParameter("id", playerId).executeUpdate()
            }
        }

        assertNull(playerProfileRepository.findByPlayerId(playerId))

        // Unicode accented display names satisfy PostgreSQL display_name/normalized_display_name constraints
        for (accentedName in listOf("Nicolò", "Élodie", "José")) {
            val accentedPlayerId = UUID.randomUUID()
            val saved = updateMyProfileUseCase.execute(
                UpdateMyProfileCommand(
                    playerId = accentedPlayerId,
                    username = "user_${accentedPlayerId.toString().take(6)}",
                    displayName = PatchValue.Present(accentedName),
                ),
            )
            assertEquals(accentedName, saved.displayName)
            assertEquals(accentedName, playerProfileRepository.findByPlayerId(accentedPlayerId)?.displayName?.value)
        }
    }

    @Test
    fun `username search in postgresql filters initialized profiles ranks exact prefix substring escapes like wildcards and reports exact totalCount`() {
        val now = Instant.parse("2026-12-12T10:00:00Z")
        val suffix = UUID.randomUUID().toString().take(6)
        val caller = UUID.randomUUID()
        val exact = UUID.randomUUID()
        val prefix = UUID.randomUUID()
        val contains = UUID.randomUUID()
        val uninitializedMatch = UUID.randomUUID()
        val wildLiteral = UUID.randomUUID()
        val nonMatch = UUID.randomUUID()

        transactionRunner.inNewTransaction {
            playerProfileRepository.save(PlayerProfile.createNew(caller, now, "hero_$suffix").markInitialized(now))
            playerProfileRepository.save(PlayerProfile.createNew(exact, now, "Ash_$suffix").markInitialized(now))
            playerProfileRepository.save(PlayerProfile.createNew(prefix, now, "ash_${suffix}_pro").markInitialized(now))
            playerProfileRepository.save(PlayerProfile.createNew(contains, now, "mega_ash_$suffix").markInitialized(now))
            // Uninitialized row with a matching username must be omitted from both results and totalCount
            playerProfileRepository.save(PlayerProfile.createNew(uninitializedMatch, now, "ash_${suffix}_uninit"))
            playerProfileRepository.save(PlayerProfile.createNew(wildLiteral, now, "top_100%!_$suffix").markInitialized(now))
            playerProfileRepository.save(PlayerProfile.createNew(nonMatch, now, "topX100abc$suffix").markInitialized(now))
        }

        // Exact -> Prefix -> Substring ordering with limit < totalCount, excluding uninitialized rows
        val ranked = playerProfileRepository.searchInitializedByUsername(
            normalizedQuery = "ash_$suffix",
            excludePlayerId = caller,
            limit = 2,
        )
        assertEquals(3L, ranked.totalCount)
        assertEquals(listOf(exact, prefix), ranked.profiles.map { it.playerId })

        val uninitializedDirect = playerProfileRepository.searchInitializedByUsername(
            normalizedQuery = "ash_${suffix}_uninit",
            excludePlayerId = caller,
            limit = 10,
        )
        assertEquals(0L, uninitializedDirect.totalCount)
        assertTrue(uninitializedDirect.profiles.isEmpty())

        // Self is excluded even when username matches
        val selfExcluded = playerProfileRepository.searchInitializedByUsername(
            normalizedQuery = "hero_$suffix",
            excludePlayerId = caller,
            limit = 10,
        )
        assertEquals(0L, selfExcluded.totalCount)

        // Literal LIKE special characters %, _, ! are escaped instead of acting as wildcards
        val literal = playerProfileRepository.searchInitializedByUsername(
            normalizedQuery = "100%!_$suffix",
            excludePlayerId = caller,
            limit = 10,
        )
        assertEquals(1L, literal.totalCount)
        assertEquals(wildLiteral, literal.profiles.single().playerId)
    }

    @Test
    fun `game initialization persists V3 fields enforces active uniqueness and claims recoverable rows`() {
        val playerId = UUID.randomUUID()
        val now = Instant.parse("2026-12-12T10:00:00Z")
        val species1 = UUID.fromString("51111111-1111-4111-8111-000000000001")
        val avatarId = UUID.fromString("61111111-1111-4111-8111-000000000001")
        val token1 = UUID.randomUUID()
        val token2 = UUID.randomUUID()

        transactionRunner.inNewTransaction {
            playerProfileRepository.save(PlayerProfile.createNew(playerId, now))
            val failed = GameInitialization.start(
                id = UUID.randomUUID(),
                playerId = playerId,
                idempotencyKey = "key-failed-1",
                requestFingerprint = "1".repeat(64),
                starterSpeciesIds = listOf(species1),
                requestedProfile = RequestedProfilePatch(displayName = DisplayName.parse("Rejected"), avatarId = avatarId),
                leaseToken = token1,
                leaseUntil = now.plusSeconds(30),
                now = now,
            ).markFailed(token1, "UNKNOWN_SPECIES", "Bad species", now.plusSeconds(1))
            gameInitializationRepository.save(failed)
        }

        val activeOpId = UUID.randomUUID()
        val starterOpId = UUID.randomUUID()
        val starterMonsterId = UUID.randomUUID()
        val walletOpId = UUID.randomUUID()
        transactionRunner.inNewTransaction {
            val active = GameInitialization.start(
                id = activeOpId,
                playerId = playerId,
                idempotencyKey = "key-active-1",
                requestFingerprint = "2".repeat(64),
                starterSpeciesIds = listOf(species1),
                requestedProfile = RequestedProfilePatch(
                    displayName = DisplayName.parse("Red Tamer"),
                    avatarId = avatarId,
                    timezone = PlayerTimezone.parse("Europe/Rome"),
                ),
                leaseToken = token2,
                leaseUntil = now.plusSeconds(30),
                now = now.plusSeconds(5),
            ).recordStarterGranted(
                expectedLeaseToken = token2,
                starterOperationId = starterOpId,
                starters = listOf(
                    GrantedStarterSnapshot(
                        ownedMonsterId = starterMonsterId,
                        speciesId = species1,
                        speciesCode = "pyrokit",
                        speciesName = "Pyrokit",
                        elementType = "FIRE",
                        level = 1,
                        currentHp = 95,
                        maxHp = 95,
                    ),
                ),
                newLeaseUntil = now.plusSeconds(60),
                now = now.plusSeconds(6),
            ).recordWalletInitialized(
                expectedLeaseToken = token2,
                walletOperationId = walletOpId,
                walletBalanceCoins = 0L,
                newLeaseUntil = now.plusSeconds(90),
                now = now.plusSeconds(7),
            )
            gameInitializationRepository.save(active)
        }

        // Verify V3 columns + JSONB round-trip persistence
        val reloaded = gameInitializationRepository.findById(activeOpId)
        assertNotNull(reloaded)
        assertEquals(InitializationStatus.WALLET_INITIALIZED, reloaded!!.status)
        assertEquals(listOf(species1), reloaded.starterSpeciesIds)
        assertEquals("Red Tamer", reloaded.requestedProfile?.displayName?.value)
        assertEquals(avatarId, reloaded.requestedProfile?.avatarId)
        assertEquals("Europe/Rome", reloaded.requestedProfile?.timezone?.zoneId)
        assertEquals(walletOpId, reloaded.walletOperationId)
        assertEquals(token2, reloaded.leaseToken)
        assertEquals(1, reloaded.grantedStarters.size)
        assertEquals(starterMonsterId, reloaded.grantedStarters.single().ownedMonsterId)

        // While lease is active (before now+90s), claimNextRecoverable must NOT claim it
        val notDue = gameInitializationRepository.claimNextRecoverable(
            now = now.plusSeconds(40),
            leaseToken = UUID.randomUUID(),
            leaseUntil = now.plusSeconds(70),
            maxAttempts = 20,
        )
        assertTrue(notDue == null || notDue.id != activeOpId)

        // Once lease expires (after now+90s), claimNextRecoverable claims it with a fresh fencing token
        val recoveryToken = UUID.randomUUID()
        val claimed = gameInitializationRepository.claimNextRecoverable(
            now = now.plusSeconds(120),
            leaseToken = recoveryToken,
            leaseUntil = now.plusSeconds(150),
            maxAttempts = 20,
        )
        assertNotNull(claimed)
        assertEquals(activeOpId, claimed!!.id)
        assertEquals(recoveryToken, claimed.leaseToken)

        // Second active row for the same player violates uq_game_initializations_player_active
        assertThrows(PersistenceException::class.java) {
            transactionRunner.inNewTransaction {
                val duplicateActive = GameInitialization.start(
                    id = UUID.randomUUID(),
                    playerId = playerId,
                    idempotencyKey = "key-active-2",
                    requestFingerprint = "3".repeat(64),
                    starterSpeciesIds = listOf(species1),
                    leaseToken = UUID.randomUUID(),
                    leaseUntil = now.plusSeconds(30),
                    now = now.plusSeconds(10),
                )
                gameInitializationRepository.save(duplicateActive)
            }
        }
    }

    @Test
    fun `friendship constraints enforce unsigned canonical UUID ordering and no self friendships in postgresql`() {
        val lowPlayer = UUID.fromString("01111111-1111-4111-8111-${UUID.randomUUID().toString().substring(24)}")
        val highPlayer = UUID.fromString("f9999999-9999-4999-8999-${UUID.randomUUID().toString().substring(24)}")
        val now = Instant.parse("2026-12-12T10:00:00Z")

        transactionRunner.inNewTransaction {
            playerProfileRepository.save(PlayerProfile.createNew(lowPlayer, now))
            playerProfileRepository.save(PlayerProfile.createNew(highPlayer, now))
            val friendship = Friendship.request(
                id = UUID.randomUUID(),
                requesterId = highPlayer,
                addresseeId = lowPlayer,
                now = now,
            )
            friendshipRepository.save(friendship)
        }

        val pair = CanonicalPlayerPair.of(lowPlayer, highPlayer)
        val loaded = friendshipRepository.findByPair(pair)
        assertNotNull(loaded)
        assertEquals(highPlayer, loaded!!.requesterId)
        assertEquals(lowPlayer, loaded.addresseeId)

        assertThrows(PersistenceException::class.java) {
            transactionRunner.inNewTransaction {
                entityManager.createNativeQuery(
                    """
                    INSERT INTO player_profile.friendships
                        (id, player_low_id, player_high_id, requester_id, addressee_id, status, created_at, updated_at)
                    VALUES (:id, :p, :p, :p, :p, 'PENDING', NOW(), NOW())
                    """.trimIndent(),
                )
                    .setParameter("id", UUID.randomUUID())
                    .setParameter("p", lowPlayer)
                    .executeUpdate()
            }
        }

        assertThrows(PersistenceException::class.java) {
            transactionRunner.inNewTransaction {
                entityManager.createNativeQuery(
                    """
                    INSERT INTO player_profile.friendships
                        (id, player_low_id, player_high_id, requester_id, addressee_id, status, created_at, updated_at)
                    VALUES (:id, :low, :high, :low, :high, 'PENDING', NOW(), NOW())
                    """.trimIndent(),
                )
                    .setParameter("id", UUID.randomUUID())
                    .setParameter("low", lowPlayer)
                    .setParameter("high", highPlayer)
                    .executeUpdate()
            }
        }
    }

    @Test
    fun `concurrent opposite friend requests and concurrent profile updates serialize cleanly`() {
        val playerA = UUID.randomUUID()
        val playerB = UUID.randomUUID()
        val now = Instant.parse("2026-12-12T10:00:00Z")

        transactionRunner.inNewTransaction {
            playerProfileRepository.save(
                PlayerProfile.createNew(playerA, now, "conc_a_${playerA.toString().take(6)}").markInitialized(now),
            )
            playerProfileRepository.save(
                PlayerProfile.createNew(playerB, now, "conc_b_${playerB.toString().take(6)}").markInitialized(now),
            )
        }

        val executor = Executors.newFixedThreadPool(2)
        try {
            val startFriendLatch = CountDownLatch(1)
            val f1 = executor.submit(
                Callable {
                    startFriendLatch.await(5, TimeUnit.SECONDS)
                    runCatching { sendFriendRequestUseCase.execute(SendFriendRequestCommand(playerA, targetPlayerId = playerB)) }
                },
            )
            val f2 = executor.submit(
                Callable {
                    startFriendLatch.await(5, TimeUnit.SECONDS)
                    runCatching { sendFriendRequestUseCase.execute(SendFriendRequestCommand(playerB, targetPlayerId = playerA)) }
                },
            )
            startFriendLatch.countDown()
            val friendOutcomes = listOf(f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS))
            assertEquals(1, friendOutcomes.count { it.isSuccess })
            val failure = friendOutcomes.single { it.isFailure }.exceptionOrNull()
            assertTrue(failure is DomainConflictException && failure.code == "FRIEND_REQUEST_ALREADY_EXISTS")

            val startPatchLatch = CountDownLatch(1)
            val p1 = executor.submit(
                Callable {
                    startPatchLatch.await(5, TimeUnit.SECONDS)
                    runCatching {
                        updateMyProfileUseCase.execute(
                            UpdateMyProfileCommand(
                                playerId = playerA,
                                displayName = PatchValue.Present("Alpha One"),
                                expectedVersion = 1L,
                            ),
                        )
                    }
                },
            )
            val p2 = executor.submit(
                Callable {
                    startPatchLatch.await(5, TimeUnit.SECONDS)
                    runCatching {
                        updateMyProfileUseCase.execute(
                            UpdateMyProfileCommand(
                                playerId = playerA,
                                displayName = PatchValue.Present("Alpha Two"),
                                expectedVersion = 1L,
                            ),
                        )
                    }
                },
            )
            startPatchLatch.countDown()
            val patchOutcomes = listOf(p1.get(10, TimeUnit.SECONDS), p2.get(10, TimeUnit.SECONDS))
            assertEquals(1, patchOutcomes.count { it.isSuccess })
            assertTrue(patchOutcomes.single { it.isFailure }.exceptionOrNull() is ProfileVersionConflictException)
            assertEquals(2L, playerProfileRepository.findByPlayerId(playerA)!!.version)
        } finally {
            executor.shutdownNow()
        }
    }
}
