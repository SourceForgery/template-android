# Android app template

A Kotlin and Jetpack Compose counter app with a Gradle version catalog, ktlint and tested build plugins.

The `app/` module hosts MainActivity and the device test. It depends on `library/`, which owns the reusable Compose screen, counter logic and JVM test. Update the namespace in both modules when renaming the project.

## Start a project

1. Install JDK 17, Android SDK Platform 36 and Build Tools 36.0.0. Set ANDROID_HOME or configure local.properties. The example runs on Android 13 (API 33) and newer.
2. Change rootProject.name in settings.gradle.kts and the label in app/src/main/AndroidManifest.xml. Refactor org.sourceforgery.template across all source sets and update namespace and applicationId in app/build.gradle.kts.
3. Run `./gradlew check assembleDebug`. Install with `./gradlew installDebug`. Debug builds use a .debug suffix.

## Verification

GitHub Actions runs checks and uploads the debug APK on master, pull requests and manual runs. The checks include Android lint, unit tests, buildSrc tests and ktlint for Kotlin and Gradle Kotlin scripts. Run `./gradlew ktlintFormat` to format them.

Device tests are off by default. With a connected device or running emulator, use `./gradlew :app:connectedDebugAndroidTest`. To enable them in CI, uncomment the two steps marked in .github/workflows/ci.yml, keeping the regular build step.

Task timings are automatic in Actions. Use `-PtaskTimings=true` locally. The [OpenTelemetry plugin](buildSrc/README.md) is available on request through the app plugins block. The example sends no telemetry.\n