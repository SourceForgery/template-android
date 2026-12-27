# OpenTelemetry method tracing

`sourceforgery.withspan` is a precompiled Gradle Kotlin DSL plugin for Android application modules. It is intentionally unapplied. The sample app has no tracing dependency or SDK setup from this change.

## Test in isolation

Run `./gradlew -p buildSrc clean check jar` from the repository root with JDK 17. No Android device, collector or publishing step is required. The tests transform compiled Kotlin fixtures with the production ASM visitor, load the result in an isolated class loader and check actual spans with an in-memory SDK exporter.

## Future use

Apply `id("sourceforgery.withspan")` in the Android application's plugins block when ready. The plugin adds the runtime source directory and API dependencies only to that module. The host must register its SDK with `GlobalOpenTelemetry` before the first traced call. The plugin configures no exporter or logging.

Annotate concrete functions with `io.opentelemetry.instrumentation.annotations.WithSpan`. The default name is `Class.method`. Explicit names, span kinds and `inheritContext = false` are supported. Only parameters marked with `@SpanAttribute` are captured. Prefer explicit keys when parameter names or debug info might be missing. Nulls, arrays and arbitrary objects are skipped. Exception recording can include messages and stack traces. Keep sensitive data out of attributes and exceptions.

The visitor moves the body to a private synthetic method and binds it with a JVM lambda. A regular call scopes the current span to that invocation. A suspend call uses the OpenTelemetry coroutine context element so the span remains current across dispatchers. Kotlin state machines re-enter through the original method. The resume check distinguishes re-entry from recursion using Kotlin/JVM's continuation label convention. Rerun the tests after compiler upgrades.

Scope is project classes in Android application variants. Use concrete, non-inline functions. Interface default bodies, inlined call sites and asynchronous completion of ordinary functions returning futures are outside this scope. The suspend detector assumes Kotlin's trailing Continuation and Object return convention.

## Test references

The Kotlin tests independently exercise scenarios from the OpenTelemetry Authors' Apache-2.0 Java instrumentation suite. They use Kotlin coroutines in place of Java futures.

- [WithSpanInstrumentationTest](https://github.com/open-telemetry/opentelemetry-java-instrumentation/blob/3f940527c561855f03b0e8070ee312c259b05299/instrumentation/opentelemetry-instrumentation-annotations-1.16/javaagent/src/test/java/io/opentelemetry/test/annotation/WithSpanInstrumentationTest.java) covers naming, kinds, parents and attributes.
- [AbstractWithSpanTest](https://github.com/open-telemetry/opentelemetry-java-instrumentation/blob/3f940527c561855f03b0e8070ee312c259b05299/instrumentation-annotations-support-testing/src/main/java/io/opentelemetry/javaagent/instrumentation/otelannotations/AbstractWithSpanTest.java) covers immediate and deferred success, failure and cancellation.\n