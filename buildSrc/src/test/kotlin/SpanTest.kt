package test

import io.opentelemetry.api.GlobalOpenTelemetry
import io.opentelemetry.api.common.AttributeKey.booleanKey
import io.opentelemetry.api.common.AttributeKey.doubleKey
import io.opentelemetry.api.common.AttributeKey.longKey
import io.opentelemetry.api.common.AttributeKey.stringKey
import io.opentelemetry.api.trace.Span
import io.opentelemetry.api.trace.SpanKind
import io.opentelemetry.api.trace.StatusCode
import io.opentelemetry.extension.kotlin.asContextElement
import io.opentelemetry.sdk.OpenTelemetrySdk
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter
import io.opentelemetry.sdk.trace.SdkTracerProvider
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.sourceforgery.withspan.SpanVisitor

// Original Kotlin tests based on the behavior covered by OpenTelemetry's
// WithSpanInstrumentationTest and AbstractWithSpanTest. See README for sources.
class SpanTest {
    private val exporter = InMemorySpanExporter.create()
    private val provider =
        SdkTracerProvider
            .builder()
            .addSpanProcessor(SimpleSpanProcessor.create(exporter))
            .build()
    private val spans get() = exporter.finishedSpanItems
    private val cases =
        object : ClassLoader(Cases::class.java.classLoader) {
            override fun loadClass(
                name: String,
                resolve: Boolean,
            ): Class<*> {
                if (name.substringBefore('$') !in setOf("test.Fixture", "test.FixtureKt")) {
                    return super.loadClass(name, resolve)
                }
                findLoadedClass(name)?.let { return it }
                val writer = ClassWriter(ClassWriter.COMPUTE_FRAMES)
                val bytes = getResourceAsStream(name.replace('.', '/') + ".class")!!.use { it.readBytes() }
                ClassReader(bytes).accept(SpanVisitor(writer), 0)
                val result = writer.toByteArray()
                return defineClass(name, result, 0, result.size)
            }
        }.loadClass("test.Fixture").getDeclaredConstructor().newInstance() as Cases

    @Before fun init() {
        GlobalOpenTelemetry.resetForTest()
        OpenTelemetrySdk.builder().setTracerProvider(provider).buildAndRegisterGlobal()
    }

    @After fun close() {
        provider.close()
        GlobalOpenTelemetry.resetForTest()
        assertFalse(Span.current().spanContext.isValid)
    }

    @Test fun unannotated() {
        assertEquals(42, cases.plain())
        assertTrue(spans.isEmpty())
    }

    @Test fun namesKindsAttributesAndWideReturn() {
        assertEquals(Long.MAX_VALUE, cases.named(Long.MAX_VALUE, true, "ok", "secret"))
        val span = spans.single()
        assertEquals("manualName", span.name)
        assertEquals(SpanKind.PRODUCER, span.kind)
        assertEquals(Long.MAX_VALUE, span.attributes.get(longKey("count")))
        assertEquals(true, span.attributes.get(booleanKey("flag")))
        assertEquals("ok", span.attributes.get(stringKey("text")))
        assertEquals(3, span.attributes.size())
    }

    @Test fun nullAttribute() {
        cases.named(1, false, null, "secret")
        assertEquals(2, spans.single().attributes.size())
    }

    @Test fun nestedAndIndependent() {
        val root = provider.get("test").spanBuilder("root").startSpan()
        root.makeCurrent().use {
            cases.nested()
            cases.independent()
            assertSame(root, Span.current())
        }
        root.end()
        assertEquals(listOf("Fixture.child", "Fixture.nested", "Fixture.independent", "root"), spans.map { it.name })
        assertEquals(SpanKind.SERVER, spans[1].kind)
        assertEquals(spans[1].spanId, spans[0].parentSpanId)
        assertEquals(spans.last().spanId, spans[1].parentSpanId)
        assertFalse(spans[2].parentSpanContext.isValid)
    }

    private fun checkFailure() {
        assertEquals(StatusCode.ERROR, spans.single().status.statusCode)
        assertEquals(
            "exception",
            spans
                .single()
                .events
                .single()
                .name,
        )
    }

    @Test fun syncFailure() {
        val error = IllegalStateException()
        assertSame(error, runCatching { cases.fail(error) }.exceptionOrNull())
        checkFailure()
    }

    @Test fun immediateSuccess() =
        runBlocking {
            assertEquals("ok", cases.immediate(null))
            assertEquals("Fixture.immediate", spans.single().name)
        }

    // With assertions enabled, coroutine stack-trace recovery may return a
    // same-type copy whose cause is the original exception.
    private fun assertCoroutineFailure(
        expected: Throwable,
        actual: Throwable?,
    ) {
        assertEquals(expected.javaClass, actual?.javaClass)
        if (actual !== expected) assertSame(expected, actual?.cause)
    }

    @Test fun immediateFailure() =
        runBlocking {
            val error = IllegalArgumentException()
            assertCoroutineFailure(error, runCatching { cases.immediate(error) }.exceptionOrNull())
            checkFailure()
        }

    @Test fun suspendedFailure() =
        runBlocking {
            val gate = CompletableDeferred<String>()
            val error = IllegalStateException()
            val work = async(start = CoroutineStart.UNDISPATCHED) { runCatching { cases.delayed(gate) } }
            assertTrue(spans.isEmpty())
            gate.completeExceptionally(error)
            assertCoroutineFailure(error, work.await().exceptionOrNull())
            checkFailure()
        }

    @Test fun cancelSuspended() =
        runBlocking {
            val gate = CompletableDeferred<String>()
            val work = launch(start = CoroutineStart.UNDISPATCHED) { cases.delayed(gate) }
            assertTrue(spans.isEmpty())
            work.cancelAndJoin()
            assertTrue(work.isCancelled)
            checkFailure()
        }

    @Test fun tailCall() =
        runBlocking {
            val gate = CompletableDeferred<String>()
            val work = async(start = CoroutineStart.UNDISPATCHED) { cases.tail(gate) }
            assertTrue(spans.isEmpty())
            gate.complete("done")
            assertEquals("done", work.await())
            assertEquals("Fixture.tail", spans.single().name)
        }

    @Test fun recursiveResume() =
        runBlocking {
            assertEquals(4, cases.recursive(4))
            assertEquals(5, spans.size)
            spans.zipWithNext().forEach { (child, parent) -> assertEquals(parent.spanId, child.parentSpanId) }
        }

    @Test fun concurrentSuspensionsAndThreadHops() =
        runBlocking {
            val gate = CompletableDeferred<String>()
            val jobs =
                List(32) { index ->
                    val root = provider.get("test").spanBuilder("root-$index").startSpan()
                    async(root.asContextElement(), start = CoroutineStart.UNDISPATCHED) {
                        try {
                            assertEquals("ok", cases.delayed(gate))
                            assertSame(root, Span.current())
                        } finally {
                            root.end()
                        }
                    }
                }
            assertTrue(spans.isEmpty())
            assertFalse(Span.current().spanContext.isValid)
            gate.complete("ok")
            jobs.awaitAll()
            assertEquals(96, spans.size)
            val traces = spans.groupBy { it.traceId }
            assertEquals(32, traces.size)
            traces.values.forEach { trace ->
                assertEquals(3, trace.size)
                val (child, operation, root) = trace
                assertEquals("Fixture.delayed", operation.name)
                assertEquals(root.spanId, operation.parentSpanId)
                assertEquals(operation.spanId, child.parentSpanId)
                assertTrue(operation.startEpochNanos <= child.startEpochNanos)
                assertTrue(operation.endEpochNanos >= child.endEpochNanos)
            }
        }

    @Test fun staticWideArgument() {
        assertEquals(2.5, cases.static(2.5), 0.0)
        assertEquals("FixtureKt.staticCall", spans.single().name)
        assertEquals(2.5, spans.single().attributes.get(doubleKey("ratio"))!!, 0.0)
    }

    @Test fun nullableStaticSuspend() =
        runBlocking {
            assertNull(cases.nullable(null))
            assertEquals("staticSuspend", spans.single().name)
        }

    @Test fun timeoutEndsExactlyOnce() =
        runBlocking {
            val gate = CompletableDeferred<String>()
            assertNull(withTimeoutOrNull(100) { cases.delayed(gate) })
            gate.complete("too late")
            yield()
            checkFailure()
        }
}\n