package it.uni.monstertamer.profile.application.usecase

import it.uni.monstertamer.profile.application.command.AcceptFriendRequestCommand
import it.uni.monstertamer.profile.application.command.CancelFriendRequestCommand
import it.uni.monstertamer.profile.application.command.DeclineFriendRequestCommand
import it.uni.monstertamer.profile.application.command.InitializeGameCommand
import it.uni.monstertamer.profile.application.command.RemoveFriendCommand
import it.uni.monstertamer.profile.application.command.SendFriendRequestCommand
import it.uni.monstertamer.profile.application.command.UpdateMyProfileCommand
import it.uni.monstertamer.profile.application.exception.FriendshipNotFoundException
import it.uni.monstertamer.profile.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.profile.application.exception.OwnershipViolationException
import it.uni.monstertamer.profile.application.exception.PlayerProfileNotFoundException
import it.uni.monstertamer.profile.application.exception.ProfileVersionConflictException
import it.uni.monstertamer.profile.application.exception.UpstreamPermanentRejectionException
import it.uni.monstertamer.profile.application.exception.UpstreamServiceUnavailableException
import it.uni.monstertamer.profile.application.port.outbound.AvatarRepository
import it.uni.monstertamer.profile.application.port.outbound.ClockPort
import it.uni.monstertamer.profile.application.port.outbound.CollectionStarterGateway
import it.uni.monstertamer.profile.application.port.outbound.EconomyWalletGateway
import it.uni.monstertamer.profile.application.port.outbound.FactionRepository
import it.uni.monstertamer.profile.application.port.outbound.FriendshipRepository
import it.uni.monstertamer.profile.application.port.outbound.GameInitializationRepository
import it.uni.monstertamer.profile.application.port.outbound.PlayerLockPort
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileRepository
import it.uni.monstertamer.profile.application.port.outbound.ProfilePolicySettings
import it.uni.monstertamer.profile.application.port.outbound.StarterGrantReceipt
import it.uni.monstertamer.profile.application.port.outbound.WalletVerificationReceipt
import it.uni.monstertamer.profile.application.query.GetFriendshipQuery
import it.uni.monstertamer.profile.application.query.GetInitializationStatusQuery
import it.uni.monstertamer.profile.application.query.GetMyProfileQuery
import it.uni.monstertamer.profile.application.query.GetPlayerProfileQuery
import it.uni.monstertamer.profile.application.query.ListFriendsQuery
import it.uni.monstertamer.profile.application.query.SearchPlayersQuery
import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.exception.DomainRuleException
import it.uni.monstertamer.profile.domain.model.AvatarOption
import it.uni.monstertamer.profile.domain.model.CanonicalPlayerPair
import it.uni.monstertamer.profile.domain.model.ElementAffinity
import it.uni.monstertamer.profile.domain.model.FactionOption
import it.uni.monstertamer.profile.domain.model.Friendship
import it.uni.monstertamer.profile.domain.model.FriendshipStatus
import it.uni.monstertamer.profile.domain.model.GameInitialization
import it.uni.monstertamer.profile.domain.model.GrantedStarterSnapshot
import it.uni.monstertamer.profile.domain.model.InitializationStatus
import it.uni.monstertamer.profile.domain.model.PatchValue
import it.uni.monstertamer.profile.domain.model.PlayerProfile
import it.uni.monstertamer.profile.domain.model.RelationshipState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class ProfileAndFriendshipUseCasesTest {
    private val avatar1 = AvatarOption(
        id = UUID.fromString("61111111-1111-4111-8111-000000000001"),
        code = "tamer-ember",
        name = "Ember Tamer",
        imageKey = "avatars/tamer-ember",
        active = true,
        sortOrder = 1,
    )
    private val faction1 = FactionOption(
        id = UUID.fromString("62222222-2222-4222-8222-000000000001"),
        code = "ember-order",
        name = "Ember Order",
        description = "Fire guild",
        affinityElement = ElementAffinity.FIRE,
        active = true,
        sortOrder = 1,
    )
    private val faction2 = FactionOption(
        id = UUID.fromString("62222222-2222-4222-8222-000000000002"),
        code = "tide-guild",
        name = "Tide Guild",
        description = "Water guild",
        affinityElement = ElementAffinity.WATER,
        active = true,
        sortOrder = 2,
    )
    private val species1 = UUID.fromString("51111111-1111-4111-8111-000000000001")
    private val species2 = UUID.fromString("51111111-1111-4111-8111-000000000003")

    @Test
    fun `get profile is read-only enforces ownership and update validates references and versions`() {
        val harness = TestHarness()
        val playerA = UUID.randomUUID()
        val playerB = UUID.randomUUID()

        val initial = harness.getMyProfile.execute(GetMyProfileQuery(playerA))
        assertEquals(playerA, initial.playerId)
        assertFalse(initial.initialized)
        assertEquals("NOT_STARTED", initial.initializationStatus)
        assertNull(initial.displayName)
        assertTrue(harness.profiles.store.isEmpty(), "GET must never insert a row")

        assertThrows(OwnershipViolationException::class.java) {
            harness.getPlayerProfile.execute(GetPlayerProfileQuery(playerA, playerB))
        }

        // Unknown avatar rejected before any persistence write
        val invalidAvatar = assertThrows(DomainRuleException::class.java) {
            harness.updateMyProfile.execute(
                UpdateMyProfileCommand(playerId = playerA, avatarId = PatchValue.Present(UUID.randomUUID().toString())),
            )
        }
        assertEquals("INVALID_AVATAR", invalidAvatar.code)
        assertTrue(harness.profiles.store.isEmpty())

        // Valid update with expectedVersion=0 succeeds and bumps to 1
        val saved = harness.updateMyProfile.execute(
            UpdateMyProfileCommand(
                playerId = playerA,
                displayName = PatchValue.Present("Brock Harrison"),
                avatarId = PatchValue.Present(avatar1.id.toString()),
                factionId = PatchValue.Present(faction1.id.toString()),
                timezone = PatchValue.Present("Europe/Rome"),
                expectedVersion = 0L,
            ),
        )
        assertEquals("Brock Harrison", saved.displayName)
        assertEquals(avatar1.id, saved.avatar?.id)
        assertEquals(faction1.id, saved.faction?.id)
        assertEquals(1L, saved.version)

        // Stale expectedVersion returns conflict
        assertThrows(ProfileVersionConflictException::class.java) {
            harness.updateMyProfile.execute(
                UpdateMyProfileCommand(
                    playerId = playerA,
                    displayName = PatchValue.Present("Stale Name"),
                    expectedVersion = 0L,
                ),
            )
        }

        // Changing faction is rejected
        val factionErr = assertThrows(DomainConflictException::class.java) {
            harness.updateMyProfile.execute(
                UpdateMyProfileCommand(
                    playerId = playerA,
                    factionId = PatchValue.Present(faction2.id.toString()),
                ),
            )
        }
        assertEquals("FACTION_ALREADY_SELECTED", factionErr.code)
    }

    @Test
    fun `initialization recovers forward across Collection and Economy failures and enforces idempotency`() {
        val harness = TestHarness()
        val playerId = UUID.randomUUID()

        // 1. Collection fails transiently -> stays PENDING, retry uses SAME operationId
        harness.collection.failNextUnavailable = 1
        val cmd = InitializeGameCommand(
            playerId = playerId,
            idempotencyKey = "init-key-1",
            starterSpeciesIds = listOf(species1),
            displayName = "Ash",
            avatarId = avatar1.id,
            factionId = faction1.id,
        )
        val firstErr = assertThrows(UpstreamServiceUnavailableException::class.java) {
            harness.initializeGame.execute(cmd)
        }
        assertEquals("COLLECTION_UNAVAILABLE", firstErr.code)
        val afterFirstFail = harness.getInitStatus.execute(GetInitializationStatusQuery(playerId))
        assertEquals("PENDING", afterFirstFail.status)
        assertEquals(1, afterFirstFail.attemptCount)
        assertFalse(afterFirstFail.initialized)
        val persistedOpId = requireNotNull(afterFirstFail.operationId)

        // 2. Retry succeeds at Collection, then Economy fails transiently -> stays STARTER_GRANTED
        harness.economy.failNextUnavailable = 1
        val secondErr = assertThrows(UpstreamServiceUnavailableException::class.java) {
            harness.initializeGame.execute(cmd)
        }
        assertEquals("ECONOMY_UNAVAILABLE", secondErr.code)
        val afterEconomyFail = harness.getInitStatus.execute(GetInitializationStatusQuery(playerId))
        assertEquals("STARTER_GRANTED", afterEconomyFail.status)
        assertEquals(persistedOpId, afterEconomyFail.operationId)
        assertEquals(1, afterEconomyFail.grantedStarters.size)
        assertEquals(listOf(persistedOpId, persistedOpId), harness.collection.recordedOperationIds)

        // 3. Final retry SKIPS Collection completely and completes via Economy
        val completed = harness.initializeGame.execute(cmd)
        assertEquals(InitializationStatus.COMPLETED, completed.status)
        assertEquals(persistedOpId, completed.operationId)
        assertFalse(completed.replayed)
        assertTrue(completed.profile.initialized)
        assertEquals(0L, completed.walletBalanceCoins)
        assertEquals(2, harness.collection.recordedOperationIds.size, "Collection must NOT be called again after STARTER_GRANTED")
        assertEquals(2, harness.economy.calls)

        // 4. Exact idempotent replay makes zero upstream calls
        val replay = harness.initializeGame.execute(cmd)
        assertTrue(replay.replayed)
        assertEquals(completed.operationId, replay.operationId)
        assertEquals(2, harness.collection.recordedOperationIds.size)
        assertEquals(2, harness.economy.calls)

        // 5. Reusing same key with different payload -> 409 IDEMPOTENCY_KEY_REUSED
        assertThrows(IdempotencyKeyReusedException::class.java) {
            harness.initializeGame.execute(cmd.copy(starterSpeciesIds = listOf(species2)))
        }

        // 6. New key after completion -> 409 GAME_ALREADY_INITIALIZED
        val alreadyInit = assertThrows(DomainConflictException::class.java) {
            harness.initializeGame.execute(cmd.copy(idempotencyKey = "init-key-2"))
        }
        assertEquals("GAME_ALREADY_INITIALIZED", alreadyInit.code)
    }

    @Test
    fun `permanent Collection rejection marks initialization FAILED and allows retry with new key`() {
        val harness = TestHarness()
        val playerId = UUID.randomUUID()
        val badSpecies = UUID.randomUUID()

        harness.collection.permanentFailureForSpecies.add(badSpecies)
        val badCmd = InitializeGameCommand(
            playerId = playerId,
            idempotencyKey = "bad-init",
            starterSpeciesIds = listOf(badSpecies),
        )
        val rejected = assertThrows(UpstreamPermanentRejectionException::class.java) {
            harness.initializeGame.execute(badCmd)
        }
        assertEquals(422, rejected.statusCode)
        assertEquals("UNKNOWN_SPECIES", rejected.code)
        assertEquals("FAILED", harness.getInitStatus.execute(GetInitializationStatusQuery(playerId)).status)

        // Repeating the same failed key replays the failure without calling Collection again
        val callsBeforeReplay = harness.collection.recordedOperationIds.size
        assertThrows(UpstreamPermanentRejectionException::class.java) {
            harness.initializeGame.execute(badCmd)
        }
        assertEquals(callsBeforeReplay, harness.collection.recordedOperationIds.size)

        // Submitting a new key with a valid species succeeds
        val recovered = harness.initializeGame.execute(
            InitializeGameCommand(
                playerId = playerId,
                idempotencyKey = "good-init",
                starterSpeciesIds = listOf(species1),
            ),
        )
        assertEquals(InitializationStatus.COMPLETED, recovered.status)
        assertTrue(recovered.profile.initialized)
    }

    @Test
    fun `friendship use cases satisfy all US-28 lifecycle and authorization rules`() {
        val harness = TestHarness()
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val charlie = UUID.randomUUID()

        harness.updateMyProfile.execute(UpdateMyProfileCommand(alice, displayName = PatchValue.Present("Alice Tamer")))
        harness.updateMyProfile.execute(UpdateMyProfileCommand(bob, displayName = PatchValue.Present("Bob Trainer")))
        harness.updateMyProfile.execute(UpdateMyProfileCommand(charlie, displayName = PatchValue.Present("Charlie Ace")))

        // Search excludes caller and shows NONE relationship initially
        val search = harness.searchPlayers.execute(SearchPlayersQuery(alice, "bob", 10))
        assertEquals(1, search.totalCount)
        assertEquals(bob, search.players.single().player.playerId)
        assertEquals(RelationshipState.NONE, search.players.single().relationshipStatus)

        // Non-existent target rejected with 404
        assertThrows(PlayerProfileNotFoundException::class.java) {
            harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, UUID.randomUUID()))
        }

        // Alice sends request to Bob
        val req1 = harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, bob))
        assertEquals(FriendshipStatus.PENDING, req1.status)

        // Duplicate same-direction and reverse-direction requests rejected
        assertThrows(DomainConflictException::class.java) {
            harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, bob))
        }
        assertThrows(DomainConflictException::class.java) {
            harness.sendFriendRequest.execute(SendFriendRequestCommand(bob, alice))
        }

        // Charlie cannot inspect, accept, decline, or cancel Alice<->Bob request
        assertThrows(OwnershipViolationException::class.java) {
            harness.getFriendship.execute(GetFriendshipQuery(charlie, req1.friendshipId))
        }
        assertThrows(OwnershipViolationException::class.java) {
            harness.acceptFriendRequest.execute(AcceptFriendRequestCommand(charlie, req1.friendshipId))
        }
        assertThrows(OwnershipViolationException::class.java) {
            harness.declineFriendRequest.execute(DeclineFriendRequestCommand(alice, req1.friendshipId))
        }
        assertThrows(OwnershipViolationException::class.java) {
            harness.cancelFriendRequest.execute(CancelFriendRequestCommand(bob, req1.friendshipId))
        }

        // Overview separates sent/received/friends
        val aliceOverview = harness.listFriends.execute(ListFriendsQuery(alice))
        assertEquals(1, aliceOverview.sentRequests.size)
        assertTrue(aliceOverview.receivedRequests.isEmpty())
        assertTrue(aliceOverview.friends.isEmpty())

        val bobOverview = harness.listFriends.execute(ListFriendsQuery(bob))
        assertEquals(1, bobOverview.receivedRequests.size)
        assertTrue(bobOverview.sentRequests.isEmpty())

        // Bob declines -> request deleted -> Alice can re-send later
        harness.declineFriendRequest.execute(DeclineFriendRequestCommand(bob, req1.friendshipId))
        assertThrows(FriendshipNotFoundException::class.java) {
            harness.getFriendship.execute(GetFriendshipQuery(alice, req1.friendshipId))
        }

        val req2 = harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, bob))
        harness.cancelFriendRequest.execute(CancelFriendRequestCommand(alice, req2.friendshipId))

        // Third request accepted by Bob
        val req3 = harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, bob))
        val accepted = harness.acceptFriendRequest.execute(AcceptFriendRequestCommand(bob, req3.friendshipId))
        assertEquals(FriendshipStatus.ACCEPTED, accepted.status)

        // Both see each other in friends list; search shows FRIENDS
        assertEquals(1, harness.listFriends.execute(ListFriendsQuery(alice)).friends.size)
        assertEquals(1, harness.listFriends.execute(ListFriendsQuery(bob)).friends.size)
        assertEquals(
            RelationshipState.FRIENDS,
            harness.searchPlayers.execute(SearchPlayersQuery(alice, "bob", 10)).players.single().relationshipStatus,
        )

        // Sending again while already friends returns ALREADY_FRIENDS
        val alreadyFriends = assertThrows(DomainConflictException::class.java) {
            harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, bob))
        }
        assertEquals("ALREADY_FRIENDS", alreadyFriends.code)

        // Remove friend clears both views
        harness.removeFriend.execute(RemoveFriendCommand(alice, bob))
        assertTrue(harness.listFriends.execute(ListFriendsQuery(alice)).friends.isEmpty())
        assertTrue(harness.listFriends.execute(ListFriendsQuery(bob)).friends.isEmpty())
    }

    private inner class TestHarness {
        var now: Instant = Instant.parse("2026-12-12T12:00:00Z")
        val clock = object : ClockPort {
            override fun now(): Instant = now
        }
        val avatars = object : AvatarRepository {
            private val items = mapOf(avatar1.id to avatar1)
            override fun findAllActive(): List<AvatarOption> = items.values.toList()
            override fun findActiveById(id: UUID): AvatarOption? = items[id]
            override fun findByIds(ids: Set<UUID>): Map<UUID, AvatarOption> = items.filterKeys { it in ids }
        }
        val factions = object : FactionRepository {
            private val items = mapOf(faction1.id to faction1, faction2.id to faction2)
            override fun findAllActive(): List<FactionOption> = items.values.toList()
            override fun findActiveById(id: UUID): FactionOption? = items[id]
            override fun findByIds(ids: Set<UUID>): Map<UUID, FactionOption> = items.filterKeys { it in ids }
        }
        val profiles = FakeProfileRepository()
        val initializations = FakeInitializationRepository()
        val friendships = FakeFriendshipRepository()
        val locks = object : PlayerLockPort {
            override fun acquirePlayerLock(playerId: UUID) {
                // No-op in single-threaded unit tests
            }

            override fun acquirePairLock(pair: CanonicalPlayerPair) {
                // No-op in single-threaded unit tests
            }
        }
        val collection = FakeCollectionGateway()
        val economy = FakeEconomyGateway()
        val policy = object : ProfilePolicySettings {
            override fun maxStarterCount(): Int = 1
            override fun initializationLeaseDuration(): Duration = Duration.ofSeconds(30)
            override fun defaultSearchLimit(): Int = 20
            override fun maxSearchLimit(): Int = 50
        }
        val assembler = ProfileViewAssembler(avatars, factions)
        val txRunner = TransactionRunner()

        val getMyProfile = GetMyProfileUseCase(profiles, initializations, assembler)
        val getPlayerProfile = GetPlayerProfileUseCase(getMyProfile)
        val updateMyProfile = UpdateMyProfileUseCase(profiles, avatars, factions, initializations, locks, clock, assembler)
        val getInitStatus = GetInitializationStatusUseCase(profiles, initializations)
        val initializeGame = InitializeGameUseCase(
            profiles, avatars, factions, initializations, locks, collection, economy, policy, txRunner, clock, assembler,
        )
        val searchPlayers = SearchPlayersUseCase(profiles, friendships, policy, assembler)
        val listFriends = ListFriendsUseCase(friendships, profiles, assembler)
        val getFriendship = GetFriendshipUseCase(friendships, profiles, assembler)
        val sendFriendRequest = SendFriendRequestUseCase(profiles, friendships, locks, clock, assembler)
        val acceptFriendRequest = AcceptFriendRequestUseCase(friendships, profiles, locks, clock, assembler)
        val declineFriendRequest = DeclineFriendRequestUseCase(friendships, locks)
        val cancelFriendRequest = CancelFriendRequestUseCase(friendships, locks)
        val removeFriend = RemoveFriendUseCase(friendships, locks)
    }

    private class FakeProfileRepository : PlayerProfileRepository {
        val store = linkedMapOf<UUID, PlayerProfile>()
        override fun findByPlayerId(playerId: UUID): PlayerProfile? = store[playerId]
        override fun findByPlayerIdForUpdate(playerId: UUID): PlayerProfile? = store[playerId]
        override fun findAllByPlayerIds(playerIds: Set<UUID>): Map<UUID, PlayerProfile> =
            store.filterKeys { it in playerIds }
        override fun save(profile: PlayerProfile): PlayerProfile {
            store[profile.playerId] = profile
            return profile
        }
        override fun searchByDisplayName(
            normalizedQuery: String,
            excludePlayerId: UUID,
            limit: Int,
        ): List<PlayerProfile> = store.values
            .filter { it.playerId != excludePlayerId && it.displayName?.normalized?.contains(normalizedQuery) == true }
            .take(limit)
    }

    private class FakeInitializationRepository : GameInitializationRepository {
        val store = linkedMapOf<UUID, GameInitialization>()
        override fun findById(id: UUID): GameInitialization? = store[id]
        override fun findByPlayerIdAndIdempotencyKey(playerId: UUID, idempotencyKey: String): GameInitialization? =
            store.values.firstOrNull { it.playerId == playerId && it.idempotencyKey == idempotencyKey }
        override fun findActiveOrCompletedByPlayerId(playerId: UUID): GameInitialization? =
            store.values.lastOrNull { it.playerId == playerId && it.status != InitializationStatus.FAILED }
        override fun findLatestByPlayerId(playerId: UUID): GameInitialization? =
            store.values.lastOrNull { it.playerId == playerId }
        override fun save(initialization: GameInitialization): GameInitialization {
            store[initialization.id] = initialization
            return initialization
        }
    }

    private class FakeFriendshipRepository : FriendshipRepository {
        val store = linkedMapOf<UUID, Friendship>()
        override fun findById(id: UUID): Friendship? = store[id]
        override fun findByPair(pair: CanonicalPlayerPair): Friendship? =
            store.values.firstOrNull { it.pair == pair }
        override fun findAllForPlayer(playerId: UUID): List<Friendship> =
            store.values.filter { it.involves(playerId) }
        override fun findAllBetweenPlayerAndTargets(playerId: UUID, targetIds: Set<UUID>): List<Friendship> =
            store.values.filter { it.involves(playerId) && it.otherPlayer(playerId) in targetIds }
        override fun save(friendship: Friendship): Friendship {
            store[friendship.id] = friendship
            return friendship
        }
        override fun delete(id: UUID) {
            store.remove(id)
        }
    }

    private class FakeCollectionGateway : CollectionStarterGateway {
        val recordedOperationIds = mutableListOf<UUID>()
        var failNextUnavailable = 0
        val permanentFailureForSpecies = mutableSetOf<UUID>()

        override fun grantStarters(
            operationId: UUID,
            playerId: UUID,
            speciesIds: List<UUID>,
        ): StarterGrantReceipt {
            recordedOperationIds.add(operationId)
            if (failNextUnavailable > 0) {
                failNextUnavailable--
                throw UpstreamServiceUnavailableException("COLLECTION_UNAVAILABLE", "Transient failure")
            }
            val bad = speciesIds.firstOrNull { it in permanentFailureForSpecies }
            if (bad != null) {
                throw UpstreamPermanentRejectionException(422, "UNKNOWN_SPECIES", "Unknown species $bad")
            }
            return StarterGrantReceipt(
                operationId = UUID.randomUUID(),
                starters = speciesIds.map { sid ->
                    GrantedStarterSnapshot(
                        ownedMonsterId = UUID.randomUUID(),
                        speciesId = sid,
                        speciesCode = "pyrokit",
                        speciesName = "Pyrokit",
                        elementType = "FIRE",
                        level = 1,
                        currentHp = 95,
                        maxHp = 95,
                    )
                },
            )
        }
    }

    private class FakeEconomyGateway : EconomyWalletGateway {
        var calls = 0
        var failNextUnavailable = 0
        var balance = 0L

        override fun verifyWallet(playerId: UUID): WalletVerificationReceipt {
            calls++
            if (failNextUnavailable > 0) {
                failNextUnavailable--
                throw UpstreamServiceUnavailableException("ECONOMY_UNAVAILABLE", "Transient economy error")
            }
            return WalletVerificationReceipt(balance)
        }
    }
}
