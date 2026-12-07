package com.example.kotlin_cern_light_offline_rewrite.network.adapters

import com.example.kotlin_cern_light_offline_rewrite.model.EntityComment
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import net.datastream.schemas.mp_fields.kt.CLASSIDType
import net.datastream.schemas.mp_fields.kt.COMMENTType
import net.datastream.schemas.mp_fields.kt.ENTITYCOMMENTIDType
import net.datastream.schemas.mp_fields.kt.LANGUAGEIDType
import net.datastream.schemas.mp_fields.kt.NOUNType
import net.datastream.schemas.mp_fields.kt.ORGANIZATIONIDType
import net.datastream.schemas.mp_fields.kt.TYPEType
import net.datastream.schemas.mp_fields.kt.VERBType
import net.datastream.schemas.mp_functions.gridrequest.kt.ANDOR
import net.datastream.schemas.mp_functions.gridrequest.kt.GRID
import net.datastream.schemas.mp_functions.gridrequest.kt.GRIDTYPE
import net.datastream.schemas.mp_functions.gridrequest.kt.GRIDTYPEType
import net.datastream.schemas.mp_functions.gridrequest.kt.LOV
import net.datastream.schemas.mp_functions.gridrequest.kt.LOV_LOVPARAMETERS
import net.datastream.schemas.mp_functions.gridrequest.kt.LOV_LOVPARAMETERS_LOVPARAMETER
import net.datastream.schemas.mp_functions.gridrequest.kt.MULTIADDONFILTERS
import net.datastream.schemas.mp_functions.gridrequest.kt.MULTIADDONFILTERS_MADDONFILTER
import net.datastream.schemas.mp_functions.mp0108_001.kt.CommentsReq
import net.datastream.schemas.mp_functions.mp0108_001.kt.MP0108GetComments001
import net.datastream.schemas.mp_functions.mp0109_001.kt.MP0109AddComments001
import net.datastream.schemas.mp_functions.mp0118_getgridheaderdata_001.kt.FUNCTIONREQUESTINFO
import net.datastream.schemas.mp_functions.mp0118_getgridheaderdata_001.kt.FUNCTIONREQUESTTYPE
import net.datastream.schemas.mp_functions.mp0118_getgridheaderdata_001.kt.MP0118GetGridHeaderData001
import net.datastream.schemas.mp_functions.mp9501_001.kt.CUSTOMFIELDREQ
import net.datastream.schemas.mp_functions.mp9501_001.kt.MP9501GetCustomFields001

private fun defaultUserFunctionForGrid(gridName: String): String = when (gridName.uppercase()) {
    "LVMRCS", "LVWRSTDRP", "LVGROUPWOTYPE", "LVJBPR", "LVSTWO", "LVPARENTWO",
    "LVCSTC", "LVTRADE", "LVTASK", "LVPERS", "LVISSUEBIN", "LVRETURNBIN",
    "LVIRLOT", "LVLOT", "ISFIND", "LVALLCODES", "LVUSERRESPONSIBILITIES",
    "LVNAOPTIONS", "LVCLAS" -> "WSJOBS"
    "LVCAT", "LVMFG", "LVMANU", "LVOBJL_EQ", "LVLOC", "LVOBJL", "BSAUTH_HDR" -> "OSOBJA"
    "LVUOM", "LVUOMS", "LVTRACK", "LVCOMM", "LVBINALL", "LVPARTCAT" -> "SSPART"
    "LVIRSTOR", "LVIRPART" -> "SSISSU"
    "BSUCOD_HDR" -> "BSUCOD"
    else -> gridName
}

private fun isLovParameterKey(key: String): Boolean =
    key.startsWith("param.", ignoreCase = true) ||
        key.startsWith("parameter.", ignoreCase = true) ||
        key.startsWith("control.", ignoreCase = true)

fun toGridHeaderDataRequest(
    @Suppress("UNUSED_PARAMETER") context: InforContext,
    gridName: String,
    cursorPosition: Int = 1,
    rowCount: Int = 100,
    filters: Map<String, String> = emptyMap(),
    gridType: String = "LIST",
    userFunctionName: String? = null
): MP0118GetGridHeaderData001 {
    val lovParams = filters.entries.filter { (key, _) -> isLovParameterKey(key) }
    val columnFilters = filters.entries.filter { (key, _) -> !isLovParameterKey(key) }
    val isLov = gridType.equals("LOV", ignoreCase = true) || lovParams.isNotEmpty()
    val resolvedUfn = userFunctionName?.takeIf { it.isNotBlank() } ?: defaultUserFunctionForGrid(gridName)

    return MP0118GetGridHeaderData001(
        functionrequestinfo = FUNCTIONREQUESTINFO(
            grid = GRID(
                gridname = gridName,
                userfunctionname = resolvedUfn,
                numberofrowsfirstreturned = rowCount.toString(),
                cursorposition = cursorPosition.toString(),
                terseresponse = "true",
                localizeresult = "false"
            ),
            multiaddonfilters = columnFilters.takeIf { it.isNotEmpty() }?.let { entries ->
                MULTIADDONFILTERS(
                    maddonfilter = entries.mapIndexed { idx, (col, value) ->
                        MULTIADDONFILTERS_MADDONFILTER(
                            aliasname = col,
                            operator = "CONTAINS",
                            value = value,
                            seqnum = idx.toString(),
                            joiner = ANDOR.AND
                        )
                    }
                )
            },
            gridtype = GRIDTYPE(type = if (isLov) GRIDTYPEType.LOV else GRIDTYPEType.LIST),
            lov = lovParams.takeIf { it.isNotEmpty() }?.let { entries ->
                LOV(
                    lovparameters = LOV_LOVPARAMETERS(
                        lovparameter = entries.map { (key, value) ->
                            LOV_LOVPARAMETERS_LOVPARAMETER(aliasname = key, type = "VARCHAR", value = value)
                        }
                    )
                )
            },
            requesttype = if (isLov) FUNCTIONREQUESTTYPE.LOV_HEAD_DATA_STORED else FUNCTIONREQUESTTYPE.LIST_HEAD_DATA_STORED
        )
    )
}

fun toGetCustomFieldsRequest(
    context: InforContext,
    entity: String,
    classCode: String
): MP9501GetCustomFields001 {
    val orgCode = context.resolveOrganization("")
    val orgXml = if (orgCode.isNotBlank()) ORGANIZATIONIDType(organizationcode = orgCode) else null
    val classOrgCode = context.organizationCode?.takeIf { it.isNotBlank() } ?: "*"

    return MP9501GetCustomFields001(
        customfieldreq = CUSTOMFIELDREQ(
            entityname = entity,
            organizationid = orgXml,
            classid = CLASSIDType(
                classcode = classCode,
                organizationid = ORGANIZATIONIDType(organizationcode = classOrgCode)
            )
        ),
        verb = VERBType.GET,
        noun = NOUNType.CUSTOM_FIELDS
    )
}

fun EntityComment.toAddCommentRequest(
    @Suppress("UNUSED_PARAMETER") context: InforContext
): MP0109AddComments001 = MP0109AddComments001(
    comment = COMMENTType(
        entitycommentid = ENTITYCOMMENTIDType(
            entity = entityType,
            commenttype = TYPEType(typecode = "*"),
            entitykeycode = entityCode,
            languageid = LANGUAGEIDType(languagecode = "EN")
        ),
        commenttext = text,
        print = "+"
    ),
    verb = VERBType.ADD,
    noun = NOUNType.COMMENTS
)

fun toGetCommentsRequest(
    @Suppress("UNUSED_PARAMETER") context: InforContext,
    entityType: String,
    entityCode: String
): MP0108GetComments001 = MP0108GetComments001(
    commentsReq = CommentsReq(
        entity = entityType,
        commenttype = TYPEType(typecode = "*"),
        entitykeycode = entityCode
    ),
    verb = VERBType.GET,
    noun = NOUNType.COMMENTS
)
