package com.example.kotlin_cern_light_offline_rewrite

import com.example.kotlin_cern_light_offline_rewrite.model.Activity
import com.example.kotlin_cern_light_offline_rewrite.model.AdditionalCost
import com.example.kotlin_cern_light_offline_rewrite.model.ChecklistFindingOption
import com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem
import com.example.kotlin_cern_light_offline_rewrite.model.CustomFieldValue
import com.example.kotlin_cern_light_offline_rewrite.model.Equipment
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentRevision
import com.example.kotlin_cern_light_offline_rewrite.model.Location
import com.example.kotlin_cern_light_offline_rewrite.model.NcrObservation
import com.example.kotlin_cern_light_offline_rewrite.model.NonConformity
import com.example.kotlin_cern_light_offline_rewrite.model.Part
import com.example.kotlin_cern_light_offline_rewrite.model.PartAssociated
import com.example.kotlin_cern_light_offline_rewrite.model.PartLot
import com.example.kotlin_cern_light_offline_rewrite.model.PartUsageEntry
import com.example.kotlin_cern_light_offline_rewrite.model.Position
import com.example.kotlin_cern_light_offline_rewrite.model.SystemEntity
import com.example.kotlin_cern_light_offline_rewrite.model.Watcher
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrderComment
import com.example.kotlin_cern_light_offline_rewrite.storage.OfflineStorage

/**
 * Isolated test fixtures for EAM Kotlin Multiplatform offline-first workflows.
 * Kept strictly in commonTest so production OfflineStorage starts organically empty.
 */
object TestDataFixtures {

    fun createSeededStorage(): OfflineStorage {
        val storage = OfflineStorage(persistToPlatform = false)

        // Locations (OSOBJL)
        storage.putLocations(
            listOf(
                Location(code = "LOC-BLDG-101", description = "Main Cooling Plant Building 101", department = "MECH", organization = "PLANT_01"),
                Location(code = "LOC-UTIL-01", description = "Utility Corridor Sector 1", department = "HVAC", organization = "PLANT_01"),
                Location(code = "LOC-01", description = "Central Utility Vault", department = "ELEC", organization = "PLANT_01")
            )
        )

        // Systems (OSOBJS)
        storage.putSystems(
            listOf(
                SystemEntity(code = "SYS-WATER-01", description = "Primary Demineralized Water Loop", location = "LOC-BLDG-101", department = "MECH", status = "I", organization = "PLANT_01", classCode = "COOLING"),
                SystemEntity(code = "SYS-HVAC-01", description = "Plant Ventilation & Exhaust System", location = "LOC-UTIL-01", department = "HVAC", status = "I", organization = "PLANT_01", classCode = "VENT"),
                SystemEntity(code = "SYS-01", description = "400V Auxiliary Distribution System", location = "LOC-01", department = "ELEC", status = "I", organization = "PLANT_01", classCode = "POWER")
            )
        )

        // Positions (OSOBJP)
        storage.putPositions(
            listOf(
                Position(code = "POS-PUMP-01", description = "Main Circulation Pump Bay 1", systemCode = "SYS-WATER-01", location = "LOC-BLDG-101", department = "MECH", status = "I", installedAssetCode = "EQP-MOTOR-01", organization = "PLANT_01", classCode = "PUMP_SLOT"),
                Position(code = "POS-FAN-01", description = "Utility Supply Fan Slot A", systemCode = "SYS-HVAC-01", location = "LOC-UTIL-01", department = "HVAC", status = "I", installedAssetCode = "EQP-FAN-01", organization = "PLANT_01", classCode = "FAN_SLOT"),
                Position(code = "POS-01", description = "Backup Switchgear Slot 01", systemCode = "SYS-01", location = "LOC-01", department = "ELEC", status = "I", installedAssetCode = "AST-01", organization = "PLANT_01")
            )
        )

        // Parts (SSPART) & Lots (SSLOT)
        storage.putParts(
            listOf(
                Part(code = "PRT-100", description = "Mechanical Shaft Seal Kit 50mm", organization = "PLANT_01", trackingType = "LOT", uom = "EA", onHandQty = 25.0, reorderPoint = 5.0, storeCode = "MAIN", binCode = "A-12"),
                Part(code = "PART-01", description = "SKF 6308 Deep Groove Ball Bearing", organization = "PLANT_01", trackingType = "LOT", uom = "EA", onHandQty = 10.0, reorderPoint = 4.0, storeCode = "MAIN", binCode = "B-03"),
                Part(code = "PART-02", description = "V-Belt SPB 2500", organization = "PLANT_01", trackingType = "STOCK", uom = "EA", onHandQty = 16.0, reorderPoint = 4.0, storeCode = "MAIN", binCode = "B-08"),
                Part(code = "PART-03", description = "PT100 Temperature Probe", organization = "PLANT_01", trackingType = "ASSET", trackByAsset = true, uom = "EA", onHandQty = 8.0, storeCode = "ELEC", binCode = "E-01"),
                Part(code = "PART-04", description = "EP-2 Bearing Grease Cartridge", organization = "PLANT_01", trackingType = "STOCK", uom = "KG", onHandQty = 30.0, storeCode = "MAIN", binCode = "C-04")
            )
        )

        storage.putPartLots(
            listOf(
                PartLot(lotCode = "LOT-A", partCode = "PRT-100", description = "Batch A High-Temp Seals", organization = "PLANT_01", quantity = 12.0, statusCode = "A", statusDesc = "Available", expirationDate = "2028-12-31"),
                PartLot(lotCode = "LOT-B-2026", partCode = "PART-01", description = "SKF 2026 Precision Batch", organization = "PLANT_01", quantity = 10.0, statusCode = "A", statusDesc = "Available", expirationDate = "2029-06-30")
            )
        )

        // Assets / Equipment (OSOBJA)
        val prtAssoc = PartAssociated(partCode = "PRT-100", description = "Mechanical Shaft Seal Kit 50mm", quantity = 2.0, uom = "EA", equipmentCode = "EQP-MOTOR-01")
        val eq1001Assoc = PartAssociated(partCode = "PART-01", description = "SKF 6308 Deep Groove Ball Bearing", quantity = 2.0, uom = "EA", equipmentCode = "EQ-1001")

        storage.putEquipmentList(
            listOf(
                Equipment(
                    code = "EQ-1001",
                    description = "Chilled Water Circulation Pump #1",
                    organization = "PLANT_01",
                    status = "I",
                    equipmentClass = "ROTATING",
                    category = "PUMP",
                    department = "MAINT",
                    location = "LOC-BLDG-101",
                    parentSystemCode = "SYS-WATER-01",
                    serialNumber = "SN-CW-1001",
                    manufacturer = "KSB",
                    model = "Etanorm 80-200",
                    associatedParts = listOf(eq1001Assoc),
                    customFields = listOf(
                        CustomFieldValue(code = "CF-FLOW", label = "Nominal Flow Rate", type = "NUM", value = "120", uom = "m3/h", revisionControlled = true),
                        CustomFieldValue(code = "CF-PRESS", label = "Max Operating Pressure", type = "NUM", value = "16", uom = "bar", revisionControlled = true)
                    )
                ),
                Equipment(
                    code = "EQP-01",
                    description = "Primary Cooling Compressor Unit 1",
                    organization = "PLANT_01",
                    status = "I",
                    equipmentClass = "ROTATING",
                    category = "PUMP",
                    department = "MECH",
                    location = "LOC-BLDG-101",
                    parentSystemCode = "SYS-WATER-01"
                ),
                Equipment(
                    code = "EQP-02",
                    description = "Redundant Standby Cooling Compressor Unit 2",
                    organization = "PLANT_01",
                    status = "I",
                    equipmentClass = "ROTATING",
                    department = "MECH",
                    location = "LOC-BLDG-101",
                    parentSystemCode = "SYS-WATER-01"
                ),
                Equipment(
                    code = "EQP-MOTOR-01",
                    description = "Drive Motor 75kW Centrifugal Pump",
                    organization = "PLANT_01",
                    status = "I",
                    equipmentClass = "ELECTRICAL",
                    department = "MAINT",
                    location = "LOC-BLDG-101",
                    parentCode = "POS-PUMP-01",
                    parentPositionCode = "POS-PUMP-01",
                    parentSystemCode = "SYS-WATER-01",
                    associatedParts = listOf(prtAssoc),
                    customFields = listOf(
                        CustomFieldValue(code = "CF-POWER", label = "Rated Power", type = "NUM", value = "75", uom = "kW", revisionControlled = true)
                    )
                ),
                Equipment(
                    code = "EQP-FAN-01",
                    description = "Supply Air Fan Assembly 45kW",
                    organization = "PLANT_01",
                    status = "I",
                    equipmentClass = "ROTATING",
                    department = "HVAC",
                    location = "LOC-UTIL-01",
                    parentCode = "POS-FAN-01",
                    parentPositionCode = "POS-FAN-01",
                    parentSystemCode = "SYS-HVAC-01"
                ),
                Equipment(
                    code = "AST-01",
                    description = "400V Breaker Panel Module A",
                    organization = "PLANT_01",
                    status = "I",
                    equipmentClass = "ELECTRICAL",
                    department = "ELEC",
                    location = "LOC-01",
                    parentCode = "POS-01",
                    parentPositionCode = "POS-01",
                    parentSystemCode = "SYS-01"
                ),
                Equipment(
                    code = "AST-02",
                    description = "Spare Breaker Panel Module B",
                    organization = "PLANT_01",
                    status = "I",
                    equipmentClass = "ELECTRICAL",
                    department = "ELEC",
                    location = "LOC-01"
                )
            )
        )

        // Equipment Revisions (OSEQRV)
        storage.saveEquipmentRevision(
            EquipmentRevision(
                revisionCode = "REV-0901",
                equipmentCode = "EQ-1001",
                organization = "PLANT_01",
                description = "Initial pump commissioning baseline",
                statusCode = "A",
                statusDesc = "Approved",
                revisionDate = "2026-10-01",
                approvedBy = "ADMIN",
                customFields = listOf(CustomFieldValue("CF-FLOW", "Nominal Flow Rate", "NUM", "120", "m3/h", true))
            ),
            recordMutation = false
        )

        // Work Orders (WSJOBS)
        val findingsList = listOf(
            ChecklistFindingOption("OK", "Within nominal tolerance"),
            ChecklistFindingOption("LEAK", "Minor seal weepage detected"),
            ChecklistFindingOption("VIB", "Excessive bearing vibration")
        )

        storage.putWorkOrders(
            listOf(
                WorkOrder(
                    code = "100001",
                    description = "Annual Pump & Bearing Preventive Inspection",
                    equipmentCode = "EQ-1001",
                    equipmentDesc = "Chilled Water Circulation Pump #1",
                    department = "MAINT",
                    locationCode = "LOC-BLDG-101",
                    status = "R",
                    statusDesc = "R - Released",
                    type = "PM",
                    priority = "URGENT",
                    scheduledStart = "2026-11-18",
                    organization = "PLANT_01",
                    assignedTo = "ADMIN",
                    watchers = listOf(Watcher("ADMIN", "EAM Administrator")),
                    comments = listOf(WorkOrderComment(1, "Baseline inspection scheduled during shutdown window.", "ADMIN", "2026-11-15")),
                    additionalCosts = listOf(
                        AdditionalCost("ACO-101", "100001", "10", "MECH", "Alignment laser calibration tooling", "TOOL", "Tooling", 1.0, 150.0, "2026-11-16")
                    ),
                    partUsages = listOf(
                        PartUsageEntry("PU-101", "100001", "10", "ISSUE", "MAIN", "B-03", "PART-01", "SKF 6308", "LOT-B-2026", "EQ-1001", 1.0, "EA", "2026-11-16")
                    ),
                    customFields = listOf(CustomFieldValue("CF-PERMIT", "Work Permit ID", "CHAR", "WP-2026-884")),
                    activities = listOf(
                        Activity(
                            activityCode = "10",
                            description = "Mechanical Inspection & Vibration Check",
                            trade = "MECH",
                            estimatedHours = 2.5,
                            bookedHours = 1.0,
                            checklists = listOf(
                                ChecklistItem(10, "Verify lockout/tagout isolation completed", type = "01", required = true, equipmentCode = "EQ-1001"),
                                ChecklistItem(20, "Confirm shaft coupling alignment within spec", type = "02", required = true, equipmentCode = "EQ-1001"),
                                ChecklistItem(30, "Record visual inspection finding on mechanical seal", type = "03", possibleFindings = findingsList, equipmentCode = "EQ-1001"),
                                ChecklistItem(40, "Measure bearing housing temperature", type = "04", uom = "°C", equipmentCode = "EQ-1001")
                            )
                        )
                    )
                ),
                WorkOrder(
                    code = "WO-1001",
                    description = "Drive Motor 75kW Lubrication & Seal Check",
                    equipmentCode = "EQP-MOTOR-01",
                    equipmentDesc = "Drive Motor 75kW Centrifugal Pump",
                    department = "MAINT",
                    locationCode = "LOC-BLDG-101",
                    status = "R",
                    statusDesc = "R - Released",
                    type = "PM",
                    priority = "H",
                    scheduledStart = "2026-11-18",
                    organization = "PLANT_01",
                    assignedTo = "ADMIN",
                    activities = listOf(
                        Activity(
                            activityCode = "10",
                            description = "Motor & Seal Inspection",
                            trade = "ELEC",
                            estimatedHours = 1.5,
                            checklists = listOf(
                                ChecklistItem(10, "Check winding insulation resistance", type = "04", uom = "MOhm", equipmentCode = "EQP-MOTOR-01"),
                                ChecklistItem(20, "Inspect cooling fan shroud clearance", type = "01", required = true, equipmentCode = "EQP-MOTOR-01"),
                                ChecklistItem(30, "Log motor terminal finding", type = "03", possibleFindings = findingsList, equipmentCode = "EQP-MOTOR-01")
                            )
                        )
                    )
                ),
                WorkOrder(
                    code = "WO-1002",
                    description = "Tunnel Supply Fan Filter Replacement",
                    equipmentCode = "EQP-FAN-01",
                    equipmentDesc = "Supply Air Fan Assembly 45kW",
                    department = "HVAC",
                    locationCode = "LOC-UTIL-01",
                    status = "W",
                    statusDesc = "W - Work in Progress",
                    type = "CORR",
                    priority = "M",
                    organization = "PLANT_01",
                    assignedTo = "TECH_01"
                ),
                WorkOrder(code = "100002", description = "Emergency Valve Seal Leak Repair", equipmentCode = "EQP-01", department = "MECH", locationCode = "LOC-BLDG-101", status = "R", statusDesc = "R - Released", type = "CORR", priority = "HIGH", organization = "PLANT_01"),
                WorkOrder(code = "100003", description = "Quarterly Switchgear Thermography Scan", equipmentCode = "AST-01", department = "ELEC", locationCode = "LOC-01", status = "R", statusDesc = "R - Released", type = "PM", priority = "M", organization = "PLANT_01"),
                WorkOrder(code = "100004", description = "Completed Standby Compressor Service", equipmentCode = "EQP-02", department = "MECH", locationCode = "LOC-BLDG-101", status = "C", statusDesc = "C - Completed", type = "PM", priority = "L", organization = "PLANT_01")
            )
        )

        // Non-Conformities (OSNCHD + OSNCHD_OBS)
        storage.putNcrs(
            listOf(
                NonConformity(
                    code = "NCR-01",
                    description = "Elevated vibration on drive end motor bearing",
                    equipmentCode = "EQP-MOTOR-01",
                    equipmentDesc = "Drive Motor 75kW Centrifugal Pump",
                    workOrderCode = "WO-1001",
                    locationCode = "LOC-BLDG-101",
                    departmentCode = "MAINT",
                    severity = "H",
                    importance = "H",
                    status = "O",
                    observations = listOf(
                        NcrObservation(
                            id = "OBS-1",
                            ncrCode = "NCR-01",
                            observerCode = "ADMIN",
                            observationDate = "2026-11-17 09:30",
                            note = "Measured 6.4 mm/s RMS radial vibration at DE bearing.",
                            importance = "H",
                            importanceDesc = "High",
                            severity = "H",
                            severityDesc = "Major",
                            status = "U",
                            statusDesc = "Unfinished",
                            workOrderNum = "WO-1001"
                        )
                    )
                ),
                NonConformity(
                    code = "NCR-02",
                    description = "Corroded fan housing damper linkage",
                    equipmentCode = "EQP-FAN-01",
                    equipmentDesc = "Supply Air Fan Assembly 45kW",
                    workOrderCode = "WO-1002",
                    locationCode = "LOC-UTIL-01",
                    departmentCode = "HVAC",
                    severity = "M",
                    status = "O"
                ),
                NonConformity(
                    code = "NCR-1001",
                    description = "Minor mechanical seal weepage observed under load",
                    equipmentCode = "EQ-1001",
                    equipmentDesc = "Chilled Water Circulation Pump #1",
                    workOrderCode = "100001",
                    locationCode = "LOC-BLDG-101",
                    departmentCode = "MAINT",
                    severity = "MAJ",
                    importance = "H",
                    status = "O",
                    observations = listOf(
                        NcrObservation(
                            id = "OBS-1001",
                            ncrCode = "NCR-1001",
                            observerCode = "ADMIN",
                            observationDate = "2026-11-16 14:00",
                            note = "Droplet rate approx 4 drops/min at 11 bar.",
                            importance = "H",
                            importanceDesc = "High",
                            severity = "MAJ",
                            severityDesc = "Major",
                            status = "U",
                            statusDesc = "Unfinished",
                            workOrderNum = "100001"
                        )
                    )
                )
            )
        )

        // Polymorphic Comments (EVNT, OBJ, PART, NOCF)
        storage.addEntityComment("EVNT", "100001", "Baseline inspection scheduled during shutdown window.", user = "ADMIN", recordMutation = false)
        storage.addEntityComment("OBJ", "EQ-1001", "Impeller trimmed to 192mm in 2025 overhaul.", user = "ADMIN", recordMutation = false)
        storage.addEntityComment("PART", "PRT-100", "Approved Viton elastomers only for hot water loop.", user = "ADMIN", recordMutation = false)
        storage.addEntityComment("NOCF", "NCR-1001", "Monitor daily until replacement seal kit arrives.", user = "ADMIN", recordMutation = false)

        // Initialize sequences to 1000 so next call returns *-1001
        listOf("workorders", "assets", "positions", "systems", "locations", "parts", "lots", "nonconformities", "revisions")
            .forEach { storage.setSequence(it, 1000) }

        return storage
    }
}
