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
import it.uni.monstertamer.profile.application.port.outbound.FriendshipRepository
import it.uni.monstertamer.profile.application.port.outbound.GameInitializationRepository
import it.uni.monstertamer.profile.application.port.outbound.PlayerLockPort
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileRepository
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileSearchPage
import it.uni.monstertamer.profile.application.port.outbound.ProfilePolicySettings
import it.uni.monstertamer.profile.application.port.outbound.StarterGrantReceipt
import it.uni.monstertamer.profile.application.port.outbound.WalletInitializationReceipt
import it.uni.monstertamer.profile.application.query.GetFriendshipQuery
import it.uni.monstertamer.profile.application.query.GetInitializationStatusQuery
import it.uni.monstertamer.profile.application.query.GetMyProfileQuery
import it.uni.monstertamer.profile.application.query.ListFriendsQuery
import it.uni.monstertamer.profile.application.query.SearchPlayersQuery
import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.exception.DomainRuleException
import it.uni.monstertamer.profile.domain.model.AvatarOption
import it.uni.monstertamer.profile.domain.model.CanonicalPlayerPair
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
import org.junit.jupiter.api.Assertions.assertNotNull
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
        code = "moon-traveler",
        name = "Moon Traveler",
        imageKey = "avatars/moon-traveler.png",
        active = true,
        sortOrder = 1,
    )
    private val avatar2 = AvatarOption(
        id = UUID.fromString("61111111-1111-4111-8111-000000000002"),
        code = "mushroom-scout",
        name = "Mushroom Scout",
        imageKey = "avatars/mushroom-scout.png",
        active = true,
        sortOrder = 2,
    )
    private val species1 = UUID.fromString("51111111-1111-4111-8111-000000000001")
    private val species2 = UUID.fromString("51111111-1111-4111-8111-000000000003")

    @Test
    fun `get profile is read-only and update validates references and versions`() {
        val harness = TestHarness()
        val playerA = UUID.randomUUID()

        val initial = harness.getMyProfile.execute(GetMyProfileQuery(playerA, "brock_user"))
        assertEquals(playerA, initial.playerId)
        assertEquals("brock_user", initial.username)
        assertFalse(initial.initialized)
        assertEquals("NOT_STARTED", initial.initializationStatus)
        assertNull(initial.displayName)
        assertTrue(harness.profiles.store.isEmpty(), "GET must never insert a row")

        val invalidAvatar = assertThrows(DomainRuleException::class.java) {
            harness.updateMyProfile.execute(
                UpdateMyProfileCommand(playerId = playerA, avatarId = PatchValue.Present(UUID.randomUUID().toString())),
            )
        }
        assertEquals("INVALID_AVATAR", invalidAvatar.code)
        assertTrue(harness.profiles.store.isEmpty())

        val saved = harness.updateMyProfile.execute(
            UpdateMyProfileCommand(
                playerId = playerA,
                displayName = PatchValue.Present("Brock Harrison"),
                avatarId = PatchValue.Present(avatar1.id.toString()),
                timezone = PatchValue.Present("Europe/Rome"),
                expectedVersion = 0L,
            ),
        )
        assertEquals("Brock Harrison", saved.displayName)
        assertEquals(avatar1.id, saved.avatar?.id)
        assertEquals(1L, saved.version)

        assertThrows(ProfileVersionConflictException::class.java) {
            harness.updateMyProfile.execute(
                UpdateMyProfileCommand(
                    playerId = playerA,
                    displayName = PatchValue.Present("Stale Name"),
                    expectedVersion = 0L,
                ),
            )
        }
    }

    @Test
    fun `initialization recovers forward across Collection and Economy failures and applies profile atomically on completion`() {
        val harness = TestHarness()
        val playerId = UUID.randomUUID()

        // 1. Collection fails transiently -> stays PENDING, profile fields NOT applied yet
        harness.collection.failNextUnavailable = 1
        val cmd = InitializeGameCommand(
            playerId = playerId,
            idempotencyKey = "init-key-1",
            starterSpeciesIds = listOf(species1),
            displayName = "Ash",
            avatarId = avatar1.id,
            timezone = "Europe/Rome",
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

        val midProfile = harness.getMyProfile.execute(GetMyProfileQuery(playerId))
        assertNull(midProfile.displayName)
        assertNull(midProfile.avatar)
        assertEquals("UTC", midProfile.timezone)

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

        // 3. Final retry SKIPS Collection completely, calls Economy with same operationId, and applies profile atomically
        val completed = harness.initializeGame.execute(cmd)
        assertEquals(InitializationStatus.COMPLETED, completed.status)
        assertEquals(persistedOpId, completed.operationId)
        assertFalse(completed.replayed)
        assertTrue(completed.profile.initialized)
        assertEquals("Ash", completed.profile.displayName)
        assertEquals(avatar1.id, completed.profile.avatar?.id)
        assertEquals("Europe/Rome", completed.profile.timezone)
        assertNotNull(completed.walletOperationId)
        assertEquals(0L, completed.walletBalanceCoins)
        assertEquals(2, harness.collection.recordedOperationIds.size)
        assertEquals(listOf(persistedOpId, persistedOpId), harness.economy.recordedOperationIds)

        // 4. Exact idempotent replay makes zero upstream calls
        val replay = harness.initializeGame.execute(cmd)
        assertTrue(replay.replayed)
        assertEquals(completed.operationId, replay.operationId)
        assertEquals(2, harness.collection.recordedOperationIds.size)
        assertEquals(2, harness.economy.recordedOperationIds.size)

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
    fun `permanent Collection rejection leaves profile untouched so retry can choose different profile options`() {
        val harness = TestHarness()
        val playerId = UUID.randomUUID()
        val badSpecies = UUID.randomUUID()

        harness.collection.permanentFailureForSpecies.add(badSpecies)
        val badCmd = InitializeGameCommand(
            playerId = playerId,
            idempotencyKey = "bad-init",
            starterSpeciesIds = listOf(badSpecies),
            displayName = "Rejected Name",
            avatarId = avatar1.id,
            timezone = "Europe/Rome",
        )
        val rejected = assertThrows(UpstreamPermanentRejectionException::class.java) {
            harness.initializeGame.execute(badCmd)
        }
        assertEquals(422, rejected.statusCode)
        assertEquals("UNKNOWN_SPECIES", rejected.code)
        assertEquals("FAILED", harness.getInitStatus.execute(GetInitializationStatusQuery(playerId)).status)

        // Profile must remain completely unchanged (no displayName/avatar/timezone leak)
        val profileAfterFailure = harness.getMyProfile.execute(GetMyProfileQuery(playerId))
        assertFalse(profileAfterFailure.initialized)
        assertNull(profileAfterFailure.displayName)
        assertNull(profileAfterFailure.avatar)
        assertEquals("UTC", profileAfterFailure.timezone)

        // Repeating the same failed key replays the failure without calling Collection again
        val callsBeforeReplay = harness.collection.recordedOperationIds.size
        assertThrows(UpstreamPermanentRejectionException::class.java) {
            harness.initializeGame.execute(badCmd)
        }
        assertEquals(callsBeforeReplay, harness.collection.recordedOperationIds.size)

        // Submitting a new key with a valid species AND a different avatar succeeds
        val recovered = harness.initializeGame.execute(
            InitializeGameCommand(
                playerId = playerId,
                idempotencyKey = "good-init",
                starterSpeciesIds = listOf(species1),
                displayName = "Chosen Name",
                avatarId = avatar2.id,
            ),
        )
        assertEquals(InitializationStatus.COMPLETED, recovered.status)
        assertTrue(recovered.profile.initialized)
        assertEquals("Chosen Name", recovered.profile.displayName)
        assertEquals(avatar2.id, recovered.profile.avatar?.id)
    }

    @Test
    fun `stale attempt waking up after expired lease replays completion and never wipes newer active lease`() {
        val harness = TestHarness()
        val playerA = UUID.randomUUID()
        val cmdA = InitializeGameCommand(
            playerId = playerA,
            idempotencyKey = "lease-race-complete",
            starterSpeciesIds = listOf(species1),
            displayName = "Racer A",
            avatarId = avatar1.id,
        )

        // Scenario 1: Attempt 1 stalls >30s inside Collection; Attempt 2 reclaims expired lease and COMPLETES.
        // When Attempt 1 wakes up, it observes COMPLETED and returns a clean replay (never 409 INITIALIZATION_STATE_CONFLICT).
        var attempt2Result: it.uni.monstertamer.profile.application.result.InitializeGameResult? = null
        harness.collection.onFirstCall = {
            harness.now = harness.now.plusSeconds(35)
            attempt2Result = harness.initializeGame.execute(cmdA)
        }

        val attempt1Result = harness.initializeGame.execute(cmdA)
        assertNotNull(attempt2Result)
        assertEquals(InitializationStatus.COMPLETED, attempt2Result!!.status)
        assertEquals(InitializationStatus.COMPLETED, attempt1Result.status)
        assertEquals(attempt2Result!!.operationId, attempt1Result.operationId)
        assertTrue(attempt1Result.replayed)
        assertEquals("Racer A", attempt1Result.profile.displayName)
        assertEquals(avatar1.id, attempt1Result.profile.avatar?.id)

        // Scenario 2: Attempt 1 stalls >30s and fails transiently while Attempt 2 currently holds an active lease.
        // Attempt 1 MUST NOT wipe Attempt 2's active leaseToken / leaseUntil.
        val playerB = UUID.randomUUID()
        val cmdB = InitializeGameCommand(
            playerId = playerB,
            idempotencyKey = "lease-race-active",
            starterSpeciesIds = listOf(species1),
        )
        var capturedNewLeaseToken: UUID? = null
        harness.collection.onFirstCall = {
            harness.now = harness.now.plusSeconds(35)
            val op = harness.initializations.findLatestByPlayerId(playerB)!!
            val newerToken = UUID.randomUUID()
            capturedNewLeaseToken = newerToken
            val reclaimed = op.claimLease(newerToken, harness.now.plusSeconds(30), harness.now)
            harness.initializations.save(reclaimed)
            throw UpstreamServiceUnavailableException("COLLECTION_UNAVAILABLE", "Stale attempt timed out")
        }

        assertThrows(UpstreamServiceUnavailableException::class.java) {
            harness.initializeGame.execute(cmdB)
        }
        val afterStaleFail = harness.initializations.findLatestByPlayerId(playerB)!!
        assertEquals(capturedNewLeaseToken, afterStaleFail.leaseToken, "Stale attempt must not clear newer leaseToken")
        assertTrue(afterStaleFail.isLeaseActive(harness.now), "Stale attempt must not clear newer leaseUntil")
        assertEquals(0, afterStaleFail.attemptCount, "Stale attempt must not increment attemptCount of newer owner")
    }

    @Test
    fun `scheduled recovery runner finishes abandoned operations and stops after max attempts`() {
        val harness = TestHarness(maxRecoveryAttempts = 2)
        val playerA = UUID.randomUUID()

        // Leave an operation in PENDING after transient failure
        harness.collection.failNextUnavailable = 1
        assertThrows(UpstreamServiceUnavailableException::class.java) {
            harness.initializeGame.execute(
                InitializeGameCommand(
                    playerId = playerA,
                    idempotencyKey = "bg-recover-1",
                    starterSpeciesIds = listOf(species1),
                    displayName = "Recovered Tamer",
                    avatarId = avatar1.id,
                ),
            )
        }
        val pending = harness.initializations.findLatestByPlayerId(playerA)!!
        assertEquals(InitializationStatus.PENDING, pending.status)
        assertNotNull(pending.nextAttemptAt)

        // Before backoff elapses, recovery runner claims nothing
        assertEquals(0, harness.recoverInitializations.recoverBatch())

        // Advance clock past backoff -> recovery runner finishes starter + wallet + deferred profile without user JWT
        harness.now = pending.nextAttemptAt!!.plusSeconds(1)
        assertEquals(1, harness.recoverInitializations.recoverBatch())

        val recoveredProfile = harness.getMyProfile.execute(GetMyProfileQuery(playerA))
        assertTrue(recoveredProfile.initialized)
        assertEquals("Recovered Tamer", recoveredProfile.displayName)
        assertEquals(avatar1.id, recoveredProfile.avatar?.id)

        // Operation that repeatedly fails transiently exhausts maxAttempts and clears nextAttemptAt without marking FAILED
        val playerB = UUID.randomUUID()
        harness.collection.failNextUnavailable = 5
        assertThrows(UpstreamServiceUnavailableException::class.java) {
            harness.initializeGame.execute(
                InitializeGameCommand(
                    playerId = playerB,
                    idempotencyKey = "bg-exhaust-1",
                    starterSpeciesIds = listOf(species1),
                ),
            )
        }
        val afterAttempt1 = harness.initializations.findLatestByPlayerId(playerB)!!
        assertEquals(1, afterAttempt1.attemptCount)
        assertNotNull(afterAttempt1.nextAttemptAt)

        harness.now = afterAttempt1.nextAttemptAt!!.plusSeconds(1)
        assertEquals(1, harness.recoverInitializations.recoverBatch())

        val exhausted = harness.initializations.findLatestByPlayerId(playerB)!!
        assertEquals(InitializationStatus.PENDING, exhausted.status)
        assertEquals(2, exhausted.attemptCount)
        assertNull(exhausted.nextAttemptAt)
        assertEquals(0, harness.recoverInitializations.recoverBatch())
    }

    @Test
    fun `friendship use cases search initialized projected usernames report real totalCount omit uninitialized players and accept idempotently`() {
        val harness = TestHarness()
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val charlie = UUID.randomUUID()
        val patchedOnly = UUID.randomUUID()
        val neverTouched = UUID.randomUUID()
        val extra1 = UUID.randomUUID()
        val extra2 = UUID.randomUUID()

        // Only players who completed first-time initialization (initialized=true) become discoverable and invitable
        harness.initializeGame.execute(
            InitializeGameCommand(
                playerId = alice,
                username = "Tamer_Alice",
                idempotencyKey = "init-alice",
                starterSpeciesIds = listOf(species1),
                displayName = "Alice Tamer",
            ),
        )
        harness.initializeGame.execute(
            InitializeGameCommand(
                playerId = bob,
                username = "tamer_bob",
                idempotencyKey = "init-bob",
                starterSpeciesIds = listOf(species1),
                displayName = "Bob Trainer",
            ),
        )
        harness.initializeGame.execute(
            InitializeGameCommand(
                playerId = charlie,
                username = "tamer_charlie",
                idempotencyKey = "init-charlie",
                starterSpeciesIds = listOf(species1),
                displayName = "Charlie",
            ),
        )
        harness.initializeGame.execute(
            InitializeGameCommand(
                playerId = extra1,
                username = "tamer_extra1",
                idempotencyKey = "init-extra1",
                starterSpeciesIds = listOf(species1),
            ),
        )
        harness.initializeGame.execute(
            InitializeGameCommand(
                playerId = extra2,
                username = "tamer_extra2",
                idempotencyKey = "init-extra2",
                starterSpeciesIds = listOf(species1),
            ),
        )
        // A player who only patched profile preferences without completing initialization stays hidden from search
        harness.updateMyProfile.execute(
            UpdateMyProfileCommand(
                playerId = patchedOnly,
                username = "tamer_patched",
                displayName = PatchValue.Present("Patched Uninit"),
            ),
        )

        // Search with limit=2 across 4 initialized other matching profiles returns 2 items AND exact totalCount=4
        // (omitting caller alice, uninitialized patchedOnly, and neverTouched)
        val pagedSearch = harness.searchPlayers.execute(SearchPlayersQuery(alice, "tamer_", limit = 2))
        assertEquals(2, pagedSearch.players.size)
        assertEquals(4L, pagedSearch.totalCount)

        // Uninitialized players (whether patched-only or never-touched) are neither searchable nor invitable
        val patchedSearch = harness.searchPlayers.execute(SearchPlayersQuery(alice, "tamer_patched", limit = 10))
        assertEquals(0L, patchedSearch.totalCount)
        assertTrue(patchedSearch.players.isEmpty())
        assertThrows(PlayerProfileNotFoundException::class.java) {
            harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, "Tamer_Alice", patchedOnly))
        }

        val neverTouchedSearch = harness.searchPlayers.execute(SearchPlayersQuery(alice, "nevertouched", limit = 10))
        assertEquals(0L, neverTouchedSearch.totalCount)
        assertThrows(PlayerProfileNotFoundException::class.java) {
            harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, "Tamer_Alice", neverTouched))
        }

        // Uninitialized senders (never-touched or patched-only) are rejected with PLAYER_NOT_INITIALIZED without creating profile rows
        val uninitNeverTouchedError = assertThrows(DomainRuleException::class.java) {
            harness.sendFriendRequest.execute(SendFriendRequestCommand(neverTouched, "never_touched", alice))
        }
        assertEquals("PLAYER_NOT_INITIALIZED", uninitNeverTouchedError.code)
        assertNull(harness.profiles.store[neverTouched], "Rejected friend request must not create an uninitialized profile row")

        val uninitPatchedError = assertThrows(DomainRuleException::class.java) {
            harness.sendFriendRequest.execute(SendFriendRequestCommand(patchedOnly, "tamer_patched", alice))
        }
        assertEquals("PLAYER_NOT_INITIALIZED", uninitPatchedError.code)

        // Alice sends request to Bob
        val req1 = harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, "Tamer_Alice", bob))
        assertEquals(FriendshipStatus.PENDING, req1.status)
        assertEquals("tamer_bob", req1.otherPlayer.username)

        // Duplicate same-direction and reverse-direction requests rejected
        assertThrows(DomainConflictException::class.java) {
            harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, "Tamer_Alice", bob))
        }
        assertThrows(DomainConflictException::class.java) {
            harness.sendFriendRequest.execute(SendFriendRequestCommand(bob, "tamer_bob", alice))
        }

        // Charlie cannot inspect, accept, decline, or cancel Alice<->Bob request
        assertThrows(OwnershipViolationException::class.java) {
            harness.getFriendship.execute(GetFriendshipQuery(charlie, req1.friendshipId))
        }
        assertThrows(OwnershipViolationException::class.java) {
            harness.acceptFriendRequest.execute(AcceptFriendRequestCommand(charlie, "tamer_charlie", req1.friendshipId))
        }
        assertThrows(OwnershipViolationException::class.java) {
            harness.declineFriendRequest.execute(DeclineFriendRequestCommand(alice, req1.friendshipId))
        }
        assertThrows(OwnershipViolationException::class.java) {
            harness.cancelFriendRequest.execute(CancelFriendRequestCommand(bob, req1.friendshipId))
        }

        // Bob declines -> deleted -> Alice can re-send -> Alice cancels
        harness.declineFriendRequest.execute(DeclineFriendRequestCommand(bob, req1.friendshipId))
        assertThrows(FriendshipNotFoundException::class.java) {
            harness.getFriendship.execute(GetFriendshipQuery(alice, req1.friendshipId))
        }
        val req2 = harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, "Tamer_Alice", bob))
        harness.cancelFriendRequest.execute(CancelFriendRequestCommand(alice, req2.friendshipId))

        // Third request accepted by Bob; repeating accept as Bob is idempotent (same acceptedAt, no extra save!)
        val req3 = harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, "Tamer_Alice", bob))
        val savesBeforeAccept = harness.friendships.saveCalls
        val accepted = harness.acceptFriendRequest.execute(AcceptFriendRequestCommand(bob, "tamer_bob", req3.friendshipId))
        assertEquals(FriendshipStatus.ACCEPTED, accepted.status)
        assertEquals(savesBeforeAccept + 1, harness.friendships.saveCalls)

        harness.now = harness.now.plusSeconds(10)
        val acceptedReplay = harness.acceptFriendRequest.execute(AcceptFriendRequestCommand(bob, "tamer_bob", req3.friendshipId))
        assertEquals(accepted.acceptedAt, acceptedReplay.acceptedAt)
        assertEquals(accepted.updatedAt, acceptedReplay.updatedAt)
        assertEquals(savesBeforeAccept + 1, harness.friendships.saveCalls, "Idempotent accept must not rewrite DB")

        // Requester and third party still receive 403 OWNERSHIP_VIOLATION even after acceptance
        assertThrows(OwnershipViolationException::class.java) {
            harness.acceptFriendRequest.execute(AcceptFriendRequestCommand(alice, "Tamer_Alice", req3.friendshipId))
        }
        assertThrows(OwnershipViolationException::class.java) {
            harness.acceptFriendRequest.execute(AcceptFriendRequestCommand(charlie, "tamer_charlie", req3.friendshipId))
        }

        // Both see each other in friends list with projected usernames; search shows FRIENDS
        assertEquals("tamer_bob", harness.listFriends.execute(ListFriendsQuery(alice)).friends.single().otherPlayer.username)
        assertEquals("Tamer_Alice", harness.listFriends.execute(ListFriendsQuery(bob)).friends.single().otherPlayer.username)
        assertEquals(
            RelationshipState.FRIENDS,
            harness.searchPlayers.execute(SearchPlayersQuery(alice, "tamer_bob", 10)).players.single().relationshipStatus,
        )

        val alreadyFriends = assertThrows(DomainConflictException::class.java) {
            harness.sendFriendRequest.execute(SendFriendRequestCommand(alice, "Tamer_Alice", bob))
        }
        assertEquals("ALREADY_FRIENDS", alreadyFriends.code)

        harness.removeFriend.execute(RemoveFriendCommand(alice, bob))
        assertTrue(harness.listFriends.execute(ListFriendsQuery(alice)).friends.isEmpty())
        assertTrue(harness.listFriends.execute(ListFriendsQuery(bob)).friends.isEmpty())
    }

    private inner class TestHarness(
        maxRecoveryAttempts: Int = 20,
    ) {
        var now: Instant = Instant.parse("2026-12-12T12:00:00Z")
        val clock = object : ClockPort {
            override fun now(): Instant = now
        }
        val avatars = object : AvatarRepository {
            private val items = mapOf(avatar1.id to avatar1, avatar2.id to avatar2)
            override fun findAllActive(): List<AvatarOption> = items.values.toList()
            override fun findActiveById(id: UUID): AvatarOption? = items[id]
            override fun findByIds(ids: Set<UUID>): Map<UUID, AvatarOption> = items.filterKeys { it in ids }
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
            override fun initializationRecoveryMaxAttempts(): Int = maxRecoveryAttempts
            override fun initializationRecoveryBatchSize(): Int = 10
            override fun defaultSearchLimit(): Int = 20
            override fun maxSearchLimit(): Int = 50
        }
        val assembler = ProfileViewAssembler(avatars)
        val txRunner = TransactionRunner()

        val getMyProfile = GetMyProfileUseCase(profiles, initializations, assembler)
        val updateMyProfile = UpdateMyProfileUseCase(profiles, avatars, initializations, locks, clock, assembler)
        val getInitStatus = GetInitializationStatusUseCase(profiles, initializations)
        val initializeGame = InitializeGameUseCase(
            profiles, avatars, initializations, locks, collection, economy, policy, txRunner, clock, assembler,
        )
        val recoverInitializations = RecoverGameInitializationsUseCase(initializations, initializeGame, policy, clock)
        val searchPlayers = SearchPlayersUseCase(profiles, friendships, policy, assembler)
        val listFriends = ListFriendsUseCase(friendships, profiles, assembler)
        val getFriendship = GetFriendshipUseCase(friendships, profiles, assembler)
        val sendFriendRequest = SendFriendRequestUseCase(profiles, friendships, locks, txRunner, clock, assembler)
        val acceptFriendRequest = AcceptFriendRequestUseCase(friendships, profiles, locks, txRunner, clock, assembler)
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
        override fun searchInitializedByUsername(
            normalizedQuery: String,
            excludePlayerId: UUID,
            limit: Int,
        ): PlayerProfileSearchPage {
            val all = store.values
                .filter { profile ->
                    val normalized = profile.normalizedUsername
                    profile.playerId != excludePlayerId &&
                        profile.initialized &&
                        normalized != null &&
                        normalized.contains(normalizedQuery)
                }
                .sortedWith(
                    compareBy<PlayerProfile>(
                        {
                            val normalized = it.normalizedUsername!!
                            when {
                                normalized == normalizedQuery -> 0
                                normalized.startsWith(normalizedQuery) -> 1
                                else -> 2
                            }
                        },
                        { it.normalizedUsername!! },
                        { it.playerId },
                    ),
                )
            return PlayerProfileSearchPage(profiles = all.take(limit), totalCount = all.size.toLong())
        }
        override fun save(profile: PlayerProfile): PlayerProfile {
            store[profile.playerId] = profile
            return profile
        }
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
        override fun claimNextRecoverable(
            now: Instant,
            leaseToken: UUID,
            leaseUntil: Instant,
            maxAttempts: Int,
        ): GameInitialization? {
            val candidate = store.values
                .filter {
                    it.status.isInProgress &&
                        it.attemptCount < maxAttempts &&
                        (it.nextAttemptAt == null || !it.nextAttemptAt.isAfter(now)) &&
                        (it.leaseUntil == null || !it.leaseUntil.isAfter(now))
                }
                .minByOrNull { it.nextAttemptAt ?: it.createdAt }
                ?: return null
            val claimed = candidate.claimLease(leaseToken, leaseUntil, now)
            store[claimed.id] = claimed
            return claimed
        }
        override fun save(initialization: GameInitialization): GameInitialization {
            store[initialization.id] = initialization
            return initialization
        }
    }

    private class FakeFriendshipRepository : FriendshipRepository {
        val store = linkedMapOf<UUID, Friendship>()
        var saveCalls = 0
        override fun findById(id: UUID): Friendship? = store[id]
        override fun findByPair(pair: CanonicalPlayerPair): Friendship? =
            store.values.firstOrNull { it.pair == pair }
        override fun findAllForPlayer(playerId: UUID): List<Friendship> =
            store.values.filter { it.involves(playerId) }
        override fun findAllBetweenPlayerAndTargets(playerId: UUID, targetIds: Set<UUID>): List<Friendship> =
            store.values.filter { it.involves(playerId) && it.otherPlayer(playerId) in targetIds }
        override fun save(friendship: Friendship): Friendship {
            saveCalls++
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
        var onFirstCall: (() -> Unit)? = null

        override fun grantStarters(
            operationId: UUID,
            playerId: UUID,
            speciesIds: List<UUID>,
        ): StarterGrantReceipt {
            recordedOperationIds.add(operationId)
            val hook = onFirstCall
            if (hook != null) {
                onFirstCall = null
                hook()
            }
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
        val recordedOperationIds = mutableListOf<UUID>()
        var failNextUnavailable = 0
        var balance = 0L

        override fun initializeWallet(operationId: UUID, playerId: UUID): WalletInitializationReceipt {
            recordedOperationIds.add(operationId)
            if (failNextUnavailable > 0) {
                failNextUnavailable--
                throw UpstreamServiceUnavailableException("ECONOMY_UNAVAILABLE", "Transient economy error")
            }
            return WalletInitializationReceipt(operationId = UUID.randomUUID(), balanceCoins = balance)
        }
    }
}
