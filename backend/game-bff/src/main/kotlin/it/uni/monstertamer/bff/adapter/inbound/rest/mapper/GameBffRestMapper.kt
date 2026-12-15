package it.uni.monstertamer.bff.adapter.inbound.rest.mapper

import it.uni.monstertamer.bff.adapter.inbound.rest.dto.ApplicablePotionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.AvatarDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.BattleMonsterDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.BootstrapCollectionSectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.BootstrapEconomySectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.BootstrapEncounterSectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.BootstrapFriendsSectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.BootstrapOnboardingSectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.BootstrapProfileSectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.BootstrapTeamSectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.DailyBonusStatusDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.DegradedServiceDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.EncounterDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.EncounterHistoryListDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.EncounterHistorySummaryDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.EncounterOptionsDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.FriendRequestPreviewDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.FriendsOverviewDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.GameBootstrapResponse
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.GamePreparationResponse
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.HistoryConsequenceSummaryDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.HistoryMonsterHeadlineDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.HistoryOpponentSummaryDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.HistoryRewardSummaryDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.HistoryTeamMemberSummaryDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.ImmediateOutcomeDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.MonsterAbilityDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.OpponentBattleDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.OpponentOptionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.OwnedMonsterSummaryDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.PlayerProfileDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.PotionOptionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.PreparationActiveEncounterSectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.PreparationCollectionSectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.PreparationEconomySectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.PreparationEncounterPreviewSectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.PreparationMonsterDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.PreparationTeamSectionDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.PublicPlayerSummaryDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.ScreenWarningDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.SettlementConsequencesDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.SettlementLostMonsterDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.SettlementMonsterDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.SettlementRewardDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.SettlementStatusDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.SpeciesStatsDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.StarterSpeciesDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.TeamDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.TeamSlotDto
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.UpgradeQuoteDto
import it.uni.monstertamer.bff.application.result.AvatarViewResult
import it.uni.monstertamer.bff.application.result.DailyBonusSnapshot
import it.uni.monstertamer.bff.application.result.DegradedServiceNotice
import it.uni.monstertamer.bff.application.result.EncounterHistoryListSnapshot
import it.uni.monstertamer.bff.application.result.EncounterHistorySummarySnapshot
import it.uni.monstertamer.bff.application.result.EncounterOptionsSnapshot
import it.uni.monstertamer.bff.application.result.EncounterSnapshot
import it.uni.monstertamer.bff.application.result.EnrichedOwnedMonsterResult
import it.uni.monstertamer.bff.application.result.FriendsOverviewSnapshot
import it.uni.monstertamer.bff.application.result.GameBootstrapResult
import it.uni.monstertamer.bff.application.result.GamePreparationResult
import it.uni.monstertamer.bff.application.result.HistoryMonsterHeadlineSnapshot
import it.uni.monstertamer.bff.application.result.MonsterAbilityResult
import it.uni.monstertamer.bff.application.result.OwnedMonsterSnapshot
import it.uni.monstertamer.bff.application.result.PlayerProfileSnapshot
import it.uni.monstertamer.bff.application.result.PotionOptionSnapshot
import it.uni.monstertamer.bff.application.result.ScreenWarning
import it.uni.monstertamer.bff.application.result.SettlementMonsterSnapshot
import it.uni.monstertamer.bff.application.result.SettlementStatusSnapshot
import it.uni.monstertamer.bff.application.result.StarterSpeciesSnapshot
import it.uni.monstertamer.bff.application.result.TeamSnapshot

object GameBffRestMapper {
    fun toResponse(result: GameBootstrapResult): GameBootstrapResponse = GameBootstrapResponse(
        bootstrapState = result.bootstrapState,
        onboardingRequired = result.onboardingRequired,
        profile = BootstrapProfileSectionDto(
            status = result.profile.status,
            data = toProfileDto(result.profile.data),
        ),
        friends = BootstrapFriendsSectionDto(
            status = result.friends.status,
            data = result.friends.data?.let(::toFriendsDto),
        ),
        onboarding = BootstrapOnboardingSectionDto(
            nextStep = result.onboarding.nextStep,
            starterCatalogStatus = result.onboarding.starterCatalogStatus,
            availableStarters = result.onboarding.availableStarters?.map(::toStarterDto),
        ),
        economy = BootstrapEconomySectionDto(
            walletStatus = result.economy.walletStatus,
            coins = result.economy.coins,
            dailyBonusStatus = result.economy.dailyBonusStatus,
            dailyBonus = result.economy.dailyBonus?.let(::toDailyBonusDto),
            potionsStatus = result.economy.potionsStatus,
            potions = result.economy.potions?.map(::toPotionDto),
        ),
        collection = BootstrapCollectionSectionDto(
            status = result.collection.status,
            upgradeQuotesStatus = result.collection.upgradeQuotesStatus,
            totalCount = result.collection.totalCount,
            availableCount = result.collection.availableCount,
            knockedDownCount = result.collection.knockedDownCount,
            monsters = result.collection.monsters?.map(::toEnrichedMonsterDto),
        ),
        team = BootstrapTeamSectionDto(
            status = result.team.status,
            data = result.team.data?.let(::toTeamDto),
        ),
        encounter = BootstrapEncounterSectionDto(
            state = result.encounter.state,
            activeEncounterStatus = result.encounter.activeEncounterStatus,
            activeEncounter = result.encounter.activeEncounter?.let(::toEncounterDto),
            pendingSettlementStatus = result.encounter.pendingSettlementStatus,
            pendingSettlement = result.encounter.pendingSettlement?.let(::toSettlementDto),
            historyStatus = result.encounter.historyStatus,
            recentHistory = result.encounter.recentHistory?.let(::toHistoryListDto),
            latestCompletedEncounter = result.encounter.latestCompletedEncounter?.let(::toHistorySummaryDto),
        ),
        warnings = result.warnings.map(::toWarningDto),
        degradedServices = result.degradedServices.map(::toDegradedDto),
    )

    fun toResponse(result: GamePreparationResult): GamePreparationResponse = GamePreparationResponse(
        readiness = result.readiness,
        economy = PreparationEconomySectionDto(
            coins = result.economy.coins,
            potionsStatus = result.economy.potionsStatus,
            potions = result.economy.potions?.map(::toPotionDto),
        ),
        collection = PreparationCollectionSectionDto(
            upgradeQuotesStatus = result.collection.upgradeQuotesStatus,
            totalCount = result.collection.totalCount,
            availableCount = result.collection.availableCount,
            knockedDownCount = result.collection.knockedDownCount,
            monsters = result.collection.monsters.map { item ->
                PreparationMonsterDto(
                    monster = toEnrichedMonsterDto(item.monster),
                    healEligible = item.healEligible,
                    applicablePotions = item.applicablePotions?.map { potion ->
                        ApplicablePotionDto(
                            tier = potion.tier,
                            priceCoins = potion.priceCoins,
                            healAmountHp = potion.healAmountHp,
                            affordable = potion.affordable,
                        )
                    },
                )
            },
        ),
        team = PreparationTeamSectionDto(
            status = result.team.status,
            data = toTeamDto(result.team.data),
        ),
        activeEncounter = PreparationActiveEncounterSectionDto(
            active = result.activeEncounter.active,
            encounter = result.activeEncounter.encounter?.let(::toEncounterDto),
        ),
        encounterPreview = PreparationEncounterPreviewSectionDto(
            status = result.encounterPreview.status,
            blockedCode = result.encounterPreview.blockedCode,
            blockedDetail = result.encounterPreview.blockedDetail,
            data = result.encounterPreview.data?.let(::toEncounterOptionsDto),
        ),
        warnings = result.warnings.map(::toWarningDto),
        degradedServices = result.degradedServices.map(::toDegradedDto),
    )

    private fun toAvatarDto(avatar: AvatarViewResult): AvatarDto = AvatarDto(
        id = avatar.id.toString(),
        code = avatar.code,
        name = avatar.name,
        imageKey = avatar.imageKey,
        imageUrl = avatar.imageUrl,
    )

    private fun toProfileDto(profile: PlayerProfileSnapshot): PlayerProfileDto = PlayerProfileDto(
        playerId = profile.playerId.toString(),
        username = profile.username,
        displayName = profile.displayName,
        avatar = profile.avatar?.let(::toAvatarDto),
        timezone = profile.timezone,
        initialized = profile.initialized,
        initializationStatus = profile.initializationStatus,
        initializedAt = profile.initializedAt,
        version = profile.version,
        createdAt = profile.createdAt,
        updatedAt = profile.updatedAt,
    )

    private fun toFriendsDto(friends: FriendsOverviewSnapshot): FriendsOverviewDto = FriendsOverviewDto(
        friendsCount = friends.friendsCount,
        pendingReceivedCount = friends.pendingReceivedCount,
        pendingSentCount = friends.pendingSentCount,
        pendingReceivedPreview = friends.pendingReceivedPreview.map { item ->
            FriendRequestPreviewDto(
                friendshipId = item.friendshipId.toString(),
                requesterId = item.requesterId.toString(),
                addresseeId = item.addresseeId.toString(),
                otherPlayer = PublicPlayerSummaryDto(
                    playerId = item.otherPlayer.playerId.toString(),
                    username = item.otherPlayer.username,
                    displayName = item.otherPlayer.displayName,
                    avatar = item.otherPlayer.avatar?.let(::toAvatarDto),
                ),
                createdAt = item.createdAt,
            )
        },
    )

    private fun toAbilityDto(ability: MonsterAbilityResult): MonsterAbilityDto = MonsterAbilityDto(
        id = ability.id.toString(),
        code = ability.code,
        name = ability.name,
        type = ability.type,
        power = ability.power,
        accuracy = ability.accuracy,
        description = ability.description,
    )

    private fun toStarterDto(species: StarterSpeciesSnapshot): StarterSpeciesDto = StarterSpeciesDto(
        id = species.id.toString(),
        code = species.code,
        name = species.name,
        type = species.type,
        description = species.description,
        imageUrl = species.imageUrl,
        asciiArtUrl = species.asciiArtUrl,
        baseStats = SpeciesStatsDto(
            hp = species.baseStats.hp,
            attack = species.baseStats.attack,
            speed = species.baseStats.speed,
        ),
        abilities = species.abilities.map(::toAbilityDto),
    )

    private fun toDailyBonusDto(bonus: DailyBonusSnapshot): DailyBonusStatusDto = DailyBonusStatusDto(
        gameDate = bonus.gameDate,
        walletBalanceCoins = bonus.walletBalanceCoins,
        claimedToday = bonus.claimedToday,
        streakDaysIfClaimedToday = bonus.streakDaysIfClaimedToday,
        todayRewardCoins = bonus.todayRewardCoins,
        nextGameDate = bonus.nextGameDate,
        nextDayRewardCoins = bonus.nextDayRewardCoins,
        claimedDatesThisMonth = bonus.claimedDatesThisMonth,
    )

    private fun toPotionDto(potion: PotionOptionSnapshot): PotionOptionDto = PotionOptionDto(
        tier = potion.tier,
        priceCoins = potion.priceCoins,
        healAmountHp = potion.healAmountHp,
    )

    private fun toEnrichedMonsterDto(monster: EnrichedOwnedMonsterResult): OwnedMonsterSummaryDto =
        OwnedMonsterSummaryDto(
            id = monster.id.toString(),
            speciesId = monster.speciesId.toString(),
            speciesCode = monster.speciesCode,
            speciesName = monster.speciesName,
            elementType = monster.elementType,
            imageUrl = monster.imageUrl,
            level = monster.level,
            currentHp = monster.currentHp,
            maxHp = monster.maxHp,
            attack = monster.attack,
            speed = monster.speed,
            status = monster.status,
            inTeam = monster.inTeam,
            teamSlotPosition = monster.teamSlotPosition,
            abilities = monster.abilities.map(::toAbilityDto),
            acquiredAt = monster.acquiredAt,
            updatedAt = monster.updatedAt,
            nextUpgradeQuote = monster.nextUpgradeQuote?.let { quote ->
                UpgradeQuoteDto(
                    eligible = quote.eligible,
                    priceCoins = quote.priceCoins,
                    successfulUpgradeCount = quote.successfulUpgradeCount,
                    pricingRuleVersion = quote.pricingRuleVersion,
                    affordable = quote.affordable,
                    ineligibilityReason = quote.ineligibilityReason,
                )
            },
        )

    private fun toTeamMonsterDto(monster: OwnedMonsterSnapshot): OwnedMonsterSummaryDto =
        OwnedMonsterSummaryDto(
            id = monster.id.toString(),
            speciesId = monster.speciesId.toString(),
            speciesCode = monster.speciesCode,
            speciesName = monster.speciesName,
            elementType = monster.elementType,
            imageUrl = monster.imageUrl,
            level = monster.level,
            currentHp = monster.currentHp,
            maxHp = monster.maxHp,
            attack = monster.attack,
            speed = monster.speed,
            status = monster.status,
            inTeam = monster.inTeam,
            teamSlotPosition = monster.teamSlotPosition,
            abilities = monster.abilities.map(::toAbilityDto),
            acquiredAt = monster.acquiredAt,
            updatedAt = monster.updatedAt,
            nextUpgradeQuote = null,
        )

    private fun toTeamDto(team: TeamSnapshot): TeamDto = TeamDto(
        teamId = team.teamId?.toString(),
        playerId = team.playerId.toString(),
        version = team.version,
        valid = team.valid,
        validationErrors = team.validationErrors,
        slots = team.slots.map { slot ->
            TeamSlotDto(
                slotPosition = slot.slotPosition,
                monster = toTeamMonsterDto(slot.monster),
            )
        },
        updatedAt = team.updatedAt,
    )

    private fun toEncounterDto(encounter: EncounterSnapshot): EncounterDto = EncounterDto(
        encounterId = encounter.encounterId.toString(),
        playerId = encounter.playerId.toString(),
        optionGenerationId = encounter.optionGenerationId.toString(),
        status = encounter.status,
        phase = encounter.phase,
        version = encounter.version,
        turnNumber = encounter.turnNumber,
        threshold = encounter.threshold,
        activeMonsterId = encounter.activeMonsterId.toString(),
        flightPenaltyMonsterId = encounter.flightPenaltyMonsterId?.toString(),
        teamMonsters = encounter.teamMonsters.map { m ->
            BattleMonsterDto(
                slotPosition = m.slotPosition,
                ownedMonsterId = m.ownedMonsterId.toString(),
                speciesId = m.speciesId.toString(),
                speciesCode = m.speciesCode,
                speciesName = m.speciesName,
                elementType = m.elementType,
                imageUrl = m.imageUrl,
                level = m.level,
                currentHp = m.currentHp,
                maxHp = m.maxHp,
                attack = m.attack,
                speed = m.speed,
                alive = m.alive,
                active = m.active,
                abilities = m.abilities.map(::toAbilityDto),
            )
        },
        opponent = OpponentBattleDto(
            speciesId = encounter.opponent.speciesId.toString(),
            speciesCode = encounter.opponent.speciesCode,
            speciesName = encounter.opponent.speciesName,
            elementType = encounter.opponent.elementType,
            description = encounter.opponent.description,
            imageUrl = encounter.opponent.imageUrl,
            level = encounter.opponent.level,
            threshold = encounter.opponent.threshold,
            currentHp = encounter.opponent.currentHp,
            maxHp = encounter.opponent.maxHp,
            attack = encounter.opponent.attack,
            speed = encounter.opponent.speed,
            alive = encounter.opponent.alive,
            abilities = encounter.opponent.abilities.map(::toAbilityDto),
        ),
        immediateResult = encounter.immediateResult?.let { ir ->
            ImmediateOutcomeDto(
                outcome = ir.outcome,
                completedAt = ir.completedAt,
                totalTurns = ir.totalTurns,
                threshold = ir.threshold,
                flightPenaltyMonsterId = ir.flightPenaltyMonsterId?.toString(),
                settlementQueued = ir.settlementQueued,
            )
        },
        startedAt = encounter.startedAt,
        updatedAt = encounter.updatedAt,
        completedAt = encounter.completedAt,
    )

    private fun toEncounterOptionsDto(options: EncounterOptionsSnapshot): EncounterOptionsDto =
        EncounterOptionsDto(
            optionGenerationId = options.optionGenerationId.toString(),
            playerId = options.playerId.toString(),
            teamVersion = options.teamVersion,
            teamHarmonicLevel = options.teamHarmonicLevel,
            options = options.options.map { o ->
                OpponentOptionDto(
                    speciesId = o.speciesId.toString(),
                    speciesCode = o.speciesCode,
                    speciesName = o.speciesName,
                    elementType = o.elementType,
                    description = o.description,
                    imageUrl = o.imageUrl,
                    level = o.level,
                    threshold = o.threshold,
                    maxHp = o.maxHp,
                    attack = o.attack,
                    speed = o.speed,
                    abilities = o.abilities.map(::toAbilityDto),
                )
            },
            createdAt = options.createdAt,
            updatedAt = options.updatedAt,
        )

    private fun toSettlementDto(settlement: SettlementStatusSnapshot): SettlementStatusDto =
        SettlementStatusDto(
            encounterId = settlement.encounterId.toString(),
            settlementId = settlement.settlementId.toString(),
            status = settlement.status,
            outcome = settlement.outcome,
            completedAt = settlement.completedAt,
            settledAt = settlement.settledAt,
            rewards = settlement.rewards?.let { r ->
                SettlementRewardDto(
                    baseCoins = r.baseCoins,
                    duplicateBonusCoins = r.duplicateBonusCoins,
                    totalCoins = r.totalCoins,
                    walletTransactionId = r.walletTransactionId?.toString(),
                )
            },
            consequences = settlement.consequences?.let { c ->
                SettlementConsequencesDto(
                    acquisitionOutcome = c.acquisitionOutcome,
                    acquiredMonster = c.acquiredMonster?.let(::toSettlementMonsterDto),
                    upgradedMonster = c.upgradedMonster?.let(::toSettlementMonsterDto),
                    duplicateSpeciesId = c.duplicateSpeciesId?.toString(),
                    lostMonsterIds = c.lostMonsterIds.map { it.toString() },
                    lostMonsters = c.lostMonsters.map { lm ->
                        SettlementLostMonsterDto(
                            ownedMonsterId = lm.ownedMonsterId.toString(),
                            speciesId = lm.speciesId.toString(),
                            speciesCode = lm.speciesCode,
                            speciesName = lm.speciesName,
                            elementType = lm.elementType,
                            imageUrl = lm.imageUrl,
                            level = lm.level,
                        )
                    },
                    knockedDownMonsters = c.knockedDownMonsters.map(::toSettlementMonsterDto),
                )
            },
        )

    private fun toSettlementMonsterDto(m: SettlementMonsterSnapshot): SettlementMonsterDto =
        SettlementMonsterDto(
            ownedMonsterId = m.ownedMonsterId.toString(),
            speciesId = m.speciesId.toString(),
            speciesCode = m.speciesCode,
            speciesName = m.speciesName,
            elementType = m.elementType,
            imageUrl = m.imageUrl,
            level = m.level,
            previousLevel = m.previousLevel,
            currentHp = m.currentHp,
            maxHp = m.maxHp,
            attack = m.attack,
            speed = m.speed,
            status = m.status,
        )

    private fun toHistoryListDto(list: EncounterHistoryListSnapshot): EncounterHistoryListDto =
        EncounterHistoryListDto(
            entries = list.entries.map(::toHistorySummaryDto),
            totalCount = list.totalCount,
            limit = list.limit,
            offset = list.offset,
            hasMore = list.hasMore,
        )

    private fun toHistorySummaryDto(summary: EncounterHistorySummarySnapshot): EncounterHistorySummaryDto =
        EncounterHistorySummaryDto(
            historyId = summary.historyId.toString(),
            encounterId = summary.encounterId.toString(),
            settlementId = summary.settlementId.toString(),
            playerId = summary.playerId.toString(),
            outcome = summary.outcome,
            completedAt = summary.completedAt,
            settledAt = summary.settledAt,
            recordedAt = summary.recordedAt,
            totalTurns = summary.totalTurns,
            threshold = summary.threshold,
            opponent = HistoryOpponentSummaryDto(
                speciesId = summary.opponent.speciesId.toString(),
                speciesCode = summary.opponent.speciesCode,
                speciesName = summary.opponent.speciesName,
                elementType = summary.opponent.elementType,
                imageUrl = summary.opponent.imageUrl,
                level = summary.opponent.level,
                threshold = summary.opponent.threshold,
            ),
            team = summary.team.map { member ->
                HistoryTeamMemberSummaryDto(
                    slotPosition = member.slotPosition,
                    ownedMonsterId = member.ownedMonsterId.toString(),
                    speciesId = member.speciesId.toString(),
                    speciesCode = member.speciesCode,
                    speciesName = member.speciesName,
                    elementType = member.elementType,
                    imageUrl = member.imageUrl,
                    level = member.level,
                    initialHp = member.initialHp,
                    remainingHp = member.remainingHp,
                    maxHp = member.maxHp,
                )
            },
            rewards = HistoryRewardSummaryDto(
                totalCoins = summary.rewards.totalCoins,
                baseCoins = summary.rewards.baseCoins,
                duplicateBonusCoins = summary.rewards.duplicateBonusCoins,
                walletTransactionId = summary.rewards.walletTransactionId?.toString(),
            ),
            consequences = HistoryConsequenceSummaryDto(
                acquisitionOutcome = summary.consequences.acquisitionOutcome,
                acquiredMonster = summary.consequences.acquiredMonster?.let(::toHistoryHeadlineDto),
                upgradedMonster = summary.consequences.upgradedMonster?.let(::toHistoryHeadlineDto),
                duplicateSpeciesId = summary.consequences.duplicateSpeciesId?.toString(),
                lostMonsters = summary.consequences.lostMonsters.map(::toHistoryHeadlineDto),
                knockedDownMonsters = summary.consequences.knockedDownMonsters.map(::toHistoryHeadlineDto),
            ),
        )

    private fun toHistoryHeadlineDto(headline: HistoryMonsterHeadlineSnapshot): HistoryMonsterHeadlineDto =
        HistoryMonsterHeadlineDto(
            ownedMonsterId = headline.ownedMonsterId.toString(),
            speciesId = headline.speciesId.toString(),
            speciesCode = headline.speciesCode,
            speciesName = headline.speciesName,
            elementType = headline.elementType,
            imageUrl = headline.imageUrl,
            level = headline.level,
            previousLevel = headline.previousLevel,
        )

    private fun toWarningDto(warning: ScreenWarning): ScreenWarningDto = ScreenWarningDto(
        code = warning.code,
        section = warning.section,
        message = warning.message,
    )

    private fun toDegradedDto(notice: DegradedServiceNotice): DegradedServiceDto = DegradedServiceDto(
        service = notice.service.serviceKey,
        section = notice.section,
        status = notice.status,
        code = notice.code,
        message = notice.message,
    )
}
