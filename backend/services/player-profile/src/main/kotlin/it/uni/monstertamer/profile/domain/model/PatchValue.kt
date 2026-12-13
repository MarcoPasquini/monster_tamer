package it.uni.monstertamer.profile.domain.model

sealed interface PatchValue<out T> {
    data object Absent : PatchValue<Nothing>
    data class Present<T>(val value: T) : PatchValue<T>
}
