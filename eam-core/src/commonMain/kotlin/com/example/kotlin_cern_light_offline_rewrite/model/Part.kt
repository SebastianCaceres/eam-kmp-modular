package com.example.kotlin_cern_light_offline_rewrite.model

import kotlinx.serialization.Serializable

@Serializable
data class Part(
    val code: String,
    val description: String,
    val organization: String = "",
    val partClass: String? = null,
    val commodityCode: String? = null,
    val trackingType: String = "STOCK", // STOCK, LOT, ASSET
    val trackByAsset: Boolean = false,
    val uom: String = "EA",
    val onHandQty: Double = 0.0,
    val reorderPoint: Double = 0.0,
    val storeCode: String? = null,
    val binCode: String? = null,
    val materialSpec: String? = null
) {
    // TODO: reconcile field partClass/classCode, trackingType/trackingMethod
    val classCode: String? get() = partClass
    val trackingMethod: String get() = trackingType
}

@Serializable
data class PartLot(
    val lotCode: String,
    val partCode: String,
    val description: String = "",
    val organization: String = "",
    val quantity: Double = 0.0,
    val statusCode: String = "A",
    val statusDesc: String = "Available",
    val expirationDate: String? = null,
    val manufacturerLot: String? = null
)

@Serializable
data class PartAssociated(
    val partCode: String,
    val description: String,
    val quantity: Double,
    val uom: String = "EA",
    val equipmentCode: String? = null,
    val associationEntity: String = "A"
)
