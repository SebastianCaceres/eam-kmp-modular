package com.sebcaceres.kmp_eam.model

import kotlinx.serialization.Serializable

@Serializable
data class LookupOption(
    val code: String,
    val description: String,
    val extra: String? = null
)
