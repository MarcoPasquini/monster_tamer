package it.uni.monstertamer.encounter.adapter.outbound.messaging

import com.rabbitmq.client.AMQP
import com.rabbitmq.client.BuiltinExchangeType
import com.rabbitmq.client.ConfirmListener
import com.rabbitmq.client.Connection
import com.rabbitmq.client.ConnectionFactory
import com.rabbitmq.client.Return
import com.rabbitmq.client.ShutdownSignalException
import jakarta.annotation.PreDestroy
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.config.inject.ConfigProperty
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
import it.uni.monstertamer.encounter.application.port.outbound.CorrelationContextPort
import it.uni.monstertamer.encounter.application.port.outbound.EventBrokerPublisher
import it.uni.monstertamer.encounter.application.port.outbound.OutboxEventRecord

@ApplicationScoped
class MdcCorrelationContextAdapter : CorrelationContextPort {
    override fun currentCorrelationId(): String? = MDC.get("correlationId")?.toString()
}

@ApplicationScoped
class RabbitMqEventPublisher(
    @ConfigProperty(name = "encounter.rabbitmq.host", defaultValue = "rabbitmq")
    private val host: String,
    @ConfigProperty(name = "encounter.rabbitmq.port", defaultValue = "5671")
    private val port: Int,
    @ConfigProperty(name = "encounter.rabbitmq.tls-enabled", defaultValue = "true")
    private val tlsEnabled: Boolean,
    @ConfigProperty(name = "encounter.rabbitmq.username", defaultValue = "monster_tamer")
    private val username: String,
    @ConfigProperty(name = "encounter.rabbitmq.password")
    private val password: String,
    @ConfigProperty(name = "encounter.rabbitmq.virtual-host", defaultValue = "/")
    private val virtualHost: String,
    @ConfigProperty(name = "encounter.rabbitmq.exchange", defaultValue = "monster-tamer.events")
    private val exchangeName: String,
    @ConfigProperty(name = "encounter.rabbitmq.confirm-timeout-ms", defaultValue = "5000")
    private val confirmTimeoutMs: Long,
    @ConfigProperty(name = "encounter.rabbitmq.connect-timeout-ms", defaultValue = "3000")
    private val connectTimeoutMs: Int,
) : EventBrokerPublisher {
    private val connectionLock = Any()

    @Volatile
    private var sharedConnection: Connection? = null

    override fun publish(record: OutboxEventRecord) {
        val connection = obtainConnection()
        connection.createChannel().use { channel ->
            channel.exchangeDeclare(exchangeName, BuiltinExchangeType.TOPIC, true)
            channel.confirmSelect()

            val confirmLatch = CountDownLatch(1)
            val returnedMessage = AtomicReference<Return?>()
            val confirmOutcome = AtomicReference<ConfirmOutcome?>()
            val shutdownSignal = AtomicReference<ShutdownSignalException?>()

            channel.addReturnListener { returnMessage ->
                returnedMessage.compareAndSet(null, returnMessage)
            }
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

            val headers = LinkedHashMap<String, Any>()
            headers["eventVersion"] = record.eventVersion
            headers["aggregateId"] = record.aggregateId.toString()
            record.correlationId?.let { headers["X-Correlation-ID"] = it }
            record.causationId?.let { headers["causationId"] = it }

            val properties = AMQP.BasicProperties.Builder()
                .contentType("application/json")
                .contentEncoding("UTF-8")
                .deliveryMode(PERSISTENT_DELIVERY_MODE)
                .messageId(record.id.toString())
                .type(record.eventType)
                .correlationId(record.correlationId)
                .timestamp(Date.from(record.createdAt))
                .headers(headers)
                .build()

            channel.basicPublish(
                exchangeName,
                record.eventType,
                true,
                properties,
                record.payloadJson.toByteArray(StandardCharsets.UTF_8),
            )

            if (!confirmLatch.await(confirmTimeoutMs, TimeUnit.MILLISECONDS)) {
                throw TimeoutException(
                    "Timed out after ${confirmTimeoutMs}ms waiting for RabbitMQ confirm for event ${record.id}",
                )
            }

            returnedMessage.get()?.let { unrouted ->
                throw IOException(
                    "RabbitMQ returned unroutable event '${record.eventType}' (id=${record.id}): " +
                        "replyCode=${unrouted.replyCode} replyText=${unrouted.replyText} " +
                        "exchange=${unrouted.exchange} routingKey=${unrouted.routingKey}",
                )
            }

            when (confirmOutcome.get()) {
                ConfirmOutcome.ACK -> Unit
                ConfirmOutcome.NACK -> throw IOException(
                    "RabbitMQ negatively acknowledged event '${record.eventType}' (id=${record.id})",
                )
                null -> throw IOException(
                    "RabbitMQ channel closed before confirm for event '${record.eventType}' (id=${record.id})",
                    shutdownSignal.get(),
                )
            }
        }
    }

    @PreDestroy
    fun closeConnection() {
        synchronized(connectionLock) {
            val conn = sharedConnection
            sharedConnection = null
            if (conn != null && conn.isOpen) {
                try {
                    conn.close()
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
                this.host = this@RabbitMqEventPublisher.host
                this.port = this@RabbitMqEventPublisher.port
                this.username = this@RabbitMqEventPublisher.username
                this.password = this@RabbitMqEventPublisher.password
                this.virtualHost = this@RabbitMqEventPublisher.virtualHost
                this.connectionTimeout = connectTimeoutMs
                this.handshakeTimeout = connectTimeoutMs
                this.isAutomaticRecoveryEnabled = true
                if (tlsEnabled) {
                    useSslProtocol(SSLContext.getDefault())
                    enableHostnameVerification()
                }
            }
            val created = factory.newConnection("encounter-outbox-publisher")
            sharedConnection = created
            return created
        }
    }

    private enum class ConfirmOutcome {
        ACK,
        NACK,
    }

    companion object {
        private const val PERSISTENT_DELIVERY_MODE = 2
        private val LOGGER = Logger.getLogger(RabbitMqEventPublisher::class.java)
    }
}
