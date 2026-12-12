package it.uni.monstertamer.profile

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import it.uni.monstertamer.profile.application.command.SendFriendRequestCommand
import it.uni.monstertamer.profile.application.command.UpdateMyProfileCommand
import it.uni.monstertamer.profile.application.exception.ProfileVersionConflictException
import it.uni.monstertamer.profile.application.port.outbound.AvatarRepository
import it.uni.monstertamer.profile.application.port.outbound.FactionRepository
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
    lateinit var factionRepository: FactionRepository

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
    fun `flyway seeds active avatars and factions in player_profile schema`() {
        val avatars = avatarRepository.findAllActive()
        val factions = factionRepository.findAllActive()
        assertEquals(6, avatars.size)
        assertEquals(4, factions.size)
        assertEquals("tamer-ember", avatars.first().code)
        assertEquals("ember-order", factions.first().code)
    }

    @Test
    fun `postgresql constraints enforce profile invariants and foreign keys`() {
        val playerId = UUID.randomUUID()

        // Invalid display_name length rejected by chk_player_profiles_display_name_length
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

        // Unsynchronized normalized_display_name rejected by chk_player_profiles_display_name_sync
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

        // initialized=TRUE without initialized_at rejected by chk_player_profiles_initialized_at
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

        // Non-existent avatar FK rejected by fk_player_profiles_avatars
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

        // Verify rolled-back transactions left no row
        assertNull(playerProfileRepository.findByPlayerId(playerId))
    }

    @Test
    fun `game initialization partial unique index allows retry after FAILED and blocks duplicate active rows`() {
        val playerId = UUID.randomUUID()
        val now = Instant.parse("2026-12-12T10:00:00Z")
        val species1 = UUID.fromString("51111111-1111-4111-8111-000000000001")

        transactionRunner.inNewTransaction {
            playerProfileRepository.save(PlayerProfile.createNew(playerId, now))
            val failed = GameInitialization.start(
                id = UUID.randomUUID(),
                playerId = playerId,
                idempotencyKey = "key-failed-1",
                requestFingerprint = "1".repeat(64),
                starterSpeciesIds = listOf(species1),
                leaseUntil = now.plusSeconds(30),
                now = now,
            ).markFailed("UNKNOWN_SPECIES", "Bad species", now.plusSeconds(1))
            gameInitializationRepository.save(failed)
        }

        // A new active operation for the same player succeeds because previous row is FAILED
        val activeOpId = UUID.randomUUID()
        val starterOpId = UUID.randomUUID()
        val starterMonsterId = UUID.randomUUID()
        transactionRunner.inNewTransaction {
            val active = GameInitialization.start(
                id = activeOpId,
                playerId = playerId,
                idempotencyKey = "key-active-1",
                requestFingerprint = "2".repeat(64),
                starterSpeciesIds = listOf(species1),
                leaseUntil = now.plusSeconds(30),
                now = now.plusSeconds(5),
            ).recordStarterGranted(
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
            )
            gameInitializationRepository.save(active)
        }

        // Verify JSONB round-trip persistence
        val reloaded = gameInitializationRepository.findById(activeOpId)
        assertNotNull(reloaded)
        assertEquals(InitializationStatus.STARTER_GRANTED, reloaded!!.status)
        assertEquals(listOf(species1), reloaded.starterSpeciesIds)
        assertEquals(1, reloaded.grantedStarters.size)
        assertEquals(starterMonsterId, reloaded.grantedStarters.single().ownedMonsterId)

        // Second active row for the same player violates uq_game_initializations_player_active
        assertThrows(PersistenceException::class.java) {
            transactionRunner.inNewTransaction {
                val duplicateActive = GameInitialization.start(
                    id = UUID.randomUUID(),
                    playerId = playerId,
                    idempotencyKey = "key-active-2",
                    requestFingerprint = "3".repeat(64),
                    starterSpeciesIds = listOf(species1),
                    leaseUntil = now.plusSeconds(30),
                    now = now.plusSeconds(10),
                )
                gameInitializationRepository.save(duplicateActive)
            }
        }
    }

    @Test
    fun `friendship constraints enforce unsigned canonical UUID ordering and no self friendships in postgresql`() {
        // Specifically pair a '0...' UUID with an 'f...' UUID to prove Kotlin & PostgreSQL unsigned ordering agree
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

        // Direct SQL self-friendship violates chk_friendships_no_self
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

        // Direct SQL duplicate canonical pair violates uq_friendships_canonical_pair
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
    fun `display name search escapes LIKE wildcards and excludes caller`() {
        val caller = UUID.randomUUID()
        val literalUnderscore = UUID.randomUUID()
        val nonMatching = UUID.randomUUID()
        val now = Instant.parse("2026-12-12T10:00:00Z")
        val uniquePrefix = "wld${UUID.randomUUID().toString().take(6)}"

        transactionRunner.inNewTransaction {
            playerProfileRepository.save(
                PlayerProfile.createNew(caller, now)
                    .update(displayNamePatch = PatchValue.Present(DisplayName.parse("${uniquePrefix}_self")), now = now),
            )
            playerProfileRepository.save(
                PlayerProfile.createNew(literalUnderscore, now)
                    .update(displayNamePatch = PatchValue.Present(DisplayName.parse("${uniquePrefix}_hero")), now = now),
            )
            playerProfileRepository.save(
                PlayerProfile.createNew(nonMatching, now)
                    .update(displayNamePatch = PatchValue.Present(DisplayName.parse("${uniquePrefix}Xhero")), now = now),
            )
        }

        // Literal '_' must NOT match 'X', and caller must be excluded
        val underscoreResults = playerProfileRepository.searchByDisplayName("${uniquePrefix}_", caller, 20)
        assertEquals(listOf(literalUnderscore), underscoreResults.map { it.playerId })

        // Literal '%' must not match arbitrary players
        val percentResults = playerProfileRepository.searchByDisplayName("${uniquePrefix}%", caller, 20)
        assertTrue(percentResults.isEmpty())
    }

    @Test
    fun `concurrent opposite friend requests and concurrent profile updates serialize cleanly`() {
        val playerA = UUID.randomUUID()
        val playerB = UUID.randomUUID()
        val now = Instant.parse("2026-12-12T10:00:00Z")

        transactionRunner.inNewTransaction {
            playerProfileRepository.save(PlayerProfile.createNew(playerA, now))
            playerProfileRepository.save(PlayerProfile.createNew(playerB, now))
        }

        val executor = Executors.newFixedThreadPool(2)
        try {
            // 1. Simultaneous A->B and B->A friend requests: exactly one succeeds, one gets FRIEND_REQUEST_ALREADY_EXISTS
            val startFriendLatch = CountDownLatch(1)
            val f1 = executor.submit(
                Callable {
                    startFriendLatch.await(5, TimeUnit.SECONDS)
                    runCatching { sendFriendRequestUseCase.execute(SendFriendRequestCommand(playerA, playerB)) }
                },
            )
            val f2 = executor.submit(
                Callable {
                    startFriendLatch.await(5, TimeUnit.SECONDS)
                    runCatching { sendFriendRequestUseCase.execute(SendFriendRequestCommand(playerB, playerA)) }
                },
            )
            startFriendLatch.countDown()
            val friendOutcomes = listOf(f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS))
            assertEquals(1, friendOutcomes.count { it.isSuccess })
            val failure = friendOutcomes.single { it.isFailure }.exceptionOrNull()
            assertTrue(failure is DomainConflictException && failure.code == "FRIEND_REQUEST_ALREADY_EXISTS")

            // 2. Simultaneous PATCH updates against expectedVersion=0: exactly one wins, one gets PROFILE_VERSION_CONFLICT
            val startPatchLatch = CountDownLatch(1)
            val p1 = executor.submit(
                Callable {
                    startPatchLatch.await(5, TimeUnit.SECONDS)
                    runCatching {
                        updateMyProfileUseCase.execute(
                            UpdateMyProfileCommand(
                                playerId = playerA,
                                displayName = PatchValue.Present("Alpha One"),
                                expectedVersion = 0L,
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
                                expectedVersion = 0L,
                            ),
                        )
                    }
                },
            )
            startPatchLatch.countDown()
            val patchOutcomes = listOf(p1.get(10, TimeUnit.SECONDS), p2.get(10, TimeUnit.SECONDS))
            assertEquals(1, patchOutcomes.count { it.isSuccess })
            assertTrue(patchOutcomes.single { it.isFailure }.exceptionOrNull() is ProfileVersionConflictException)
            assertEquals(1L, playerProfileRepository.findByPlayerId(playerA)!!.version)
        } finally {
            executor.shutdownNow()
        }
    }
}
