package com.example.kotlin_cern_light_offline_rewrite.network.xml

import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer
import nl.adaptivity.xmlutil.serialization.XmlElement
import nl.adaptivity.xmlutil.serialization.XmlSerialName

private const val NS_SOAP_ENV = "http://schemas.xmlsoap.org/soap/envelope/"
private const val NS_WSSE = "http://schemas.xmlsoap.org/ws/2002/04/secext"
private const val NS_HDR = "http://schemas.datastream.net/MP_functions"

@Serializable
@XmlSerialName("Envelope", NS_SOAP_ENV, "soapenv")
data class EamSoapEnvelope<T>(
    @XmlElement(true)
    @XmlSerialName("Header", NS_SOAP_ENV, "soapenv")
    val header: EamSoapHeaderXml? = null,

    @XmlElement(true)
    @XmlSerialName("Body", NS_SOAP_ENV, "soapenv")
    val body: EamSoapBodyXml<T>
)

@Serializable
@XmlSerialName("Header", NS_SOAP_ENV, "soapenv")
data class EamSoapHeaderXml(
    @XmlElement(true)
    @XmlSerialName("Security", NS_WSSE, "wsse")
    val security: WsseSecurityXml? = null,

    @XmlElement(true)
    @XmlSerialName("Session", NS_HDR, "hdr")
    val session: EamSessionXml? = null,

    @XmlElement(true)
    @XmlSerialName("Organization", NS_HDR, "hdr")
    val organization: String? = null,

    @XmlElement(true)
    @XmlSerialName("Tenant", NS_HDR, "hdr")
    val tenant: String? = null,

    @XmlElement(true)
    @XmlSerialName("SessionScenario", NS_HDR, "hdr")
    val sessionScenario: String? = null
)

@Serializable
@XmlSerialName("Security", NS_WSSE, "wsse")
data class WsseSecurityXml(
    @XmlElement(true)
    @XmlSerialName("UsernameToken", NS_WSSE, "wsse")
    val usernameToken: WsseUsernameTokenXml
)

@Serializable
@XmlSerialName("UsernameToken", NS_WSSE, "wsse")
data class WsseUsernameTokenXml(
    @XmlElement(true)
    @XmlSerialName("Username", NS_WSSE, "wsse")
    val username: String,

    @XmlElement(true)
    @XmlSerialName("Password", NS_WSSE, "wsse")
    val password: String
)

@Serializable
@XmlSerialName("Session", NS_HDR, "hdr")
data class EamSessionXml(
    @XmlElement(true)
    @XmlSerialName("sessionId", "", "")
    val sessionId: String
)

@Serializable
@XmlSerialName("Body", NS_SOAP_ENV, "soapenv")
data class EamSoapBodyXml<T>(
    val content: T
)

inline fun <reified T> createSoapEnvelopeXml(
    content: T,
    header: EamSoapHeaderXml? = null
): String = eamXml.encodeToString(
    EamSoapEnvelope.serializer(serializer<T>()),
    EamSoapEnvelope(
        header = header,
        body = EamSoapBodyXml(content)
    )
)
