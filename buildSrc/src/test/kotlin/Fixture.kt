package test

import io.opentelemetry.api.trace.Span
import io.opentelemetry.api.trace.SpanKind
import io.opentelemetry.instrumentation.annotations.SpanAttribute
import io.opentelemetry.instrumentation.annotations.WithSpan
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

interface Cases {
    fun plain(): Int

    fun static(value: Double): Double

    suspend fun nullable(value: String?): String?

    fun named(
        value: Long,
        flag: Boolean,
        label: String?,
        secret: String,
    ): Long

    fun nested()

    fun independent()

    fun fail(error: Throwable)

    suspend fun immediate(error: Throwable?): String

    suspend fun delayed(gate: CompletableDeferred<String>): String

    suspend fun tail(gate: CompletableDeferred<String>): String

    suspend fun recursive(depth: Int): Int
}

// The tests load these classes through the same ASM visitor as Android builds.
class Fixture : Cases {
    override fun plain() = 42

    override fun static(value: Double) = staticCall(value)

    override suspend fun nullable(value: String?) = staticSuspend(value)

    @WithSpan("manualName", kind = SpanKind.PRODUCER)
    override fun named(
        @SpanAttribute("count") value: Long,
        @SpanAttribute flag: Boolean,
        @SpanAttribute("text") label: String?,
        secret: String,
    ) = value

    @WithSpan(kind = SpanKind.SERVER)
    override fun nested() {
        child()
    }

    @WithSpan
    private fun child() = Span.current().spanContext.spanId

    @WithSpan(inheritContext = false)
    override fun independent() {}

    @WithSpan
    override fun fail(error: Throwable): Unit = throw error

    @WithSpan
    override suspend fun immediate(error: Throwable?): String {
        if (error != null) throw error
        return "ok"
    }

    @WithSpan
    override suspend fun delayed(
        @SpanAttribute("ignored") gate: CompletableDeferred<String>,
    ): String {
        val id = Span.current().spanContext.spanId
        val value = gate.await()
        yield()
        withContext(Dispatchers.Default) {
            delay(1)
            check(Span.current().spanContext.spanId == id)
            check(child() != id)
        }
        check(Span.current().spanContext.spanId == id)
        return value
    }

    @WithSpan
    override suspend fun tail(gate: CompletableDeferred<String>) = gate.await()

    @WithSpan
    override suspend fun recursive(depth: Int): Int {
        yield()
        return if (depth == 0) 0 else 1 + recursive(depth - 1)
    }
}

@WithSpan
fun staticCall(
    @SpanAttribute("ratio") ratio: Double,
): Double = ratio

@WithSpan("staticSuspend")
suspend fun staticSuspend(value: String?): String? {
    yield()
    return value
}\n