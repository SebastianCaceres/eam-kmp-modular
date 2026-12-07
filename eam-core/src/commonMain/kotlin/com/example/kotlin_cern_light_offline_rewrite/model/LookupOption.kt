package com.example.kotlin_cern_light_offline_rewrite.model

import kotlinx.serialization.Serializable

@Serializable
data class LookupOption(
    val code: String,
    val description: String,
    val extra: String? = null
)
