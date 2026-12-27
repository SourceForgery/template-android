plugins { alias(libs.plugins.kotlin.dsl) }

repositories {
    mavenCentral()
    google()
}

dependencies {
    implementation(libs.android.gradleApi) {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
    }
    implementation(libs.asm.commons)
    implementation(libs.asm.tree)

    testImplementation(libs.junit)
    testImplementation(libs.otel.sdkTesting)
    testImplementation(libs.otel.extensionKotlin)
    testImplementation(libs.otel.annotations)
    testImplementation(libs.coroutines.core)
}

kotlin.sourceSets.named("test") { kotlin.srcDir("src/runtime/kotlin") }\n