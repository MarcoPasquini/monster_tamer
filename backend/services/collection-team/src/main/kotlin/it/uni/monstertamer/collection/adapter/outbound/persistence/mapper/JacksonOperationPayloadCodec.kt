package it.uni.monstertamer.collection.adapter.outbound.persistence.mapper

import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.ObjectWriter
import tools.jackson.databind.SerializationFeature
import tools.jackson.databind.cfg.DateTimeFeature
import it.uni.monstertamer.collection.application.port.outbound.OperationPayloadCodec
import jakarta.enterprise.context.ApplicationScoped
import java.security.MessageDigest

@ApplicationScoped
class JacksonOperationPayloadCodec(
    private val objectMapper: ObjectMapper,
) : OperationPayloadCodec {
    private val fingerprintWriter: ObjectWriter = objectMapper.writer()
        .with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
        .without(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)

    override fun fingerprint(payload: Any): String {
        val json = fingerprintWriter.writeValueAsBytes(payload)
        val digest = MessageDigest.getInstance("SHA-256").digest(json)
        return digest.joinToString("") { "%02x".format(it) }
    }

    override fun <T> serialize(value: T): String = objectMapper.writeValueAsString(value)

    override fun <T> deserialize(json: String, targetType: Class<T>): T = objectMapper.readValue(json, targetType)
}
