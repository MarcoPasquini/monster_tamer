package it.uni.monstertamer.history.adapter.inbound.messaging

import com.rabbitmq.client.AMQP
import com.rabbitmq.client.BuiltinExchangeType
import com.rabbitmq.client.Channel
import com.rabbitmq.client.Connection
import com.rabbitmq.client.ConnectionFactory
import com.rabbitmq.client.DefaultConsumer
import com.rabbitmq.client.Envelope
import io.micrometer.core.instrument.MeterRegistry
import io.quarkus.runtime.StartupEvent
import jakarta.annotation.PreDestroy
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.event.Observes
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.eclipse.microprofile.health.HealthCheck
import org.eclipse.microprofile.health.HealthCheckResponse
import org.eclipse.microprofile.health.Readiness
import org.jboss.logging.Logger
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLContext

@ApplicationScoped
class RabbitMqSettlementListener(
    private val consumer: EncounterSettlementConsumer,
    private val meterRegistry: MeterRegistry,
    @ConfigProperty(name = "history.rabbitmq.consumer-enabled", defaultValue = "true")
    private val consumerEnabled: Boolean,
    @ConfigProperty(name = "history.rabbitmq.host", defaultValue = "rabbitmq")
    private val host: String,
    @ConfigProperty(name = "history.rabbitmq.port", defaultValue = "5671")
    private val port: Int,
    @ConfigProperty(name = "history.rabbitmq.tls-enabled", defaultValue = "true")
    private val tlsEnabled: Boolean,
    @ConfigProperty(name = "history.rabbitmq.username", defaultValue = "monster_tamer")
    private val username: String,
    @ConfigProperty(name = "history.rabbitmq.password")
    private val password: String,
    @ConfigProperty(name = "history.rabbitmq.virtual-host", defaultValue = "/")
    private val virtualHost: String,
    @ConfigProperty(name = "history.rabbitmq.exchange", defaultValue = "monster-tamer.events")
    private val exchangeName: String,
    @ConfigProperty(name = "history.rabbitmq.dlx-exchange", defaultValue = "monster-tamer.events.dlq")
    private val dlxExchangeName: String,
    @ConfigProperty(name = "history.rabbitmq.queue", defaultValue = "history.encounter-settlement.v1")
    private val queueName: String,
    @ConfigProperty(name = "history.rabbitmq.dlq", defaultValue = "history.encounter-settlement.v1.dlq")
    private val dlqName: String,
    @ConfigProperty(name = "history.rabbitmq.routing-key", defaultValue = "encounter.settlement.completed.v1")
    private val routingKey: String,
    @ConfigProperty(name = "history.rabbitmq.prefetch-count", defaultValue = "10")
    private val prefetchCount: Int,
    @ConfigProperty(name = "history.rabbitmq.max-delivery-attempts", defaultValue = "5")
    private val maxDeliveryAttempts: Int,
    @ConfigProperty(name = "history.rabbitmq.connect-timeout-ms", defaultValue = "3000")
    private val connectTimeoutMs: Int,
    @ConfigProperty(name = "history.rabbitmq.retry-delay-ms", defaultValue = "2000")
    private val retryDelayMs: Long,
) {
    private val lifecycleLock = Any()
    private val stopping = AtomicBoolean(false)

    @Volatile
    private var connection: Connection? = null

    @Volatile
    private var channel: Channel? = null

    @Volatile
    private var consumerStarted: Boolean = false

    private var connectScheduler: ScheduledExecutorService? = null

    fun onStart(@Observes event: StartupEvent) {
        if (!consumerEnabled) {
            LOGGER.info("Encounter history RabbitMQ consumer is disabled by configuration")
            return
        }
        val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "history-rabbitmq-connector").apply { isDaemon = true }
        }
        connectScheduler = scheduler
        scheduleConnectAttempt(0L)
    }

    fun isConsumerEnabled(): Boolean = consumerEnabled

    fun isReady(): Boolean {
        if (!consumerEnabled) {
            return true
        }
        val conn = connection
        val ch = channel
        return consumerStarted && conn != null && conn.isOpen && ch != null && ch.isOpen
    }

    @PreDestroy
    fun shutdown() {
        stopping.set(true)
        synchronized(lifecycleLock) {
            connectScheduler?.shutdownNow()
            connectScheduler = null
            consumerStarted = false
            closeQuietly(channel)
            channel = null
            closeQuietly(connection)
            connection = null
        }
    }

    private fun scheduleConnectAttempt(delayMs: Long) {
        if (stopping.get()) {
            return
        }
        val scheduler = connectScheduler ?: return
        if (scheduler.isShutdown) {
            return
        }
        scheduler.schedule(::connectAndConsume, delayMs, TimeUnit.MILLISECONDS)
    }

    private fun connectAndConsume() {
        if (stopping.get()) {
            return
        }
        synchronized(lifecycleLock) {
            if (stopping.get() || isReady()) {
                return
            }
            try {
                closeQuietly(channel)
                closeQuietly(connection)

                val factory = ConnectionFactory().apply {
                    this.host = this@RabbitMqSettlementListener.host
                    this.port = this@RabbitMqSettlementListener.port
                    this.username = this@RabbitMqSettlementListener.username
                    this.password = this@RabbitMqSettlementListener.password
                    this.virtualHost = this@RabbitMqSettlementListener.virtualHost
                    this.connectionTimeout = connectTimeoutMs
                    this.handshakeTimeout = connectTimeoutMs
                    this.isAutomaticRecoveryEnabled = true
                    this.isTopologyRecoveryEnabled = true
                    if (tlsEnabled) {
                        useSslProtocol(SSLContext.getDefault())
                        enableHostnameVerification()
                    }
                }
                val createdConnection = factory.newConnection("encounter-history-consumer")
                val createdChannel = createdConnection.createChannel()
                declareTopology(createdChannel)
                createdChannel.basicQos(prefetchCount)
                createdChannel.basicConsume(
                    queueName,
                    false,
                    "encounter-history-settlement-consumer",
                    createConsumer(createdChannel),
                )
                connection = createdConnection
                channel = createdChannel
                consumerStarted = true
                LOGGER.infof(
                    "Connected RabbitMQ settlement consumer host=%s port=%d queue=%s exchange=%s routingKey=%s",
                    host,
                    port,
                    queueName,
                    exchangeName,
                    routingKey,
                )
            } catch (exception: IOException) {
                LOGGER.warnf(
                    "Unable to connect encounter-history RabbitMQ consumer (%s); retrying in %dms",
                    exception.message,
                    retryDelayMs,
                )
                scheduleConnectAttempt(retryDelayMs)
            } catch (exception: TimeoutException) {
                LOGGER.warnf(
                    "Timed out connecting encounter-history RabbitMQ consumer (%s); retrying in %dms",
                    exception.message,
                    retryDelayMs,
                )
                scheduleConnectAttempt(retryDelayMs)
            } catch (exception: RuntimeException) {
                LOGGER.errorf(
                    exception,
                    "Unexpected error starting encounter-history RabbitMQ consumer; retrying in %dms",
                    retryDelayMs,
                )
                scheduleConnectAttempt(retryDelayMs)
            }
        }
    }

    private fun declareTopology(ch: Channel) {
        ch.exchangeDeclare(exchangeName, BuiltinExchangeType.TOPIC, true)
        ch.exchangeDeclare(dlxExchangeName, BuiltinExchangeType.TOPIC, true)
        ch.queueDeclare(dlqName, true, false, false, emptyMap())
        ch.queueBind(dlqName, dlxExchangeName, dlqName)
        ch.queueDeclare(queueName, true, false, false, emptyMap())
        ch.queueBind(queueName, exchangeName, routingKey)
    }

    private fun createConsumer(ch: Channel): DefaultConsumer = object : DefaultConsumer(ch) {
        override fun handleDelivery(
            consumerTag: String?,
            envelope: Envelope,
            properties: AMQP.BasicProperties?,
            body: ByteArray,
        ) {
            val deliveryTag = envelope.deliveryTag
            val payload = String(body, StandardCharsets.UTF_8)
            val headerCorrelationId = extractCorrelationId(properties)

            when (consumer.consume(payload, headerCorrelationId)) {
                ConsumeOutcome.ACK_RECORDED,
                ConsumeOutcome.ACK_DUPLICATE,
                -> ch.basicAck(deliveryTag, false)

                ConsumeOutcome.DEAD_LETTER_POISON -> {
                    meterRegistry.counter("history.consumer.dead_lettered.messages", "reason", "poison").increment()
                    deadLetterMessage(ch, deliveryTag, properties, body, "poison")
                }

                ConsumeOutcome.RETRYABLE_FAILURE -> handleRetryableFailure(ch, deliveryTag, properties, body)
            }
        }
    }

    private fun handleRetryableFailure(
        ch: Channel,
        deliveryTag: Long,
        properties: AMQP.BasicProperties?,
        body: ByteArray,
    ) {
        val currentRetries = extractRetryCount(properties)
        val nextRetryCount = currentRetries + 1
        if (nextRetryCount < maxDeliveryAttempts) {
            val updatedHeaders = copyHeaders(properties)
            updatedHeaders[RETRY_COUNT_HEADER] = nextRetryCount
            val updatedProps = (properties?.builder() ?: AMQP.BasicProperties.Builder())
                .deliveryMode(PERSISTENT_DELIVERY_MODE)
                .headers(updatedHeaders)
                .build()
            try {
                ch.basicPublish("", queueName, updatedProps, body)
                ch.basicAck(deliveryTag, false)
                LOGGER.warnf(
                    "Requeued settlement event for bounded retry attempt %d/%d on queue=%s",
                    nextRetryCount + 1,
                    maxDeliveryAttempts,
                    queueName,
                )
            } catch (exception: IOException) {
                LOGGER.errorf(exception, "Failed to republish message for bounded retry; nacking with requeue")
                ch.basicNack(deliveryTag, false, true)
            }
        } else {
            meterRegistry.counter("history.consumer.dead_lettered.messages", "reason", "retries_exhausted").increment()
            LOGGER.errorf(
                "Exhausted max delivery attempts (%d) for settlement event; dead-lettering to %s",
                maxDeliveryAttempts,
                dlqName,
            )
            deadLetterMessage(ch, deliveryTag, properties, body, "retries_exhausted")
        }
    }

    private fun deadLetterMessage(
        ch: Channel,
        deliveryTag: Long,
        properties: AMQP.BasicProperties?,
        body: ByteArray,
        reason: String,
    ) {
        val updatedHeaders = copyHeaders(properties)
        updatedHeaders[DEAD_LETTER_REASON_HEADER] = reason
        updatedHeaders[ORIGINAL_QUEUE_HEADER] = queueName
        updatedHeaders[ORIGINAL_ROUTING_KEY_HEADER] = routingKey
        val dlqProps = (properties?.builder() ?: AMQP.BasicProperties.Builder())
            .deliveryMode(PERSISTENT_DELIVERY_MODE)
            .headers(updatedHeaders)
            .build()
        try {
            ch.basicPublish(dlxExchangeName, dlqName, dlqProps, body)
            ch.basicAck(deliveryTag, false)
        } catch (exception: IOException) {
            LOGGER.errorf(exception, "Failed to publish message to DLQ %s; nacking with requeue", dlqName)
            ch.basicNack(deliveryTag, false, true)
        }
    }

    private fun copyHeaders(properties: AMQP.BasicProperties?): LinkedHashMap<String, Any> {
        val headers = LinkedHashMap<String, Any>()
        properties?.headers?.forEach { (key, value) ->
            if (value != null) {
                headers[key] = value
            }
        }
        return headers
    }

    private fun extractCorrelationId(properties: AMQP.BasicProperties?): String? {
        val headerVal = properties?.headers?.get("X-Correlation-ID")?.toString()
        return headerVal?.takeIf { it.isNotBlank() } ?: properties?.correlationId?.takeIf { it.isNotBlank() }
    }

    private fun extractRetryCount(properties: AMQP.BasicProperties?): Int {
        val raw = properties?.headers?.get(RETRY_COUNT_HEADER) ?: return 0
        return when (raw) {
            is Number -> raw.toInt()
            else -> raw.toString().toIntOrNull() ?: 0
        }.coerceAtLeast(0)
    }

    private fun closeQuietly(ch: Channel?) {
        if (ch != null && ch.isOpen) {
            try {
                ch.close()
            } catch (exception: IOException) {
                LOGGER.debugf(exception, "Ignored IOException while closing RabbitMQ channel")
            } catch (exception: TimeoutException) {
                LOGGER.debugf(exception, "Ignored TimeoutException while closing RabbitMQ channel")
            }
        }
    }

    private fun closeQuietly(conn: Connection?) {
        if (conn != null && conn.isOpen) {
            try {
                conn.close()
            } catch (exception: IOException) {
                LOGGER.debugf(exception, "Ignored IOException while closing RabbitMQ connection")
            }
        }
    }

    companion object {
        const val RETRY_COUNT_HEADER = "x-history-retry-count"
        const val DEAD_LETTER_REASON_HEADER = "x-dead-letter-reason"
        const val ORIGINAL_QUEUE_HEADER = "x-original-queue"
        const val ORIGINAL_ROUTING_KEY_HEADER = "x-original-routing-key"
        private const val PERSISTENT_DELIVERY_MODE = 2
        private val LOGGER = Logger.getLogger(RabbitMqSettlementListener::class.java)
    }
}

@Readiness
@ApplicationScoped
class RabbitMqSettlementHealthCheck(
    private val listener: RabbitMqSettlementListener,
) : HealthCheck {
    override fun call(): HealthCheckResponse {
        val builder = HealthCheckResponse.named("rabbitmq-settlement-consumer")
            .withData("consumerEnabled", listener.isConsumerEnabled())
        return if (listener.isReady()) {
            builder.up().build()
        } else {
            builder.down().build()
        }
    }
}
