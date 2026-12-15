package it.uni.monstertamer.bff.adapter.outbound.rest.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamProblemDto(
    val code: String? = null,
    val detail: String? = null,
    val title: String? = null,
    val status: Int? = null,
)
