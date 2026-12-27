plugins {
    base
    id("sourceforgery.task-timings")
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

val ktlint by configurations.creating

dependencies {
    ktlint(libs.ktlint.cli) {
        attributes {
            attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        }
    }
}

fun registerKtlint(
    name: String,
    format: Boolean,
) = tasks.register<JavaExec>(name) {
    group = "verification"
    description = if (format) "Format Kotlin sources and scripts." else "Check Kotlin sources and scripts."
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    if (format) {
        jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
        args("--format")
    }
    args("**/*.kt", "**/*.kts", "!**/build/**", "!**/.gradle/**", "!**/.kotlin/**")
}

val ktlintCheck = registerKtlint("ktlintCheck", false)
registerKtlint("ktlintFormat", true)

// buildSrc is a separate Gradle build, so the root check does not discover its tests.
val checkBuildSrc by tasks.registering(GradleBuild::class) {
    group = "verification"
    dir = file("buildSrc")
    buildName = "buildLogicTests"
    setTasks(listOf("check"))
}

val runDeviceTests = providers.gradleProperty("runDeviceTests").orNull.toBoolean()

tasks.check {
    dependsOn(ktlintCheck, checkBuildSrc)
    if (runDeviceTests) {
        dependsOn(":app:connectedDebugAndroidTest")
    }
}\n