import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.spotless) apply false
    alias(libs.plugins.detekt) apply false
}

abstract class CheckCppFileLineLimitsTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val cppSourceFiles: ConfigurableFileCollection

    @get:org.gradle.api.tasks.Internal
    abstract val repoRootDir: org.gradle.api.file.DirectoryProperty

    @TaskAction
    fun check() {
        val repoRoot = repoRootDir.get().asFile
        val maxLines = 400
        val violations = mutableListOf<String>()
        val checkedFiles = cppSourceFiles.files.filter(File::isFile).sortedBy { it.absolutePath }

        checkedFiles.forEach { file ->
            val lines = file.readLines().size
            if (lines > maxLines) {
                violations += "${file.relativeTo(repoRoot)} ($lines > $maxLines lines)"
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "C/C++ file line limit ($maxLines lines) exceeded:\n" +
                    violations.joinToString("\n") { "  - $it" },
            )
        }
        logger.lifecycle("C/C++ line-limit check passed: ${checkedFiles.size} files all <= $maxLines lines.")
    }
}

val checkCppFileLineLimits = tasks.register<CheckCppFileLineLimitsTask>("checkCppFileLineLimits") {
    group = "verification"
    description = "Enforces the 400-line hard limit on first-party C/C++ files under engine/*/src/main/cpp."
    repoRootDir.set(layout.projectDirectory)
    cppSourceFiles.from(
        layout.projectDirectory.dir("engine").asFileTree.matching {
            include(
                "*/src/main/cpp/**/*.c",
                "*/src/main/cpp/**/*.cc",
                "*/src/main/cpp/**/*.cpp",
                "*/src/main/cpp/**/*.h",
                "*/src/main/cpp/**/*.hpp",
            )
            exclude(
                "**/third_party/**",
                "**/lsplant/**",
                "**/shadowhook/**",
                "**/build/**",
                "**/.cxx/**",
            )
        },
    )
}

val verifyAll = tasks.register("verifyAll") {
    group = "verification"
    description = "Runs spotlessCheck, detekt, lintDebug, checkCppFileLineLimits, and JVM unit tests."
    dependsOn(checkCppFileLineLimits)
}

gradle.projectsEvaluated {
    verifyAll.configure {
        subprojects.forEach { sub ->
            sub.tasks.findByName("spotlessCheck")?.let { dependsOn(it) }
            sub.tasks.findByName("detekt")?.let { dependsOn(it) }
            sub.tasks.findByName("lintDebug")?.let { dependsOn(it) }
            val unitTestTask = sub.tasks.findByName("testDebugUnitTest") ?: sub.tasks.findByName("test")
            unitTestTask?.let { dependsOn(it) }
        }
    }
}
