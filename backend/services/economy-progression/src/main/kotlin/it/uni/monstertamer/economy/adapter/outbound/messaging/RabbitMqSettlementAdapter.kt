package it.uni.monstertamer.economy.adapter.outbound.messaging

import com.rabbitmq.client.AMQP
import com.rabbitmq.client.BuiltinExchangeType
import com.rabbitmq.client.Channel
import com.rabbitmq.client.ConfirmListener
import com.rabbitmq.client.Connection
import com.rabbitmq.client.ConnectionFactory
import com.rabbitmq.client.Return
import com.rabbitmq.client.ShutdownSignalException
import it.uni.monstertamer.economy.application.exception.InvalidSettlementEventException
import it.uni.monstertamer.economy.application.exception.SettlementConflictException
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.SettlementEventPublisher
import it.uni.monstertamer.economy.application.port.outbound.SettlementOutboxEvent
import it.uni.monstertamer.economy.application.usecase.IntakeEncounterSettlementUseCase
import it.uni.monstertamer.economy.application.usecase.PurchaseRequestSupport
import jakarta.annotation.PreDestroy
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.eclipse.microprofile.health.HealthCheck
import org.eclipse.microprofile.health.HealthCheckResponse
import org.eclipse.microprofile.health.Readiness
import org.jboss.logging.Logger
import org.jboss.logging.MDC
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLContext

@ApplicationScoped
class RabbitMqSettlementAdapter(
    private val contractMapper: EncounterSettlementContractMapper,
    private val intakeSettlement: IntakeEncounterSettlementUseCase,
    private val gameTimeProvider: GameTimeProvider,
    @ConfigProperty(name = "economy.rabbitmq.host", defaultValue = "rabbitmq")
    private val host: String,
    @ConfigProperty(name = "economy.rabbitmq.port", defaultValue = "5671")
    private val port: Int,
    @ConfigProperty(name = "economy.rabbitmq.tls-enabled", defaultValue = "true")
    private val tlsEnabled: Boolean,
    @ConfigProperty(name = "economy.rabbitmq.username", defaultValue = "monster_tamer")
    private val username: String,
    @ConfigProperty(name = "economy.rabbitmq.password")
    private val password: String,
    @ConfigProperty(name = "economy.rabbitmq.virtual-host", defaultValue = "/")
    private val virtualHost: String,
    @ConfigProperty(name = "economy.rabbitmq.exchange", defaultValue = "monster-tamer.events")
    private val exchangeName: String,
    @ConfigProperty(name = "economy.rabbitmq.confirm-timeout-ms", defaultValue = "5000")
    private val confirmTimeoutMs: Long,
    @ConfigProperty(name = "economy.rabbitmq.connect-timeout-ms", defaultValue = "3000")
    private val connectTimeoutMs: Int,
    @ConfigProperty(name = "economy.settlement.consumer-enabled", defaultValue = "true")
    private val consumerEnabled: Boolean,
) : SettlementEventPublisher {
    private val connectionLock = Any()

    @Volatile
    private var sharedConnection: Connection? = null

    @Volatile
    private var brokerVerified: Boolean = false

    @Volatile
    private var lastBrokerError: String? = null

    fun isConsumerEnabled(): Boolean = consumerEnabled

    fun lastError(): String? = lastBrokerError

    fun isReady(): Boolean {
        if (!consumerEnabled) {
            return true
        }
        val conn = sharedConnection
        return brokerVerified && lastBrokerError == null && conn != null && conn.isOpen
    }

    fun markBrokerUnavailable(exception: Throwable) {
        brokerVerified = false
        lastBrokerError = "${exception::class.simpleName}: ${exception.message ?: "RabbitMQ unavailable"}"
        closeConnection()
    }

    fun consumeNext(): Boolean {
        try {
            val connection = obtainConnection()
            connection.createChannel().use { channel ->
                declareTopology(channel)
                brokerVerified = true
                lastBrokerError = null
                val delivery = channel.basicGet(ECONOMY_QUEUE, false) ?: return false
                try {
                    val json = String(delivery.body, StandardCharsets.UTF_8)
                    val (command, payloadJson) = contractMapper.decodeEnvelope(json)
                    MDC.put("correlationId", command.correlationId)
                    try {
                        intakeSettlement.execute(
                            command = command,
                            requestFingerprint = PurchaseRequestSupport.sha256Hex(payloadJson),
                            now = gameTimeProvider.now(),
                        )
                        channel.basicAck(delivery.envelope.deliveryTag, false)
                    } finally {
                        MDC.remove("correlationId")
                    }
                } catch (exception: InvalidSettlementEventException) {
                    reject(channel, delivery.envelope.deliveryTag, exception)
                } catch (exception: SettlementConflictException) {
                    reject(channel, delivery.envelope.deliveryTag, exception)
                } catch (exception: RuntimeException) {
                    channel.basicNack(delivery.envelope.deliveryTag, false, true)
                    LOGGER.warnf(exception, "Encounter settlement intake failed; delivery requeued")
                }
                return true
            }
        } catch (exception: IOException) {
            markBrokerUnavailable(exception)
            throw exception
        } catch (exception: TimeoutException) {
            markBrokerUnavailable(exception)
            throw exception
        } catch (exception: ShutdownSignalException) {
            markBrokerUnavailable(exception)
            throw exception
        }
    }

    override fun publish(event: SettlementOutboxEvent) {
        try {
            val connection = obtainConnection()
            connection.createChannel().use { channel ->
                declareTopology(channel)
                channel.confirmSelect()
                val confirmLatch = CountDownLatch(1)
                val returnedMessage = AtomicReference<Return?>()
                val confirmOutcome = AtomicReference<ConfirmOutcome?>()
                val shutdownSignal = AtomicReference<ShutdownSignalException?>()
                channel.addReturnListener { returnedMessage.compareAndSet(null, it) }
                channel.addConfirmListener(
                    object : ConfirmListener {
                        override fun handleAck(deliveryTag: Long, multiple: Boolean) {
                            confirmOutcome.compareAndSet(null, ConfirmOutcome.ACK)
                            confirmLatch.countDown()
                        }

                        override fun handleNack(deliveryTag: Long, multiple: Boolean) {
                            confirmOutcome.compareAndSet(null, ConfirmOutcome.NACK)
                            confirmLatch.countDown()
                        }
                    },
                )
                channel.addShutdownListener { cause ->
                    shutdownSignal.compareAndSet(null, cause)
                    confirmLatch.countDown()
                }
                val properties = AMQP.BasicProperties.Builder()
                    .contentType("application/json")
                    .contentEncoding("UTF-8")
                    .deliveryMode(PERSISTENT_DELIVERY_MODE)
                    .messageId(event.id.toString())
                    .type(event.eventType)
                    .correlationId(event.correlationId)
                    .timestamp(Date.from(event.createdAt))
                    .headers(
                        linkedMapOf(
                            "eventVersion" to event.eventVersion,
                            "aggregateId" to event.aggregateId.toString(),
                            "X-Correlation-ID" to event.correlationId,
                            "causationId" to event.causationId,
                        ).filterValues { it != null }.mapValues { it.value as Any },
                    )
                    .build()
                channel.basicPublish(
                    exchangeName,
                    event.eventType,
                    true,
                    properties,
                    event.payloadJson.toByteArray(StandardCharsets.UTF_8),
                )
                if (!confirmLatch.await(confirmTimeoutMs, TimeUnit.MILLISECONDS)) {
                    throw TimeoutException("Timed out waiting for RabbitMQ confirm for settlement event ${event.id}")
                }
                returnedMessage.get()?.let { unrouted ->
                    throw IOException("RabbitMQ returned unroutable settlement event ${event.id}: ${unrouted.replyText}")
                }
                when (confirmOutcome.get()) {
                    ConfirmOutcome.ACK -> Unit
                    ConfirmOutcome.NACK -> throw IOException("RabbitMQ negatively acknowledged settlement event ${event.id}")
                    null -> throw IOException("RabbitMQ channel closed before settlement confirm ${event.id}", shutdownSignal.get())
                }
            }
        } catch (exception: IOException) {
            if (sharedConnection?.isOpen != true) {
                markBrokerUnavailable(exception)
            }
            throw exception
        } catch (exception: TimeoutException) {
            if (sharedConnection?.isOpen != true) {
                markBrokerUnavailable(exception)
            }
            throw exception
        } catch (exception: ShutdownSignalException) {
            if (sharedConnection?.isOpen != true) {
                markBrokerUnavailable(exception)
            }
            throw exception
        }
    }

    private fun reject(channel: Channel, deliveryTag: Long, exception: RuntimeException) {
        channel.basicNack(deliveryTag, false, false)
        LOGGER.errorf(exception, "Encounter completion event rejected and routed to the settlement DLQ")
    }

    private fun declareTopology(channel: Channel) {
        channel.exchangeDeclare(exchangeName, BuiltinExchangeType.TOPIC, true)
        channel.exchangeDeclare(DEAD_LETTER_EXCHANGE, BuiltinExchangeType.TOPIC, true)
        channel.queueDeclare(
            ECONOMY_QUEUE,
            true,
            false,
            false,
            mapOf(
                "x-dead-letter-exchange" to DEAD_LETTER_EXCHANGE,
                "x-dead-letter-routing-key" to ECONOMY_DLQ,
            ),
        )
        channel.queueDeclare(ECONOMY_DLQ, true, false, false, null)
        channel.queueDeclare(HISTORY_QUEUE, true, false, false, null)
        channel.queueBind(ECONOMY_QUEUE, exchangeName, EncounterSettlementContractMapper.COMPLETED_EVENT_TYPE)
        channel.queueBind(ECONOMY_DLQ, DEAD_LETTER_EXCHANGE, ECONOMY_DLQ)
        channel.queueBind(HISTORY_QUEUE, exchangeName, EncounterSettlementContractMapper.SETTLEMENT_EVENT_TYPE)
    }

    @PreDestroy
    fun closeConnection() {
        synchronized(connectionLock) {
            val connection = sharedConnection
            sharedConnection = null
            if (connection != null && connection.isOpen) {
                try {
                    connection.close()
                } catch (exception: IOException) {
                    LOGGER.debugf(exception, "Ignored IOException while closing RabbitMQ connection")
                }
            }
        }
    }

    private fun obtainConnection(): Connection {
        val current = sharedConnection
        if (current != null && current.isOpen) {
            return current
        }
        synchronized(connectionLock) {
            val rechecked = sharedConnection
            if (rechecked != null && rechecked.isOpen) {
                return rechecked
            }
            val factory = ConnectionFactory().apply {
                host = this@RabbitMqSettlementAdapter.host
                port = this@RabbitMqSettlementAdapter.port
                username = this@RabbitMqSettlementAdapter.username
                password = this@RabbitMqSettlementAdapter.password
                virtualHost = this@RabbitMqSettlementAdapter.virtualHost
                connectionTimeout = connectTimeoutMs
                handshakeTimeout = connectTimeoutMs
                isAutomaticRecoveryEnabled = true
                if (tlsEnabled) {
                    useSslProtocol(SSLContext.getDefault())
                    enableHostnameVerification()
                }
            }
            val created = factory.newConnection("economy-settlement")
            sharedConnection = created
            return created
        }
    }

    private enum class ConfirmOutcome {
        ACK,
        NACK,
    }

    companion object {
        const val ECONOMY_QUEUE = "economy.encounter-settlement.v1"
        const val ECONOMY_DLQ = "economy.encounter-settlement.v1.dlq"
        const val HISTORY_QUEUE = "history.encounter-settlement.v1"
        private const val DEAD_LETTER_EXCHANGE = "monster-tamer.events.dlq"
        private const val PERSISTENT_DELIVERY_MODE = 2
        private val LOGGER = Logger.getLogger(RabbitMqSettlementAdapter::class.java)
    }
}

@Readiness
@ApplicationScoped
class RabbitMqSettlementHealthCheck(
    private val rabbitMq: RabbitMqSettlementAdapter,
) : HealthCheck {
    override fun call(): HealthCheckResponse {
        val builder = HealthCheckResponse.named("rabbitmq-settlement-consumer")
            .withData("consumerEnabled", rabbitMq.isConsumerEnabled())
        return if (rabbitMq.isReady()) {
            builder.up().build()
        } else {
            builder
                .down()
                .withData("reason", rabbitMq.lastError() ?: "not connected")
                .build()
        }
    }
}
