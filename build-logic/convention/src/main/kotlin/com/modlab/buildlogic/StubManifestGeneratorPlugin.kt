package com.modlab.buildlogic

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register

abstract class GenerateStubManifestTask : DefaultTask() {
    @get:Input
    abstract val slotCount: Property<Int>

    @get:Input
    abstract val laneCount: Property<Int>

    @get:Input
    abstract val isolatedSlotCount: Property<Int>

    @get:OutputFile
    abstract val outputManifest: RegularFileProperty

    @get:OutputFile
    abstract val outputSources: RegularFileProperty

    @TaskAction
    fun generate() {
        val slots = slotCount.get()
        val lanes = laneCount.get().coerceAtLeast(1)
        val isolatedSlots = isolatedSlotCount.get().coerceAtLeast(0)
        // grammaticalGender is API 34+; on older releases the unknown
        // configChanges bit parses as absent, same as the FGS type names
        // below. Without it, a grammatical-gender change recreates the stub
        // activity (and the guest inside) on API 34+.
        val configChanges =
            "mcc|mnc|locale|touchscreen|keyboard|keyboardHidden|navigation|orientation|" +
                "screenLayout|uiMode|screenSize|smallestScreenSize|fontScale|layoutDirection|density|colorMode|" +
                "grammaticalGender"
        val manifestFile = outputManifest.get().asFile
        manifestFile.parentFile.mkdirs()
        manifestFile.writeText(buildManifest(slots, lanes, isolatedSlots, configChanges), Charsets.UTF_8)
        val sourceFile = outputSources.get().asFile
        sourceFile.parentFile.mkdirs()
        sourceFile.writeText(buildLaneSources(slots, lanes), Charsets.UTF_8)
    }

    private fun buildManifest(slots: Int, lanes: Int, isolatedSlots: Int, configChanges: String): String = buildString {
        appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        appendLine("""<manifest xmlns:android="http://schemas.android.com/apk/res/android">""")
        appendLine("    <application>")
        appendLine(
            "        <!-- Auto-generated ${slots} process slots (P0..P${slots - 1}) " +
                "and ${lanes - 1} extra component lanes per slot by StubManifestGeneratorPlugin -->",
        )
        for (slot in 0 until slots) {
            val proc = ":p$slot"
            val slotLabel = "ModLab #${slot + 1}"
            val taskAffinity = "${'$'}{applicationId}.sandbox.slot$slot"
            appendLine(activityEntry("StubActivity${'$'}P$slot", proc, slotLabel, taskAffinity, configChanges))
            appendLine(
                activityEntry(
                    "StubLandscapeActivity${'$'}P$slot",
                    proc,
                    slotLabel,
                    taskAffinity,
                    configChanges,
                    extra = """android:screenOrientation="sensorLandscape" """,
                ),
            )
            appendLine(
                activityEntry(
                    "StubTranslucentActivity${'$'}P$slot",
                    proc,
                    slotLabel,
                    taskAffinity,
                    configChanges,
                    theme = "@android:style/Theme.Translucent.NoTitleBar",
                ),
            )
            for (lane in 1 until lanes) {
                appendLine(
                    activityEntry(
                        "StubLaneActivityP${slot}L$lane",
                        proc,
                        slotLabel,
                        taskAffinity,
                        configChanges,
                    ),
                )
                appendLine(
                    activityEntry(
                        "StubLaneLandscapeActivityP${slot}L$lane",
                        proc,
                        slotLabel,
                        taskAffinity,
                        configChanges,
                        extra = """android:screenOrientation="sensorLandscape" """,
                    ),
                )
                appendLine(
                    activityEntry(
                        "StubLaneTranslucentActivityP${slot}L$lane",
                        proc,
                        slotLabel,
                        taskAffinity,
                        configChanges,
                        theme = "@android:style/Theme.Translucent.NoTitleBar",
                    ),
                )
            }
            // Declare every guest-usable foreground service type: on API 34+ the
            // manifest type list is the upper bound for Service.startForeground(),
            // so a guest promoting with e.g. mediaPlayback/location/phoneCall was
            // rejected (InvalidForegroundServiceTypeException) when only
            // specialUse was declared. Type names unknown to older releases
            // (health/remoteMessaging/shortService/specialUse on API < 34,
            // mediaProcessing on API < 35) parse as absent, same as specialUse
            // already did on API 29-33. systemExempted is excluded: it is
            // reserved for system/exempted apps and guests cannot hold it.
            appendLine(
                """        <service android:name="com.modlab.sandbox.engine.sandbox.stub.StubService${'$'}P$slot" """ +
                    """android:exported="false" android:process="$proc" """ +
                    """android:foregroundServiceType="dataSync|mediaPlayback|phoneCall|location|""" +
                    """connectedDevice|mediaProjection|camera|microphone|health|remoteMessaging|""" +
                    """shortService|mediaProcessing|specialUse">""" +
                    """<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" """ +
                    """android:value="ModLab virtual guest service" />""" +
                    """</service>""",
            )
            appendLine(
                """        <service android:name="com.modlab.sandbox.engine.sandbox.stub.StubJobService${'$'}P$slot" """ +
                    """android:permission="android.permission.BIND_JOB_SERVICE" """ +
                    """android:exported="false" android:process="$proc" />""",
            )
            // grantUriPermissions: guest URIs are encoded under the stub
            // authority (StubProviderUriCodec), and the system checks the
            // real (stub) provider declaration before honoring a guest's
            // FLAG_GRANT_READ/WRITE_URI_PERMISSION share or
            // grantUriPermission() call. Without it, a guest sharing a file
            // to an external app (the standard FileProvider flow, where the
            // guest manifest declares grantUriPermissions=true) was denied
            // by UriGrantsManager even though the virtual ProviderInfo
            // reported the guest's flag. The provider stays exported=false;
            // only host-uid-initiated grants to specific URIs are allowed.
            appendLine(
                """        <provider android:name="com.modlab.sandbox.engine.sandbox.stub.StubContentProvider${'$'}P$slot" """ +
                    """android:authorities="${'$'}{applicationId}.sandbox.stub.p$slot" """ +
                    """android:exported="false" android:grantUriPermissions="true" android:process="$proc" />""",
            )
        }
        if (isolatedSlots > 0) {
            appendLine(
                "        <!-- Auto-generated $isolatedSlots real isolatedProcess slots (I0..I${isolatedSlots - 1}) " +
                    "by StubManifestGeneratorPlugin -->",
            )
            for (isoSlot in 0 until isolatedSlots) {
                appendLine(
                    """        <service android:name="com.modlab.sandbox.engine.sandbox.stub.StubIsolatedService${'$'}I$isoSlot" """ +
                        """android:exported="false" android:isolatedProcess="true" """ +
                        """android:process=":iso$isoSlot" />""",
                )
            }
        }
        appendLine("    </application>")
        appendLine("</manifest>")
    }

    private fun activityEntry(
        suffix: String,
        proc: String,
        slotLabel: String,
        taskAffinity: String,
        configChanges: String,
        extra: String = "",
        theme: String = "@style/Theme.ModLab.StubLaunch",
    ): String =
        // supportsPictureInPicture/resizeableActivity: the system ActivityRecord
        // carries the stub's ActivityInfo, so without these declarations no guest
        // could ever enter picture-in-picture (enterPictureInPictureMode is
        // rejected when the manifest flag is absent) or split-screen, whatever
        // its own manifest declares. The shared configChanges already covers
        // screenSize|smallestScreenSize|screenLayout|orientation, so PiP and
        // multi-window transitions do not recreate the guest activity. PiP is
        // still gated by the per-app AppOps toggle under the host identity.
        """        <activity android:name="com.modlab.sandbox.engine.sandbox.stub.$suffix" """ +
            """android:exported="false" android:process="$proc" """ +
            """android:label="$slotLabel" """ +
            """android:taskAffinity="$taskAffinity" """ +
            """android:theme="$theme" """ +
            """android:hardwareAccelerated="true" """ +
            """android:supportsPictureInPicture="true" android:resizeableActivity="true" """ +
            """android:excludeFromRecents="false" android:autoRemoveFromRecents="true" """ +
            extra +
            """android:configChanges="$configChanges" />"""

    private fun buildLaneSources(slots: Int, lanes: Int): String = buildString {
        appendLine("// Generated by StubManifestGeneratorPlugin. Do not edit.")
        appendLine("package com.modlab.sandbox.engine.sandbox.stub")
        appendLine()
        for (slot in 0 until slots) {
            for (lane in 1 until lanes) {
                appendLine("class StubLaneActivityP${slot}L$lane : StubActivity() {")
                appendLine("    override val slotIndex: Int = $slot")
                appendLine("    override val laneIndex: Int = $lane")
                appendLine("}")
                appendLine()
                appendLine("class StubLaneLandscapeActivityP${slot}L$lane : StubLandscapeActivity() {")
                appendLine("    override val slotIndex: Int = $slot")
                appendLine("    override val laneIndex: Int = $lane")
                appendLine("}")
                appendLine()
                appendLine("class StubLaneTranslucentActivityP${slot}L$lane : StubTranslucentActivity() {")
                appendLine("    override val slotIndex: Int = $slot")
                appendLine("    override val laneIndex: Int = $lane")
                appendLine("}")
                appendLine()
            }
        }
    }
}

class StubManifestGeneratorPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            val generatedFile = layout.buildDirectory.file("generated/stub-manifest/AndroidManifest.xml")
            val generatedSources = layout.buildDirectory.file("generated/stub-components/StubLaneComponents.kt")
            val genTask = tasks.register<GenerateStubManifestTask>("generateStubManifest") {
                slotCount.set(ProjectConfig.STUB_SLOT_COUNT)
                laneCount.set(ProjectConfig.STUB_LANE_COUNT)
                isolatedSlotCount.set(ProjectConfig.ISOLATED_SLOT_COUNT)
                outputManifest.set(generatedFile)
                outputSources.set(generatedSources)
            }

            extensions.configure<LibraryExtension> {
                sourceSets.named("main") {
                    manifest.srcFile(generatedFile.get().asFile)
                    java.srcDir(generatedSources.get().asFile.parentFile)
                    kotlin.srcDir(generatedSources.get().asFile.parentFile)
                }
            }

            tasks.matching {
                it.name == "preBuild" ||
                    it.name.contains("Kotlin") ||
                    it.name.startsWith("ksp")
            }.configureEach {
                dependsOn(genTask)
            }
        }
    }
}
