import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

plugins {
    alias(libs.plugins.modlab.android.library)
}

val pltBackend = (findProperty("modlab.pltBackend") as? String)?.uppercase() ?: "LSPLT"

abstract class PackageGuestShadowHookShimAssetTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val stagedShimFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputAssetsDir: DirectoryProperty

    @TaskAction
    fun copyShim() {
        val outDir = outputAssetsDir.get().asFile
        outDir.mkdirs()
        val dest = File(outDir, "modlab_guest_shadowhook_shim.arm64.so")
        stagedShimFile.get().asFile.copyTo(dest, overwrite = true)
    }
}

android {
    namespace = "com.modlab.sandbox.engine.nativeio"

    buildFeatures {
        prefab = pltBackend == "BYTEHOOK"
    }

    defaultConfig {
        externalNativeBuild {
            cmake {
                cppFlags("-std=c++20", "-fvisibility=hidden")
                arguments("-DANDROID_STL=c++_static", "-DMODLAB_PLT_BACKEND=$pltBackend")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            externalNativeBuild {
                cmake {
                    val stageDir =
                        layout.buildDirectory
                            .dir("intermediates/modlab_shim/debug")
                            .get()
                            .asFile.invariantSeparatorsPath
                    arguments("-DMODLAB_SHIM_STAGE_DIR=$stageDir")
                }
            }
        }
        getByName("release") {
            externalNativeBuild {
                cmake {
                    val stageDir =
                        layout.buildDirectory
                            .dir("intermediates/modlab_shim/release")
                            .get()
                            .asFile.invariantSeparatorsPath
                    arguments("-DMODLAB_SHIM_STAGE_DIR=$stageDir")
                }
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    packaging {
        jniLibs {
            excludes += listOf("**/libbytehook.so", "**/libmodlab_guest_shadowhook_shim.so")
        }
    }
}

androidComponents {
    onVariants { variant ->
        val variantName = variant.name
        val variantCap = variantName.replaceFirstChar { it.uppercaseChar() }
        val stagedShim =
            layout.buildDirectory.file(
                "intermediates/modlab_shim/$variantName/modlab_guest_shadowhook_shim.arm64.so",
            )
        val packageTask =
            tasks.register<PackageGuestShadowHookShimAssetTask>(
                "package${variantCap}GuestShadowHookShimAsset",
            ) {
                group = "build"
                description = "Packages the 16KB guest ShadowHook shim into generated assets for $variantName."
                stagedShimFile.set(stagedShim)
                dependsOn("externalNativeBuild$variantCap")
            }
        variant.sources.assets?.addGeneratedSourceDirectory(
            packageTask,
            PackageGuestShadowHookShimAssetTask::outputAssetsDir,
        )
    }
}

dependencies {
    api(projects.core.error)
    if (pltBackend == "BYTEHOOK") {
        implementation(libs.bytedance.bytehook)
    }
}
