package com.example.kotlin_cern_light_offline_rewrite.network.xml

import net.datastream.schemas.mp_fields.kt.ORGANIZATIONIDType
import org.openapplications.oagis_segments.kt.AMOUNT
import org.openapplications.oagis_segments.kt.DATETIME
import org.openapplications.oagis_segments.kt.DATETIMEqual
import org.openapplications.oagis_segments.kt.QUANTITY

/**
 * Canonical construction helpers for the Infor EAM / OAGIS complex value types
 * (`os:DATETIME`, `os:QUANTITY`, `os:AMOUNT`).
 *
 * The generated types model the official oagis_segments.xsd complex structures
 * (YEAR/MONTH/DAY/HOUR/MINUTE/SECOND/SUBSECOND/TIMEZONE children with a required
 * `qualifier` attribute; VALUE/NUMOFDEC/SIGN/UOM|CURRENCY/DRCR children). These
 * helpers mirror the wire conventions of the production CERN eam-light backend
 * (`ch.cern.eam.wshub.core.tools.DataTypeTools`):
 *  - DATETIME  : decomposed calendar fields, SUBSECOND = 0, TIMEZONE = "UTC",
 *                qualifier = OTHER
 *  - QUANTITY  : VALUE = abs(value), NUMOFDEC = decimals, SIGN = +/-,
 *                UOM = "default", qualifier = OTHER
 *  - AMOUNT    : VALUE = abs(value), NUMOFDEC = decimals, SIGN = +/-,
 *                CURRENCY = "default", DRCR = "C", qualifier = OTHER
 */
private val EAM_DATE_REGEX = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})""")

/** Splits a leading `yyyy-MM-dd` prefix out of a date string, if present. */
fun parseEamDateParts(date: String): Triple<String, String, String>? {
    val match = EAM_DATE_REGEX.find(date.trim()) ?: return null
    val (y, m, d) = match.destructured
    return Triple(y, m.padStart(2, '0'), d.padStart(2, '0'))
}

/**
 * Builds the canonical OAGIS DATETIME complex value from a `yyyy-MM-dd[...]`
 * date string. Unparseable input falls back to epoch (1970-01-01 00:00:00 UTC)
 * so that canonical-required fields stay populated; callers pass already
 * defaulted date strings.
 */
fun eamDateTime(
    date: String,
    hour: String = "00",
    minute: String = "00",
    second: String = "00"
): DATETIME {
    val (year, month, day) = parseEamDateParts(date) ?: Triple("1970", "01", "01")
    return DATETIME(
        year = year,
        month = month,
        day = day,
        hour = hour.padStart(2, '0'),
        minute = minute.padStart(2, '0'),
        second = second.padStart(2, '0'),
        subsecond = "0",
        timezone = "UTC",
        qualifier = DATETIMEqual.OTHER
    )
}

/** Builds the canonical OAGIS QUANTITY complex value. */
fun eamQuantity(value: String, uom: String = "default"): QUANTITY {
    val trimmed = value.trim()
    val negative = trimmed.startsWith("-")
    val normalized = if (negative) trimmed.removePrefix("-") else trimmed
    val decimals = normalized.substringAfter('.', "").length
    return QUANTITY(
        value = normalized,
        numofdec = decimals.toString(),
        sign = if (negative) "-" else "+",
        uom = uom,
        qualifier = "OTHER"
    )
}

/** Builds the canonical OAGIS AMOUNT complex value. */
fun eamAmount(value: String): AMOUNT {
    val trimmed = value.trim()
    val negative = trimmed.startsWith("-")
    val normalized = if (negative) trimmed.removePrefix("-") else trimmed
    val decimals = normalized.substringAfter('.', "").length
    return AMOUNT(
        value = normalized,
        numofdec = decimals.toString(),
        sign = if (negative) "-" else "+",
        currency = "default",
        drcr = "C",
        qualifier = "OTHER"
    )
}

/** Builds the canonical `dsf:ORGANIZATIONID` complex value. */
fun eamOrganizationId(code: String): ORGANIZATIONIDType = ORGANIZATIONIDType(organizationcode = code)
