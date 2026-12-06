package it.uni.monstertamer.encounter.domain.policy

import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.encounter.domain.model.TeamMemberSnapshot
import it.uni.monstertamer.stats.MonsterStatScalingPolicy

interface DomainRandomSource {
    /** Returns a pseudorandom int in [0, bound). */
    fun nextInt(bound: Int): Int

    /** Returns a pseudorandom int in [minInclusive, maxInclusive]. */
    fun nextIntInclusive(minInclusive: Int, maxInclusive: Int): Int {
        require(maxInclusive >= minInclusive) {
            "maxInclusive ($maxInclusive) must be >= minInclusive ($minInclusive)"
        }
        val span = maxInclusive - minInclusive + 1
        return minInclusive + nextInt(span)
    }
}

object OpponentLevelPolicy {
    fun harmonicMeanHalfUp(teamLevels: List<Int>): Int {
        if (teamLevels.isEmpty() || teamLevels.size > TeamMemberSnapshot.MAX_TEAM_SIZE) {
            throw DomainValidationException(
                "Team must contain between 1 and ${TeamMemberSnapshot.MAX_TEAM_SIZE} monster levels",
                "teamLevels",
            )
        }
        var product = 1L
        for (level in teamLevels) {
            if (level !in MonsterStatScalingPolicy.MIN_LEVEL..MonsterStatScalingPolicy.MAX_LEVEL) {
                throw DomainValidationException(
                    "Monster level must be between ${MonsterStatScalingPolicy.MIN_LEVEL} and " +
                        "${MonsterStatScalingPolicy.MAX_LEVEL}, was $level",
                    "teamLevels",
                )
            }
            product *= level.toLong()
        }
        var denominator = 0L
        for (level in teamLevels) {
            denominator += product / level.toLong()
        }
        val numerator = teamLevels.size.toLong() * product
        return ((2L * numerator + denominator) / (2L * denominator)).toInt()
    }

    fun calculateOpponentLevel(teamLevels: List<Int>, threshold: Int): Int {
        val baseLevel = harmonicMeanHalfUp(teamLevels)
        return (baseLevel + threshold).coerceIn(
            MonsterStatScalingPolicy.MIN_LEVEL,
            MonsterStatScalingPolicy.MAX_LEVEL,
        )
    }

    fun drawThreshold(
        minThreshold: Int,
        maxThreshold: Int,
        randomSource: DomainRandomSource,
    ): Int {
        if (maxThreshold < minThreshold) {
            throw DomainValidationException(
                "maxThreshold ($maxThreshold) must be >= minThreshold ($minThreshold)",
                "threshold",
            )
        }
        return randomSource.nextIntInclusive(minThreshold, maxThreshold)
    }

    /**
     * Order-independent fingerprint of team monster levels so slot reordering preserves the
     * harmonic-mean preview while level/roster changes invalidate stale previews.
     */
    fun teamLevelsFingerprint(teamLevels: List<Int>): String {
        if (teamLevels.isEmpty() || teamLevels.size > TeamMemberSnapshot.MAX_TEAM_SIZE) {
            throw DomainValidationException(
                "Team must contain between 1 and ${TeamMemberSnapshot.MAX_TEAM_SIZE} monster levels",
                "teamLevels",
            )
        }
        return teamLevels.sorted().joinToString(",")
    }
}
