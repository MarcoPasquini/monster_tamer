package it.uni.monstertamer.collection.adapter.outbound.persistence.mapper

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import it.uni.monstertamer.collection.application.port.outbound.OperationPayloadCodec
import jakarta.enterprise.context.ApplicationScoped
import java.security.MessageDigest

@ApplicationScoped
class JacksonOperationPayloadCodec(
    private val objectMapper: ObjectMapper,
) : OperationPayloadCodec {
    private val fingerprintMapper: ObjectMapper = objectMapper.copy()
        .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
        .configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false)

    override fun fingerprint(payload: Any): String {
        val json = fingerprintMapper.writeValueAsBytes(payload)
        val digest = MessageDigest.getInstance("SHA-256").digest(json)
        return digest.joinToString("") { "%02x".format(it) }
    }

    override fun <T> serialize(value: T): String = objectMapper.writeValueAsString(value)

    override fun <T> deserialize(json: String, targetType: Class<T>): T = objectMapper.readValue(json, targetType)
}
