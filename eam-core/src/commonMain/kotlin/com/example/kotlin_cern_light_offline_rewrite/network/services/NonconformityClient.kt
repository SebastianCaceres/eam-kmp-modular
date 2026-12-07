package com.example.kotlin_cern_light_offline_rewrite.network.services

import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.NcrObservation
import com.example.kotlin_cern_light_offline_rewrite.model.NonConformity
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toAddNonconformityRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toAddObservationRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toNcrObservationDomain
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toNonConformityDomain
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamSoapTransport

/**
 * Client for Infor EAM Non-Conformities (NCR) and NCR Observations:
 * - Create Non-Conformity (MP3397_AddNonconformity_001)
 * - Create NCR Observation (MP3442_AddNonconformityObservation_001)
 * - Query NCRs via Grid (OSNCHD)
 * - Query NCR Observations via Grid (OSNCHD_OBS)
 */
class NonconformityClient(
    val transport: EamSoapTransport,
    val gridEngine: GridEngineClient = GridEngineClient(transport)
) {
    suspend fun saveNcr(context: InforContext, ncr: NonConformity): Boolean {
        val req = ncr.toAddNonconformityRequest(context)
        val envelope = transport.buildSoapEnvelope(context, req)
        return transport.postSoap(context, soapAction = "MP3397_AddNonconformity_001", xmlBody = envelope) != null
    }

    suspend fun saveNcr(ncr: NonConformity): Boolean =
        saveNcr(transport.currentContext(), ncr)

    suspend fun saveNcrObservation(context: InforContext, obs: NcrObservation): Boolean {
        val req = obs.toAddObservationRequest(context)
        val envelope = transport.buildSoapEnvelope(context, req)
        return transport.postSoap(context, soapAction = "MP3442_AddNonconformityObservation_001", xmlBody = envelope) != null
    }

    suspend fun saveNcrObservation(obs: NcrObservation): Boolean =
        saveNcrObservation(transport.currentContext(), obs)

    suspend fun fetchNcrs(
        context: InforContext,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<NonConformity> {
        return gridEngine.fetchGenericGrid("OSNCHD", cursorPosition, rowCount, filters).map { map ->
            map.toNonConformityDomain()
        }
    }

    suspend fun fetchNcrs(
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<NonConformity> =
        fetchNcrs(transport.currentContext(), cursorPosition, rowCount, filters)

    suspend fun fetchNcrObservations(context: InforContext, ncrCode: String): List<NcrObservation> {
        val fallbackUser = context.credentials?.username ?: ""
        return gridEngine.fetchGenericGrid("OSNCHD_OBS", 1, 100, mapOf("nonconformity" to ncrCode))
            .mapIndexed { idx, map ->
                map.toNcrObservationDomain(ncrCode = ncrCode, fallbackUser = fallbackUser, idx = idx)
            }
    }

    suspend fun fetchNcrObservations(ncrCode: String): List<NcrObservation> =
        fetchNcrObservations(transport.currentContext(), ncrCode)
}
