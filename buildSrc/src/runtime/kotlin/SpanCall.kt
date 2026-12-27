package org.sourceforgery.withspan.runtime

import io.opentelemetry.api.GlobalOpenTelemetry
import io.opentelemetry.api.trace.Span
import io.opentelemetry.api.trace.SpanKind
import io.opentelemetry.api.trace.StatusCode
import io.opentelemetry.extension.kotlin.asContextElement
import kotlinx.coroutines.withContext
import java.util.function.Function
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

// Bytecode calls this class directly. The host owns SDK and exporter configuration.
class SpanCall(
    name: String,
    kind: String,
    inherit: Boolean,
) {
    private val builder =
        GlobalOpenTelemetry
            .getTracer("org.sourceforgery.withspan")
            .spanBuilder(name)
            .setSpanKind(SpanKind.valueOf(kind))
            .apply { if (!inherit) setNoParent() }

    fun attribute(
        key: String,
        value: Any?,
    ) {
        when (value) {
            is Boolean -> builder.setAttribute(key, value)
            is Float, is Double -> builder.setAttribute(key, (value as Number).toDouble())
            is Number -> builder.setAttribute(key, value.toLong())
            is String, is Char, is Enum<*> -> builder.setAttribute(key, value.toString())
        }
    }

    private inline fun <T> trace(body: (Span) -> T): T {
        val span = builder.startSpan()
        try {
            return body(span)
        } catch (failure: Throwable) {
            span.recordException(failure)
            span.setStatus(StatusCode.ERROR)
            throw failure
        } finally {
            span.end()
        }
    }

    fun run(block: Runnable) {
        trace { span -> span.makeCurrent().use { block.run() } }
    }

    fun call(block: java.util.function.Supplier<Any?>): Any? = trace { span -> span.makeCurrent().use { block.get() } }

    // Invoke the original JVM suspend ABI inside a real coroutine scope. Kotlin
    // owns completion, cancellation and thread context restoration on every resume.
    suspend fun await(block: Function<Continuation<Any?>, Any?>): Any? =
        trace { span ->
            withContext(span.asContextElement()) {
                suspendCoroutineUninterceptedOrReturn { continuation -> block.apply(continuation) }
            }
        }
}\n