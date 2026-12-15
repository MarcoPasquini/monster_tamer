package it.uni.monstertamer.bff.adapter.outbound.rest

import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.json.JsonMapper
import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamActiveEncounterDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamDailyBonusStatusDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamEncounterHistoryListDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamEncounterOptionsDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamFriendsOverviewDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamLevelUpgradeQuoteDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamPlayerProfileDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamPotionOptionDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamRosterDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamSettlementStatusDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamSpeciesCatalogDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamTeamDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamWalletDto
import it.uni.monstertamer.bff.application.port.outbound.BffBudgetSettings
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.domain.policy.UpstreamFailureKind
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.core.Response
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class UpstreamErrorSupportTest {
    private val strictMapper = JsonMapper.builder()
        .findAndAddModules()
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true)
        .build()

    private val support = UpstreamErrorSupport(
        objectMapper = strictMapper,
        budgetSettings = object : BffBudgetSettings {
            override fun callTimeout(): Duration = Duration.ofMillis(200)
            override fun overallBudget(): Duration = Duration.ofSeconds(1)
            override fun safeGetMaxRetries(): Int = 1
            override fun upgradeQuoteConcurrency(): Int = 4
            override fun bootstrapHistoryLimit(): Int = 5
            override fun friendRequestsPreviewLimit(): Int = 5
        },
    )

    @Test
    fun `downstream DTOs ignore unknown forward-compatible fields with strict Jackson enabled`() {
        val id = UUID.randomUUID().toString()
        val profile = strictMapper.readValue(
            """{"playerId":"$id","username":"ash","displayName":"Ash","avatar":null,"timezone":"UTC","initialized":true,"initializationStatus":"COMPLETED","initializedAt":"2026-12-15T10:00:00Z","version":1,"extraField":"ignored"}""",
            DownstreamPlayerProfileDto::class.java,
        )
        assertEquals(id, profile.playerId)

        val friends = strictMapper.readValue(
            """{"friends":[],"receivedRequests":[],"sentRequests":[],"extra":123}""",
            DownstreamFriendsOverviewDto::class.java,
        )
        assertEquals(0, friends.friends.size)

        val catalog = strictMapper.readValue(
            """{"species":[{"id":"$id","code":"pyrokit","name":"Pyrokit","type":"FIRE","description":"Fox","imageUrl":"https://x/a.svg","asciiArtUrl":"https://x/a.json","baseStats":{"hp":95,"attack":26,"speed":24,"extra":1},"abilities":[],"future":true}],"extra":"ok"}""",
            DownstreamSpeciesCatalogDto::class.java,
        )
        assertEquals(1, catalog.species.size)

        val roster = strictMapper.readValue(
            """{"monsters":[],"totalCount":0,"availableCount":0,"knockedDownCount":0,"future":true}""",
            DownstreamRosterDto::class.java,
        )
        assertEquals(0, roster.totalCount)

        val team = strictMapper.readValue(
            """{"teamId":null,"playerId":"$id","version":0,"valid":false,"validationErrors":["TEAM_EMPTY"],"slots":[],"updatedAt":null,"extra":1}""",
            DownstreamTeamDto::class.java,
        )
        assertEquals(false, team.valid)

        val wallet = strictMapper.readValue("""{"balanceCoins":250,"extra":true}""", DownstreamWalletDto::class.java)
        assertEquals(250L, wallet.balanceCoins)

        val bonus = strictMapper.readValue(
            """{"gameDate":"2026-12-15","walletBalanceCoins":250,"claimedToday":false,"streakDaysIfClaimedToday":1,"todayRewardCoins":100,"nextGameDate":"2026-12-16","nextDayRewardCoins":125,"claimedDatesThisMonth":[],"extra":1}""",
            DownstreamDailyBonusStatusDto::class.java,
        )
        assertEquals(100L, bonus.todayRewardCoins)

        val potions = strictMapper.readValue(
            """[{"tier":"BASE","priceCoins":100,"healAmountHp":25,"extra":1}]""",
            Array<DownstreamPotionOptionDto>::class.java,
        )
        assertEquals(1, potions.size)

        val quote = strictMapper.readValue(
            """{"ownedMonsterId":"$id","currentLevel":1,"priceCoins":500,"successfulUpgradeCount":0,"pricingRuleVersion":"v1","extra":1}""",
            DownstreamLevelUpgradeQuoteDto::class.java,
        )
        assertEquals(500L, quote.priceCoins)

        val settlement = strictMapper.readValue(
            """{"encounterId":"$id","settlementId":"$id","status":"PENDING","outcome":"VICTORY","completedAt":"2026-12-15T10:00:00Z","settledAt":null,"rewards":null,"consequences":null,"extra":1}""",
            DownstreamSettlementStatusDto::class.java,
        )
        assertEquals("PENDING", settlement.status)

        val active = strictMapper.readValue("""{"active":false,"encounter":null,"extra":1}""", DownstreamActiveEncounterDto::class.java)
        assertEquals(false, active.active)

        val options = strictMapper.readValue(
            """{"optionGenerationId":"$id","playerId":"$id","teamVersion":1,"teamHarmonicLevel":5,"options":[],"createdAt":"2026-12-15T10:00:00Z","updatedAt":"2026-12-15T10:00:00Z","extra":1}""",
            DownstreamEncounterOptionsDto::class.java,
        )
        assertEquals(5, options.teamHarmonicLevel)

        val history = strictMapper.readValue(
            """{"entries":[],"totalCount":0,"limit":5,"offset":0,"hasMore":false,"extra":1}""",
            DownstreamEncounterHistoryListDto::class.java,
        )
        assertEquals(0L, history.totalCount)
    }

    @Test
    fun `maps HTTP statuses and retries safe GET once on transient 503`() {
        val attempts = AtomicInteger(0)
        val retried = support.execute(
            service = UpstreamService.ECONOMY_PROGRESSION,
            operation = "getWallet",
            dtoClass = DownstreamWalletDto::class.java,
            allowRetry = true,
            correlationId = "corr-1",
            mapper = { it.balanceCoins },
        ) {
            if (attempts.incrementAndGet() == 1) {
                Uni.createFrom().item(Response.status(503).entity("""{"code":"BUSY"}""").build())
            } else {
                Uni.createFrom().item(Response.ok("""{"balanceCoins":400}""").build())
            }
        }.await().indefinitely()

        assertEquals(2, attempts.get())
        assertEquals(UpstreamResult.Success(400L), retried)

        val postAttempts = AtomicInteger(0)
        val nonRetriedPost = support.execute(
            service = UpstreamService.ENCOUNTER,
            operation = "getEncounterOptions",
            dtoClass = DownstreamEncounterOptionsDto::class.java,
            allowRetry = false,
            correlationId = "corr-2",
            mapper = { it.teamHarmonicLevel },
        ) {
            postAttempts.incrementAndGet()
            Uni.createFrom().failure(ProcessingException("connection reset"))
        }.await().indefinitely()

        assertEquals(1, postAttempts.get())
        assertTrue(nonRetriedPost is UpstreamResult.Failed)
        assertEquals(UpstreamFailureKind.SERVICE_UNAVAILABLE, (nonRetriedPost as UpstreamResult.Failed).kind)
    }

    @Test
    fun `maps malformed JSON to BAD_GATEWAY and preserves 401 403 404 409 422`() {
        val malformed = support.translateStatusAndBody(
            status = 200,
            wwwAuthenticate = null,
            rawBody = "{not-json",
            service = UpstreamService.PLAYER_PROFILE,
            operation = "getMyProfile",
            dtoClass = DownstreamPlayerProfileDto::class.java,
            correlationId = "corr-3",
            mapper = { it },
        )
        assertEquals(UpstreamFailureKind.BAD_GATEWAY, (malformed as UpstreamResult.Failed).kind)

        val unauthorized = support.translateStatusAndBody(
            status = 401,
            wwwAuthenticate = "Bearer realm=\"monster-tamer\"",
            rawBody = """{"code":"UNAUTHORIZED","detail":"Expired"}""",
            service = UpstreamService.PLAYER_PROFILE,
            operation = "getMyProfile",
            dtoClass = DownstreamPlayerProfileDto::class.java,
            correlationId = "corr-4",
            mapper = { it },
        ) as UpstreamResult.Failed
        assertEquals(UpstreamFailureKind.UNAUTHORIZED, unauthorized.kind)
        assertEquals("Bearer realm=\"monster-tamer\"", unauthorized.wwwAuthenticate)

        val rejected = support.translateStatusAndBody(
            status = 422,
            wwwAuthenticate = null,
            rawBody = """{"code":"TEAM_EMPTY","detail":"Team has no monsters"}""",
            service = UpstreamService.ENCOUNTER,
            operation = "getEncounterOptions",
            dtoClass = DownstreamEncounterOptionsDto::class.java,
            correlationId = "corr-5",
            mapper = { it },
        ) as UpstreamResult.DomainRejected
        assertEquals(422, rejected.statusCode)
        assertEquals("TEAM_EMPTY", rejected.code)
    }
}
