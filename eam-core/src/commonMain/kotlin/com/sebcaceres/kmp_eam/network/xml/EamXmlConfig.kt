package com.sebcaceres.kmp_eam.network.xml

import nl.adaptivity.xmlutil.serialization.XML

val eamXml = XML.v1 {
    indentString = "  "
    repairNamespaces = true
    policy {
        ignoreUnknownChildren()
    }
}
