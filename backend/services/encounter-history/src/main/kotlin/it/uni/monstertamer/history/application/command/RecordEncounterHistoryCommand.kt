package it.uni.monstertamer.history.application.command

import it.uni.monstertamer.history.domain.model.AbilitySnapshot
import it.uni.monstertamer.history.domain.model.ConsequenceSummary
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import it.uni.monstertamer.history.domain.model.LostMonsterSnapshot
import it.uni.monstertamer.history.domain.model.OpponentSnapshot
import it.uni.monstertamer.history.domain.model.RewardSummary
import it.uni.monstertamer.history.domain.model.SettledMonsterSnapshot
import it.uni.monstertamer.history.domain.model.TeamMemberSnapshot
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

data class RecordEncounterHistoryCommand(
    val eventId: UUID,
    val eventType: String,
    val eventVersion: Int,
    val occurredAt: Instant,
    val correlationId: String?,
    val causationId: String?,
    val settlementId: UUID,
    val encounterId: UUID,
    val playerId: UUID,
    val outcome: EncounterOutcome,
    val completedAt: Instant,
    val settledAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val opponent: OpponentSnapshot,
    val team: List<TeamMemberSnapshot>,
    val rewards: RewardSummary,
    val consequences: ConsequenceSummary,
) {
    fun canonicalPayloadHash(): String = CanonicalPayloadHasher.hash(this)
}

private object CanonicalPayloadHasher {
    fun hash(command: RecordEncounterHistoryCommand): String {
        val writer = DigestWriter()
        writer.writeString(command.eventType)
        writer.writeInt(command.eventVersion)
        writer.writeUuid(command.settlementId)
        writer.writeUuid(command.encounterId)
        writer.writeUuid(command.playerId)
        writer.writeString(command.outcome.name)
        writer.writeInstant(command.completedAt)
        writer.writeInstant(command.settledAt)
        writer.writeInt(command.totalTurns)
        writer.writeInt(command.threshold)
        writeOpponent(writer, command.opponent)
        val sortedTeam = command.team.sortedBy { it.slotPosition }
        writer.writeInt(sortedTeam.size)
        sortedTeam.forEach { writeTeamMember(writer, it) }
        writeRewards(writer, command.rewards)
        writeConsequences(writer, command.consequences)
        return writer.sha256Hex()
    }

    private fun writeOpponent(writer: DigestWriter, opponent: OpponentSnapshot) {
        writer.writeUuid(opponent.speciesId)
        writer.writeString(opponent.speciesCode)
        writer.writeString(opponent.speciesName)
        writer.writeString(opponent.elementType.name)
        writer.writeString(opponent.description)
        writer.writeString(opponent.imageUrl)
        writer.writeInt(opponent.level)
        writer.writeInt(opponent.threshold)
        writer.writeInt(opponent.maxHp)
        writer.writeInt(opponent.attack)
        writer.writeInt(opponent.speed)
        writeAbilities(writer, opponent.abilities)
    }

    private fun writeTeamMember(writer: DigestWriter, member: TeamMemberSnapshot) {
        writer.writeInt(member.slotPosition)
        writer.writeUuid(member.ownedMonsterId)
        writer.writeUuid(member.speciesId)
        writer.writeString(member.speciesCode)
        writer.writeString(member.speciesName)
        writer.writeString(member.elementType.name)
        writer.writeString(member.imageUrl)
        writer.writeInt(member.level)
        writer.writeInt(member.initialHp)
        writer.writeInt(member.remainingHp)
        writer.writeInt(member.maxHp)
        writer.writeInt(member.attack)
        writer.writeInt(member.speed)
        writeAbilities(writer, member.abilities)
    }

    private fun writeAbilities(writer: DigestWriter, abilities: List<AbilitySnapshot>) {
        writer.writeInt(abilities.size)
        abilities.forEach { ability ->
            writer.writeUuid(ability.id)
            writer.writeString(ability.code)
            writer.writeString(ability.name)
            writer.writeString(ability.type.name)
            writer.writeInt(ability.power)
            writer.writeInt(ability.accuracy)
            writer.writeString(ability.description)
        }
    }

    private fun writeRewards(writer: DigestWriter, rewards: RewardSummary) {
        writer.writeLong(rewards.totalCoins)
        writer.writeLong(rewards.baseCoins)
        writer.writeLong(rewards.duplicateBonusCoins)
        writer.writeNullableUuid(rewards.walletTransactionId)
    }

    private fun writeConsequences(writer: DigestWriter, consequences: ConsequenceSummary) {
        writer.writeString(consequences.acquisitionOutcome.name)
        writer.writeNullable(consequences.acquiredMonster) { writeSettledMonster(writer, it) }
        writer.writeNullable(consequences.upgradedMonster) { writeSettledMonster(writer, it) }
        writer.writeNullableUuid(consequences.duplicateSpeciesId)
        val sortedLost = consequences.lostMonsters.sortedBy { it.ownedMonsterId.toString() }
        writer.writeInt(sortedLost.size)
        sortedLost.forEach { writeLostMonster(writer, it) }
        val sortedKnockedDown = consequences.knockedDownMonsters.sortedBy { it.ownedMonsterId.toString() }
        writer.writeInt(sortedKnockedDown.size)
        sortedKnockedDown.forEach { writeSettledMonster(writer, it) }
    }

    private fun writeSettledMonster(writer: DigestWriter, monster: SettledMonsterSnapshot) {
        writer.writeUuid(monster.ownedMonsterId)
        writer.writeUuid(monster.speciesId)
        writer.writeString(monster.speciesCode)
        writer.writeString(monster.speciesName)
        writer.writeString(monster.elementType.name)
        writer.writeString(monster.imageUrl)
        writer.writeInt(monster.level)
        writer.writeInt(monster.currentHp)
        writer.writeInt(monster.maxHp)
        writer.writeInt(monster.attack)
        writer.writeInt(monster.speed)
        writer.writeString(monster.status.name)
        writer.writeNullableInt(monster.previousLevel)
    }

    private fun writeLostMonster(writer: DigestWriter, monster: LostMonsterSnapshot) {
        writer.writeUuid(monster.ownedMonsterId)
        writer.writeUuid(monster.speciesId)
        writer.writeString(monster.speciesCode)
        writer.writeString(monster.speciesName)
        writer.writeString(monster.elementType.name)
        writer.writeString(monster.imageUrl)
        writer.writeInt(monster.level)
    }

    private class DigestWriter {
        private val digest = MessageDigest.getInstance("SHA-256")

        fun writeInt(value: Int) {
            digest.update(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(value).array())
        }

        fun writeLong(value: Long) {
            digest.update(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(value).array())
        }

        fun writeString(value: String) {
            val bytes = value.toByteArray(StandardCharsets.UTF_8)
            writeInt(bytes.size)
            digest.update(bytes)
        }

        fun writeUuid(value: UUID) {
            writeLong(value.mostSignificantBits)
            writeLong(value.leastSignificantBits)
        }

        fun writeInstant(value: Instant) {
            writeLong(value.epochSecond)
            writeInt(value.nano)
        }

        fun writeNullableUuid(value: UUID?) {
            writeNullable(value, ::writeUuid)
        }

        fun writeNullableInt(value: Int?) {
            writeNullable(value, ::writeInt)
        }

        fun <T> writeNullable(value: T?, writeValue: (T) -> Unit) {
            if (value == null) {
                digest.update(0)
            } else {
                digest.update(1)
                writeValue(value)
            }
        }

        fun sha256Hex(): String = digest.digest().joinToString("") { "%02x".format(it) }
    }
}
