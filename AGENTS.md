# Android project instructions

Keep the launcher and app wiring in app. Put reusable UI and logic in library. Dependencies flow from app to library. Write all application, library, test and build plugin code in Kotlin. Use Jetpack Compose for UI and Gradle Kotlin DSL for builds. No Java, Groovy or XML layouts. Keep standard configuration formats and generated wrapper files. Keep dependency and plugin versions in gradle/libs.versions.toml.

## Before pushing or uploading

- Run `./gradlew ktlintCheck :app:lint :library:lint check :app:assembleDebug` before pushing commits, opening a pull request or uploading an APK. This includes Kotlin scripts, Android lint for both modules, JVM tests and buildSrc plugin tests.
- Fix failures and rerun the checks. Review the diff for credentials, signing files and generated output. Never publish an APK if the checks fail.
- If the local Android toolchain is missing, disclose which checks could not run and resolve the missing prerequisites before pushing. Confirm CI passes before reporting success.
- Add tests for behavior changes. Keep emulator setup and device tests commented out in CI unless explicitly requested. Run `./gradlew :app:connectedDebugAndroidTest` on a device when needed and report untested behavior.
- Keep task timings enabled in CI and OpenTelemetry opt-in. Avoid sensitive data in logs and spans.\n