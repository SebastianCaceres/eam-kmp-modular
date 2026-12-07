package com.example.kotlin_cern_light_offline_rewrite.network.adapters

import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.Part
import com.example.kotlin_cern_light_offline_rewrite.model.PartAssociated
import com.example.kotlin_cern_light_offline_rewrite.model.PartLot
import com.example.kotlin_cern_light_offline_rewrite.model.PartUsageEntry
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamAmount
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamQuantity
import net.datastream.schemas.mp_entities.issuereturntransaction_001.kt.IssueReturnTransaction
import net.datastream.schemas.mp_entities.issuereturntransactionline_001.kt.IssueReturnTransactionLine
import net.datastream.schemas.mp_entities.issuereturntransactionline_001.kt.IssueReturnTransactionLines
import net.datastream.schemas.mp_entities.partsassociated_001.kt.PartsAssociated
import net.datastream.schemas.mp_fields.kt.ACTIVITYCODE
import net.datastream.schemas.mp_fields.kt.ACTIVITYID
import net.datastream.schemas.mp_fields.kt.NOUNType
import net.datastream.schemas.mp_fields.kt.PARTASSOCIATEDIDType
import net.datastream.schemas.mp_fields.kt.PARTIDType
import net.datastream.schemas.mp_fields.kt.STOREIDType
import net.datastream.schemas.mp_fields.kt.TRANSACTIONIDType
import net.datastream.schemas.mp_fields.kt.TRANSACTIONLINEID
import net.datastream.schemas.mp_fields.kt.VERBType
import net.datastream.schemas.mp_fields.kt.WOIDType
import net.datastream.schemas.mp_functions.mp0220_001.kt.MP0220AddIssueReturnTransaction001
import net.datastream.schemas.mp_functions.mp0612_001.kt.MP0612AddPartsAssociated001

fun PartAssociated.toAddPartsAssociatedRequest(
    @Suppress("UNUSED_PARAMETER") context: InforContext
): MP0612AddPartsAssociated001 = MP0612AddPartsAssociated001(
    partsAssociated = PartsAssociated(
        partassociatedid = PARTASSOCIATEDIDType(partassociatedpk = "0"),
        partassociatedcode = equipmentCode ?: "",
        entity = "EQUIP",
        partid = PARTIDType(partcode = partCode),
        partquantity = eamQuantity(quantity.toString()),
        partassociatedtype = "EQUIP",
        uomcode = uom
    ),
    verb = VERBType.ADD,
    noun = NOUNType.PARTS_ASSOCIATED
)

fun PartUsageEntry.toAddIssueReturnRequest(
    @Suppress("UNUSED_PARAMETER") context: InforContext
): MP0220AddIssueReturnTransaction001 = MP0220AddIssueReturnTransaction001(
    issueReturnTransaction = IssueReturnTransaction(
        transactionid = TRANSACTIONIDType(transactioncode = ""),
        issuereturntype = transactionType,
        activityid = ACTIVITYID(
            workorderid = WOIDType(jobnum = workOrderCode),
            activitycode = ACTIVITYCODE(value = activityCode.toLongOrNull())
        ),
        storeid = STOREIDType(storecode = storeCode),
        issueReturnTransactionLines = IssueReturnTransactionLines(
            issueReturnTransactionLine = listOf(
                IssueReturnTransactionLine(
                    transactionlineid = TRANSACTIONLINEID(
                        transactionid = TRANSACTIONIDType(transactioncode = ""),
                        transactionlinenum = 1L
                    ),
                    partid = PARTIDType(partcode = partCode),
                    transactionquantity = eamAmount(quantity.toString()),
                    bin = bin.takeIf { it.isNotBlank() },
                    lot = lotCode?.takeIf { it.isNotBlank() }
                )
            )
        )
    ),
    verb = VERBType.ADD,
    noun = NOUNType.ISSUE_RETURN_TRANSACTION
)

fun Map<String, String>.toPartDomain(
    @Suppress("UNUSED_PARAMETER") defaultOrg: String
): Part = Part(
    code = this["partcode"] ?: this["par_code"] ?: "UNKNOWN",
    description = this["description"] ?: this["par_desc"] ?: "",
    partClass = this["class"] ?: this["par_class"],
    commodityCode = this["commodity"] ?: this["par_comcode"],
    trackingType = this["trackingtype"] ?: this["par_tracktype"] ?: "STOCK",
    uom = this["uom"] ?: this["par_uom"] ?: "EA"
)

fun Map<String, String>.toPartLotDomain(
    @Suppress("UNUSED_PARAMETER") defaultOrg: String
): PartLot = PartLot(
    lotCode = this["lotcode"] ?: this["lot_code"] ?: "UNKNOWN",
    partCode = this["partcode"] ?: this["lot_part"] ?: "",
    description = this["description"] ?: this["lot_desc"] ?: "",
    quantity = (this["qty"] ?: this["quantity"] ?: "0").toDoubleOrNull() ?: 0.0,
    statusCode = this["status"] ?: this["lot_status"] ?: "A"
)

fun Map<String, String>.toPartAssociatedDomain(equipmentCode: String): PartAssociated = PartAssociated(
    equipmentCode = equipmentCode,
    partCode = this["partcode"] ?: this["part"] ?: "UNKNOWN",
    quantity = (this["qty"] ?: this["quantity"] ?: "1").toDoubleOrNull() ?: 1.0,
    uom = this["uom"] ?: "EA",
    description = this["description"] ?: this["partdesc"] ?: ""
)
