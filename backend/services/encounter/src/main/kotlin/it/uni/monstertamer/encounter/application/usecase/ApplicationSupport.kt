package it.uni.monstertamer.encounter.application.usecase

import it.uni.monstertamer.encounter.application.exception.MissingIdempotencyKeyException
import it.uni.monstertamer.encounter.application.result.EncounterResult
import it.uni.monstertamer.encounter.application.result.ImmediateOutcomeResult
import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.encounter.domain.model.Encounter
import it.uni.monstertamer.encounter.domain.model.EncounterActionRecord
import it.uni.monstertamer.encounter.domain.model.OpponentBattleState
import it.uni.monstertamer.encounter.domain.model.PlayerAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID

object IdempotencySupport {
    private const val MAX_KEY_LENGTH = 128
    private val VALID_KEY_PATTERN = Regex("[A-Za-z0-9._:-]{1,128}")

    fun normalizeOptionalKey(raw: String?): String? {
        val trimmed = raw?.trim()
        if (trimmed.isNullOrEmpty()) {
            return null
        }
        if (trimmed.length > MAX_KEY_LENGTH || !VALID_KEY_PATTERN.matches(trimmed)) {
            throw DomainValidationException(
                "Idempotency-Key must be 1..$MAX_KEY_LENGTH characters matching [A-Za-z0-9._:-]",
                "Idempotency-Key",
            )
        }
        return trimmed
    }

    fun requireKey(raw: String?): String =
        normalizeOptionalKey(raw) ?: throw MissingIdempotencyKeyException()

    fun sha256Hex(canonicalInput: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonicalInput.toByteArray(StandardCharsets.UTF_8))
        val builder = StringBuilder(digest.size * 2)
        for (byte in digest) {
            builder.append(String.format("%02x", byte))
        }
        return builder.toString()
    }

    fun optionsFingerprint(playerId: UUID): String =
        sha256Hex("generate-options|$playerId")

    fun startFingerprint(playerId: UUID, optionGenerationId: UUID, selectedSpeciesId: UUID?): String =
        sha256Hex("start-encounter|$playerId|$optionGenerationId|${selectedSpeciesId ?: "*"}")

    fun actionFingerprint(action: PlayerAction): String = when (action) {
        is PlayerAction.Attack -> sha256Hex("action|ATTACK|${action.abilityId}")
        is PlayerAction.Switch -> sha256Hex("action|SWITCH|${action.targetOwnedMonsterId}")
        is PlayerAction.Flight -> sha256Hex("action|FLIGHT")
    }

    fun idempotencyActionFingerprint(commandId: UUID, action: PlayerAction): String =
        sha256Hex("idem-action|$commandId|${actionFingerprint(action)}")

    fun reconstructEncounterResult(encounter: Encounter, record: EncounterActionRecord): EncounterResult {
        val snap = record.stateAfterAction
        return EncounterResult(
            encounterId = encounter.id,
            playerId = encounter.playerId,
            optionGenerationId = encounter.optionSetId,
            status = snap.status,
            phase = snap.phase,
            version = snap.version,
            turnNumber = snap.turnNumber,
            threshold = encounter.threshold,
            activeMonsterId = snap.activeMonsterId,
            flightPenaltyMonsterId = snap.flightPenaltyMonsterId,
            teamMonsters = snap.teamMonsters.sortedBy { it.slotPosition },
            opponent = OpponentBattleState(
                snapshot = encounter.opponentSnapshot,
                currentHp = snap.opponentCurrentHp,
            ),
            teamSnapshot = encounter.teamSnapshot.sortedBy { it.slotPosition },
            lastTurnSummary = record.summary,
            immediateResult = if (snap.status.terminal && snap.completedAt != null) {
                ImmediateOutcomeResult(
                    outcome = snap.status,
                    completedAt = snap.completedAt,
                    totalTurns = snap.turnNumber,
                    threshold = encounter.threshold,
                    flightPenaltyMonsterId = snap.flightPenaltyMonsterId,
                    settlementQueued = true,
                )
            } else {
                null
            },
            startedAt = encounter.startedAt,
            updatedAt = snap.updatedAt,
            completedAt = snap.completedAt,
        )
    }
}
