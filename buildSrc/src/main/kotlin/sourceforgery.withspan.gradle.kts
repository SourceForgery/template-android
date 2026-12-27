import com.android.build.api.instrumentation.FramesComputationMode
import com.android.build.api.instrumentation.InstrumentationScope
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.sourceforgery.withspan.SpanFactory

pluginManager.withPlugin("com.android.application") {
    val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
    dependencies.add("implementation", catalog.findLibrary("otel-extensionKotlin").get())
    dependencies.add("implementation", catalog.findLibrary("otel-api").get())
    dependencies.add("implementation", catalog.findLibrary("otel-annotations").get())
    dependencies.add("implementation", catalog.findLibrary("coroutines-core").get())

    val runtime = rootProject.file("buildSrc/src/runtime/kotlin")
    extensions.getByType<ApplicationAndroidComponentsExtension>().onVariants { variant ->
        variant.sources.java?.addStaticSourceDirectory(runtime.absolutePath)
        variant.instrumentation.transformClassesWith(SpanFactory::class.java, InstrumentationScope.PROJECT) {}
        variant.instrumentation.setAsmFramesComputationMode(
            FramesComputationMode.COMPUTE_FRAMES_FOR_INSTRUMENTED_METHODS,
        )
    }
}\n