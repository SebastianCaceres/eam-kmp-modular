package com.sebcaceres.kmp_eam.network.adapters

import com.sebcaceres.kmp_eam.model.CustomFieldValue
import com.sebcaceres.kmp_eam.network.xml.eamQuantity
import net.datastream.schemas.mp_fields.kt.CLASSIDType
import net.datastream.schemas.mp_fields.kt.CODEDESCFIELD
import net.datastream.schemas.mp_fields.kt.CUSTOMFIELD
import net.datastream.schemas.mp_fields.kt.USERDEFINEDAREA

fun List<CustomFieldValue>.toWireUserDefinedArea(
    entity: String,
    classCode: String? = null
): USERDEFINEDAREA? {
    if (isEmpty()) return null
    // Canonical dsf:CUSTOMFIELD requires PROPERTYCODE, PROPERTYLABEL and CLASSID.
    return USERDEFINEDAREA(
        customfield = mapIndexed { idx, cf ->
            val type = cf.type.uppercase().ifBlank { "CHAR" }
            CUSTOMFIELD(
                propertycode = cf.code,
                propertylabel = cf.label.ifBlank { cf.code },
                classid = CLASSIDType(classcode = classCode.orEmpty()),
                index = (idx + 1).toLong(),
                entity = entity,
                type = type,
                changed = "true",
                textfield = if (type != "CODE") cf.value else null,
                codedescfield = if (type == "CODE") CODEDESCFIELD(codevalue = cf.value) else null,
                numberfield = if (type == "NUM") eamQuantity(cf.value.ifBlank { "0" }, uom = cf.uom ?: "default") else null
            )
        }
    )
}
