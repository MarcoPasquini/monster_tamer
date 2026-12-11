package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.exception.CollectionPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.InvalidIdempotencyKeyException
import java.security.MessageDigest
import java.util.UUID

internal object PurchaseRequestSupport {
    private val IDEMPOTENCY_KEY_PATTERN = Regex("[A-Za-z0-9._~-]{1,128}")
    private val CANONICAL_UUID_PATTERN = Regex(
        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}",
    )
    private val OWNERSHIP_REJECTION_CODES = setOf("OWNERSHIP_VIOLATION", "MONSTER_NOT_FOUND")
    private val DEFINITIVE_REJECTION_STATUSES = setOf(400, 404, 409, 422)

    fun parseIdempotencyKey(raw: String?): String =
        raw?.trim()?.takeIf(IDEMPOTENCY_KEY_PATTERN::matches)
            ?: throw InvalidIdempotencyKeyException()

    fun parseCanonicalUuid(raw: String?, onInvalid: () -> Nothing): UUID {
        val text = raw?.trim()?.takeIf(CANONICAL_UUID_PATTERN::matches) ?: onInvalid()
        return try {
            UUID.fromString(text)
        } catch (_: IllegalArgumentException) {
            onInvalid()
        }
    }

    fun sha256Hex(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { it.toUByte().toString(16).padStart(2, '0') }

    fun isServiceAuthRejection(exception: CollectionPurchaseRejectedException): Boolean =
        exception.status == 401 ||
            (exception.status == 403 && exception.code !in OWNERSHIP_REJECTION_CODES)

    fun isDefinitivePurchaseRejection(exception: CollectionPurchaseRejectedException): Boolean =
        !isServiceAuthRejection(exception) &&
            (exception.status in DEFINITIVE_REJECTION_STATUSES || exception.code in OWNERSHIP_REJECTION_CODES)
}
