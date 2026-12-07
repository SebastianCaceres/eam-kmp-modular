# Generating `:eam-wire` Kotlin Sources from HxGN / Infor EAM WSDLs & XSDs

`:eam-wire` depends on generated `@Serializable` `xmlutil` Kotlin models under:

```text
eam-wire/src/commonMain/kotlin/com/example/kotlin_cern_light_offline_rewrite/network/generated-sources/
```

This directory is **gitignored** because the source WSDLs/XSDs belong to HxGN / Infor EAM. Use [`jaxb2xmlutil`](https://github.com/SebastianCaceres/jaxb2xmlutil) (or your local `jaxb2xmlutil/` checkout) to generate these Kotlin files from your licensed WSDL/XSD bundle.

---

## Prerequisites

- **JDK 21** (`JAVA_HOME` pointing to JDK 21)
- **Maven 3.9+** with `MAVEN_OPTS="-Xmx4g"` (recommended for large XSD/Kotlin builds)
- **`jaxb2xmlutil`** repository
- Your HxGN / Infor EAM Web Services **`wsdl/`** and **`schemas/`** directories (for example from `inforEAMwsGen`)

---

## Step 1: Place WSDLs, XSDs, and JAXB Binding File in `jaxb2xmlutil/cxf-jaxb`

1. Copy your `wsdl/` and `schemas/` folders into `jaxb2xmlutil/cxf-jaxb/src/main/resources/`:
   ```text
   jaxb2xmlutil/cxf-jaxb/src/main/resources/
   ├── bindings/
   │   └── custom-binding.xjb
   ├── schemas/
   │   ├── MP_fields.xsd
   │   └── ...
   └── wsdl/
       ├── Administration/
       ├── Asset/
       ├── Base/
       ├── Common/
       ├── Grid/
       ├── Material/
       └── Work/
   ```

2. Create `jaxb2xmlutil/cxf-jaxb/src/main/resources/bindings/custom-binding.xjb` to avoid JAXB enum-size limits and `BARCODETEMPLATE` factory-method collisions in `MP_fields.xsd`:
   ```xml
   <?xml version="1.0" encoding="UTF-8"?>
   <jaxb:bindings xmlns:jaxb="https://jakarta.ee/xml/ns/jaxb"
                  xmlns:xs="http://www.w3.org/2001/XMLSchema"
                  version="3.0">

     <jaxb:globalBindings generateElementProperty="false"
                            typesafeEnumMaxMembers="2500" />

     <jaxb:bindings schemaLocation="../schemas/MP_fields.xsd"
                    node="/xs:schema">
       <jaxb:bindings node="./xs:element[@name='BARCODETEMPLATE']">
         <jaxb:factoryMethod name="BARCODETEMPLATE_NoUnderscore" />
       </jaxb:bindings>
     </jaxb:bindings>

   </jaxb:bindings>
   ```

---

## Step 2: Register `<wsdlOption>` Entries in `jaxb2xmlutil/cxf-jaxb/pom.xml`

Inside `cxf-codegen-plugin`'s `<configuration>`, add `<defaultOptions>` for `custom-binding.xjb` and `<wsdlOptions>` for the EAM operations used by `:eam-core`:

```xml
<configuration>
    <defaultOptions>
        <bindingFiles>
            <bindingFile>${project.basedir}/src/main/resources/bindings/custom-binding.xjb</bindingFile>
        </bindingFiles>
    </defaultOptions>
    <wsdlOptions>
        <!-- Work Orders, Activities, Labor, Meters, Checklists -->
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0023_AddWorkOrder_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0024_GetWorkOrder_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0025_SyncWorkOrder_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0026_GetWorkOrderDefault_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0035_GetActivity_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0037_AddActivity_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0038_SyncActivity_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0039_DeleteActivity_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0042_AddLaborBooking_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0043_GetMeterReadingDefault_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0044_AddMeterReading_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0045_DeleteMeterReading_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0055_DeleteWorkOrder_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP0079_GetTask_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP5782_UpdateWorkOrderActivityCheckList_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP7037_GetEmployee_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP7082_GetStandardWorkOrder_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP7161_ChangeWorkOrderStatus_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP7336_GetWOEquipLinearDetails_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP7593_AddWorkOrderAdditionalCosts_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP7913_SyncWorkOrderActivityCheckList_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP7914_GetWorkOrderActivityCheckList_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP7997_PerformWorkOrderActivityCheckList_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP7998_ReviewWorkOrderActivityCheckList_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP7999_GetWorkOrderActivityCheckListDefault_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Work/MP8000_CreateFollowUpWorkOrder_001.wsdl</wsdl></wsdlOption>

        <!-- Base, Grid & Common -->
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Base/MP0108_GetComments_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Base/MP0109_AddComments_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Base/MP0110_SyncComments_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Base/MP0111_DeleteComments_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Base/MP0112_AddDocumentAssociation_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Base/MP0114_SyncDocumentAssociation_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Base/MP0115_DeleteDocumentAssociation_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Base/MP9532_RunEmptyOp_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Grid/MP0118_GetGridHeaderData_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Common/MP9501_GetCustomFields_001.wsdl</wsdl></wsdlOption>

        <!-- Materials & Parts -->
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP0220_AddIssueReturnTransaction_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP0240_AddPart_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP0241_GetPart_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP0242_SyncPart_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP0243_DeletePart_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP0244_GetPartDefault_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP0261_AddPartManufacturer_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP0262_SyncPartManufacturer_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP0263_DeletePartManufacturer_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP0264_GetPartManufacturer_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP1201_AddLot_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP1202_SyncLot_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP1203_DeleteLot_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Material/MP1205_GetLot_001.wsdl</wsdl></wsdlOption>

        <!-- Assets, Positions, Systems, Locations, Structures & Non-Conformities -->
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0301_AddAssetEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0302_GetAssetEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0303_SyncAssetEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0304_DeleteAssetEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0305_GetAssetEquipmentDefault_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0306_AddPositionEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0307_GetPositionEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0308_SyncPositionEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0309_DeletePositionEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0310_GetPositionEquipmentDefault_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0311_AddSystemEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0312_GetSystemEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0313_SyncSystemEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0314_DeleteSystemEquipment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0315_GetSystemEquipmentDefault_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0317_AddLocation_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0318_GetLocation_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0319_SyncLocation_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0320_DeleteLocation_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0324_GetEquipmentCategory_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0327_GetAssetParentHierarchy_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0328_GetPositionParentHierarchy_002.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0329_GetSystemParentHierarchy_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0347_UpdateEquipmentStructureProperties_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0356_RemoveEquipmentFromStructure_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP0361_GetLocationParentHierarchy_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3057_AddEquipmentStructure_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3058_SyncEquipmentStructure_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3396_GetNonconformityDefault_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3397_AddNonconformity_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3398_SyncNonconformity_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3399_DeleteNonconformity_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3400_GetNonconformity_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3402_CreateNonconformityObservation_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3442_AddNonconformityObservation_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3443_SyncNonconformityObservation_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3444_DeleteNonconformityObservation_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Asset/MP3445_GetNonconformityObservation_001.wsdl</wsdl></wsdlOption>

        <!-- Administration -->
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Administration/MP0601_GetUserSetup_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Administration/MP0612_AddPartsAssociated_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Administration/MP0614_DeletePartsAssociated_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Administration/MP6001_AddDocument_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Administration/MP6218_ImportEntityData_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Administration/MP6281_UploadAttachment_001.wsdl</wsdl></wsdlOption>
        <wsdlOption><wsdl>${project.basedir}/src/main/resources/wsdl/Administration/MP6282_DownloadAttachment_001.wsdl</wsdl></wsdlOption>
    </wsdlOptions>
</configuration>
```

---

## Step 3: Generate the Kotlin `xmlutil` Sources

### Option A: Full Maven Reactor Build
From `jaxb2xmlutil/`:
```powershell
$env:MAVEN_OPTS="-Xmx4g"
mvn clean install
```
Generated Kotlin files are written to:
```text
jaxb2xmlutil/jaxb2xmlutil-models/target/generated-sources/kotlin/
```

### Option B: Standalone Generator Directly into `:eam-wire`
From `jaxb2xmlutil/`:
```powershell
$env:MAVEN_OPTS="-Xmx4g"
mvn -pl cxf-jaxb,jaxb2xmlutil-generator clean package

java -jar jaxb2xmlutil-generator/target/jaxb2xmlutil-generator-1.0-SNAPSHOT-all.jar `
  --input cxf-jaxb/target/cxf-jaxb-1.0-SNAPSHOT.jar `
  --output ..\eam-kmp-modular\eam-wire\src\commonMain\kotlin\com\example\kotlin_cern_light_offline_rewrite\network\generated-sources `
  --package-suffix kt
```

---

## Step 4: Copy Generated Sources into `:eam-wire` (if using Option A)

**Windows PowerShell:**
```powershell
$dst = "..\eam-kmp-modular\eam-wire\src\commonMain\kotlin\com\example\kotlin_cern_light_offline_rewrite\network\generated-sources"
New-Item -ItemType Directory -Force -Path $dst | Out-Null
Copy-Item -Recurse -Force "jaxb2xmlutil-models\target\generated-sources\kotlin\*" $dst
```

**macOS / Linux:**
```bash
DST="../eam-kmp-modular/eam-wire/src/commonMain/kotlin/com/example/kotlin_cern_light_offline_rewrite/network/generated-sources"
mkdir -p "$DST"
cp -R jaxb2xmlutil-models/target/generated-sources/kotlin/* "$DST/"
```

---

## Step 5: Verify `eam-kmp-modular` Build

From `eam-kmp-modular/`:
```powershell
.\gradlew.bat :eam-wire:compileKotlinJvm :eam-core:jvmTest :basic-ui:jvmTest :desktopApp:compileKotlin
```
