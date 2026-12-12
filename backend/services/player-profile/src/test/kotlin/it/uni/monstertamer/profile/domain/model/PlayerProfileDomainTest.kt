package it.uni.monstertamer.profile.domain.model

import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.exception.DomainOwnershipException
import it.uni.monstertamer.profile.domain.exception.DomainRuleException
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class PlayerProfileDomainTest {
    private val now = Instant.parse("2026-12-12T10:00:00Z")
    private val later = Instant.parse("2026-12-12T10:05:00Z")

    @Test
    fun `display name trims normalizes and rejects invalid characters or lengths`() {
        val valid = DisplayName.parse("  Ash_Ketchum-99  ")
        assertEquals("Ash_Ketchum-99", valid.value)
        assertEquals("ash_ketchum-99", valid.normalized)

        assertEquals("Red", DisplayName.parse("Red").value)
        assertEquals("Tamer O'Brien", DisplayName.parse("Tamer O'Brien").value)
        assertEquals("a".repeat(32), DisplayName.parse("a".repeat(32)).value)

        assertThrows(DomainValidationException::class.java) { DisplayName.parse(null) }
        assertThrows(DomainValidationException::class.java) { DisplayName.parse("   ") }
        assertThrows(DomainValidationException::class.java) { DisplayName.parse("Ab") }
        assertThrows(DomainValidationException::class.java) { DisplayName.parse("a".repeat(33)) }
        assertThrows(DomainValidationException::class.java) { DisplayName.parse("Ash  Ketchum") }
        assertThrows(DomainValidationException::class.java) { DisplayName.parse("<script>alert(1)</script>") }
        assertThrows(DomainValidationException::class.java) { DisplayName.parse("_leading") }
        assertThrows(DomainValidationException::class.java) { DisplayName.parse("trailing-") }
        assertThrows(DomainValidationException::class.java) { DisplayName.parse("bad;name") }
    }

    @Test
    fun `player timezone validates IANA zone IDs`() {
        assertEquals("UTC", PlayerTimezone.UTC.zoneId)
        assertEquals("Europe/Rome", PlayerTimezone.parse(" Europe/Rome ").zoneId)
        assertThrows(DomainValidationException::class.java) { PlayerTimezone.parse(null) }
        assertThrows(DomainValidationException::class.java) { PlayerTimezone.parse("   ") }
        assertThrows(DomainValidationException::class.java) { PlayerTimezone.parse("Mars/Olympus_Mons") }
    }

    @Test
    fun `player profile supports partial updates one-time faction selection and initialization`() {
        val playerId = UUID.randomUUID()
        val avatarA = UUID.randomUUID()
        val factionA = UUID.randomUUID()
        val factionB = UUID.randomUUID()

        val created = PlayerProfile.createNew(playerId, now)
        assertFalse(created.initialized)
        assertEquals(0L, created.version)

        val updated = created.update(
            displayNamePatch = PatchValue.Present(DisplayName.parse("Misty Waterflower")),
            avatarIdPatch = PatchValue.Present(avatarA),
            factionIdPatch = PatchValue.Present(factionA),
            timezonePatch = PatchValue.Present(PlayerTimezone.parse("Europe/Rome")),
            now = later,
        )
        assertEquals("Misty Waterflower", updated.displayName?.value)
        assertEquals(avatarA, updated.avatarId)
        assertEquals(factionA, updated.factionId)
        assertEquals("Europe/Rome", updated.timezone.zoneId)
        assertEquals(1L, updated.version)

        // Absent fields remain unchanged; explicit null clears avatar; repeating same faction is allowed
        val avatarCleared = updated.update(
            avatarIdPatch = PatchValue.Present(null),
            factionIdPatch = PatchValue.Present(factionA),
            now = later.plusSeconds(10),
        )
        assertEquals("Misty Waterflower", avatarCleared.displayName?.value)
        assertNull(avatarCleared.avatarId)
        assertEquals(factionA, avatarCleared.factionId)
        assertEquals(2L, avatarCleared.version)

        // Changing faction after initial selection is rejected (US-08)
        val factionConflict = assertThrows(DomainConflictException::class.java) {
            avatarCleared.update(factionIdPatch = PatchValue.Present(factionB), now = later.plusSeconds(20))
        }
        assertEquals("FACTION_ALREADY_SELECTED", factionConflict.code)

        // Mark initialized once; second attempt throws conflict
        val initialized = avatarCleared.markInitialized(later.plusSeconds(30))
        assertTrue(initialized.initialized)
        assertEquals(later.plusSeconds(30), initialized.initializedAt)
        val initConflict = assertThrows(DomainConflictException::class.java) {
            initialized.markInitialized(later.plusSeconds(40))
        }
        assertEquals("GAME_ALREADY_INITIALIZED", initConflict.code)
    }

    @Test
    fun `game initialization state machine enforces forward transitions leases and failure recovery`() {
        val opId = UUID.randomUUID()
        val playerId = UUID.randomUUID()
        val speciesId = UUID.randomUUID()
        val starterOpId = UUID.randomUUID()
        val fingerprint = "a".repeat(64)
        val leaseEnd = now.plusSeconds(30)

        val pending = GameInitialization.start(
            id = opId,
            playerId = playerId,
            idempotencyKey = "init-key-1",
            requestFingerprint = fingerprint,
            starterSpeciesIds = listOf(speciesId),
            leaseUntil = leaseEnd,
            now = now,
        )
        assertEquals(InitializationStatus.PENDING, pending.status)
        assertTrue(pending.isLeaseActive(now.plusSeconds(5)))
        assertFalse(pending.isLeaseActive(leaseEnd))

        // Active lease rejects concurrent claim
        val leaseConflict = assertThrows(DomainConflictException::class.java) {
            pending.claimLease(now.plusSeconds(60), now.plusSeconds(5))
        }
        assertEquals("INITIALIZATION_IN_PROGRESS", leaseConflict.code)

        // Transient failure clears lease, increments attempts, preserves PENDING
        val afterTransient = pending.recordTransientFailure("COLLECTION_UNAVAILABLE", "timeout", now.plusSeconds(10))
        assertEquals(InitializationStatus.PENDING, afterTransient.status)
        assertEquals(1, afterTransient.attemptCount)
        assertNull(afterTransient.leaseUntil)

        // Can reclaim lease after transient failure
        val reclaimed = afterTransient.claimLease(now.plusSeconds(45), now.plusSeconds(15))
        assertTrue(reclaimed.isLeaseActive(now.plusSeconds(20)))

        // Illegal skipping directly to WALLET_INITIALIZED or COMPLETED fails
        assertThrows(DomainConflictException::class.java) {
            reclaimed.recordWalletInitialized(0L, now.plusSeconds(50), now.plusSeconds(20))
        }
        assertThrows(DomainConflictException::class.java) {
            reclaimed.markCompleted(now.plusSeconds(20))
        }

        val starterSnapshot = GrantedStarterSnapshot(
            ownedMonsterId = UUID.randomUUID(),
            speciesId = speciesId,
            speciesCode = "pyrokit",
            speciesName = "Pyrokit",
            elementType = "FIRE",
            level = 1,
            currentHp = 95,
            maxHp = 95,
        )
        val starterGranted = reclaimed.recordStarterGranted(
            starterOperationId = starterOpId,
            starters = listOf(starterSnapshot),
            newLeaseUntil = now.plusSeconds(60),
            now = now.plusSeconds(20),
        )
        assertEquals(InitializationStatus.STARTER_GRANTED, starterGranted.status)
        assertEquals(starterOpId, starterGranted.starterOperationId)
        assertEquals(1, starterGranted.grantedStarters.size)

        val walletInitialized = starterGranted.recordWalletInitialized(
            walletBalanceCoins = 0L,
            newLeaseUntil = now.plusSeconds(70),
            now = now.plusSeconds(25),
        )
        assertEquals(InitializationStatus.WALLET_INITIALIZED, walletInitialized.status)
        assertEquals(0L, walletInitialized.walletBalanceCoins)

        val completed = walletInitialized.markCompleted(now.plusSeconds(30))
        assertEquals(InitializationStatus.COMPLETED, completed.status)
        assertEquals(now.plusSeconds(30), completed.completedAt)
        assertNull(completed.leaseUntil)

        // Permanent failure path from PENDING
        val failed = pending.markFailed("UNKNOWN_SPECIES", "No such species", now.plusSeconds(12))
        assertEquals(InitializationStatus.FAILED, failed.status)
        assertEquals("UNKNOWN_SPECIES", failed.failureCode)
        assertNull(failed.completedAt)
    }

    @Test
    fun `canonical player pair uses unsigned UUID ordering and friendship enforces participant roles`() {
        // High-bit UUID ('f...') vs low-bit UUID ('0...') where Java signed UUID.compareTo differs from PostgreSQL unsigned '<'
        val lowUuid = UUID.fromString("00000000-0000-4000-8000-000000000001")
        val highUuid = UUID.fromString("ffffffff-ffff-4fff-8fff-ffffffffffff")
        val thirdParty = UUID.fromString("55555555-5555-4555-8555-555555555555")

        val pairAB = CanonicalPlayerPair.of(lowUuid, highUuid)
        val pairBA = CanonicalPlayerPair.of(highUuid, lowUuid)
        assertEquals(lowUuid, pairAB.lowId)
        assertEquals(highUuid, pairAB.highId)
        assertEquals(pairAB, pairBA)

        val selfError = assertThrows(DomainRuleException::class.java) {
            CanonicalPlayerPair.of(lowUuid, lowUuid)
        }
        assertEquals("CANNOT_FRIEND_SELF", selfError.code)

        val pending = Friendship.request(
            id = UUID.randomUUID(),
            requesterId = highUuid,
            addresseeId = lowUuid,
            now = now,
        )
        assertEquals(RelationshipState.PENDING_SENT, pending.relationshipStateFor(highUuid))
        assertEquals(RelationshipState.PENDING_RECEIVED, pending.relationshipStateFor(lowUuid))
        assertEquals(RelationshipState.NONE, pending.relationshipStateFor(thirdParty))

        // Sender and third party cannot accept or decline
        assertThrows(DomainOwnershipException::class.java) { pending.accept(highUuid, later) }
        assertThrows(DomainOwnershipException::class.java) { pending.accept(thirdParty, later) }
        assertThrows(DomainOwnershipException::class.java) { pending.ensureCanDecline(highUuid) }
        assertThrows(DomainOwnershipException::class.java) { pending.ensureCanDecline(thirdParty) }

        // Recipient and third party cannot cancel
        assertThrows(DomainOwnershipException::class.java) { pending.ensureCanCancel(lowUuid) }
        assertThrows(DomainOwnershipException::class.java) { pending.ensureCanCancel(thirdParty) }
        pending.ensureCanCancel(highUuid)
        pending.ensureCanDecline(lowUuid)

        // Pending request cannot be removed via active-friend removal
        val notActive = assertThrows(DomainConflictException::class.java) {
            pending.ensureCanRemove(highUuid)
        }
        assertEquals("FRIENDSHIP_NOT_ACTIVE", notActive.code)

        // Recipient accepts
        val accepted = pending.accept(lowUuid, later)
        assertEquals(FriendshipStatus.ACCEPTED, accepted.status)
        assertEquals(later, accepted.acceptedAt)
        assertEquals(RelationshipState.FRIENDS, accepted.relationshipStateFor(highUuid))
        assertEquals(RelationshipState.FRIENDS, accepted.relationshipStateFor(lowUuid))

        // Double accept rejected
        val alreadyAccepted = assertThrows(DomainConflictException::class.java) {
            accepted.accept(lowUuid, later.plusSeconds(1))
        }
        assertEquals("FRIEND_REQUEST_ALREADY_ACCEPTED", alreadyAccepted.code)

        // Either participant can remove; third party cannot
        accepted.ensureCanRemove(highUuid)
        accepted.ensureCanRemove(lowUuid)
        assertThrows(DomainOwnershipException::class.java) { accepted.ensureCanRemove(thirdParty) }
    }
}
