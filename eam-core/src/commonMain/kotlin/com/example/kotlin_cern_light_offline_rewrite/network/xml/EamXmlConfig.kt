package com.example.kotlin_cern_light_offline_rewrite.network.xml

import nl.adaptivity.xmlutil.serialization.XML

val eamXml = XML.v1 {
    indentString = "  "
    repairNamespaces = true
    policy {
        ignoreUnknownChildren()
    }
}
