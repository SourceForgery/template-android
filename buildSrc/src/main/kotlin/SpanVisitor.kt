package org.sourceforgery.withspan

import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.Label
import org.objectweb.asm.Opcodes.ACC_ABSTRACT
import org.objectweb.asm.Opcodes.ACC_BRIDGE
import org.objectweb.asm.Opcodes.ACC_INTERFACE
import org.objectweb.asm.Opcodes.ACC_NATIVE
import org.objectweb.asm.Opcodes.ACC_PRIVATE
import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.ACC_SYNTHETIC
import org.objectweb.asm.Opcodes.ASM9
import org.objectweb.asm.Opcodes.H_INVOKESPECIAL
import org.objectweb.asm.Opcodes.H_INVOKESTATIC
import org.objectweb.asm.Opcodes.INSTANCEOF
import org.objectweb.asm.Opcodes.INVOKESPECIAL
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Type
import org.objectweb.asm.commons.GeneratorAdapter
import org.objectweb.asm.commons.Method
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode

private const val ANNOTATION = "Lio/opentelemetry/instrumentation/annotations/"
private const val CONT = "Lkotlin/coroutines/Continuation;"
private const val OBJ = "Ljava/lang/Object;"
private val runtime = Type.getObjectType("org/sourceforgery/withspan/runtime/SpanCall")
private val metafactory =
    Handle(
        H_INVOKESTATIC,
        "java/lang/invoke/LambdaMetafactory",
        "metafactory",
        "(Ljava/lang/invoke/MethodHandles\$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;" +
            "Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)" +
            "Ljava/lang/invoke/CallSite;",
        false,
    )

private fun AnnotationNode.option(key: String): Any? = values?.chunked(2)?.firstOrNull { it.first() == key }?.last()

/** Keep method metadata on the public entry point and move its code to a private lambda target. */
class SpanVisitor(
    private val output: ClassVisitor,
) : ClassNode(ASM9) {
    override fun visitEnd() {
        for (method in methods.toList()) {
            if (method.access and (ACC_ABSTRACT or ACC_NATIVE or ACC_BRIDGE or ACC_SYNTHETIC) != 0) continue
            val annotation = method.visibleAnnotations?.find { it.desc == ANNOTATION + "WithSpan;" } ?: continue
            require(access and ACC_INTERFACE == 0) { "Annotate the implementation of $name.${method.name}" }
            wrap(method, annotation)
        }
        accept(output)
    }

    private fun wrap(
        method: MethodNode,
        annotation: AnnotationNode,
    ) {
        val static = method.access and ACC_STATIC != 0
        val args = Type.getArgumentTypes(method.desc)
        val result = Type.getReturnType(method.desc)
        val suspending = method.desc.endsWith("$CONT)$OBJ")
        val captured =
            listOfNotNull(if (static) null else Type.getObjectType(name)) +
                args.dropLast(if (suspending) 1 else 0)
        val bodyName = method.name + "\$withSpanBody"
        val body =
            MethodNode(
                ASM9,
                ACC_PRIVATE or ACC_SYNTHETIC or (method.access and ACC_STATIC),
                bodyName,
                method.desc,
                null,
                null,
            )
        require(methods.none { it.name == bodyName && it.desc == method.desc })
        methods.add(body)
        body.instructions = method.instructions
        body.tryCatchBlocks = method.tryCatchBlocks
        body.localVariables = method.localVariables
        body.visibleLocalVariableAnnotations = method.visibleLocalVariableAnnotations
        body.invisibleLocalVariableAnnotations = method.invisibleLocalVariableAnnotations
        body.maxLocals = method.maxLocals
        body.maxStack = method.maxStack
        method.instructions = InsnList()
        method.tryCatchBlocks = mutableListOf()
        method.localVariables = mutableListOf()
        method.visibleLocalVariableAnnotations = null
        method.invisibleLocalVariableAnnotations = null

        val target = Handle(if (static) H_INVOKESTATIC else H_INVOKESPECIAL, name, bodyName, method.desc, false)
        val code = GeneratorAdapter(method, method.access, method.name, method.desc)
        with(code) {
            visitCode()
            if (suspending) resumeDirectly(body, target, args.lastIndex)

            newInstance(runtime)
            dup()
            val defaultName = this@SpanVisitor.name.substringAfterLast('/').substringAfterLast('$') + "." + method.name
            push((annotation.option("value") as? String).orEmpty().ifEmpty { defaultName })
            push((annotation.option("kind") as? Array<*>)?.last() as? String ?: "INTERNAL")
            push(annotation.option("inheritContext") as? Boolean ?: true)
            invokeConstructor(runtime, Method("<init>", "(Ljava/lang/String;Ljava/lang/String;Z)V"))
            var slot = if (static) 0 else 1
            args.forEachIndexed { index, type ->
                val attr =
                    method.visibleParameterAnnotations
                        ?.getOrNull(index)
                        ?.find { it.desc == ANNOTATION + "SpanAttribute;" }
                if (attr != null) {
                    val key =
                        (attr.option("value") as? String)?.takeIf { it.isNotBlank() }
                            ?: method.parameters?.getOrNull(index)?.name
                            ?: body.localVariables?.firstOrNull { it.index == slot }?.name
                            ?: error("Provide an explicit @SpanAttribute key for $name.${method.name} argument $index")
                    dup()
                    push(key)
                    loadArg(index)
                    box(type)
                    invokeVirtual(runtime, Method("attribute", "(Ljava/lang/String;$OBJ)V"))
                }
                slot += type.size
            }

            if (!static) loadThis()
            loadArgs(0, args.size - if (suspending) 1 else 0)

            fun bind(
                sam: String,
                iface: String,
                erased: String,
                typed: String = erased,
            ) {
                val factory = Type.getMethodDescriptor(Type.getObjectType(iface), *captured.toTypedArray())
                visitInvokeDynamicInsn(sam, factory, metafactory, Type.getMethodType(erased), target, Type.getMethodType(typed))
            }
            when {
                suspending -> {
                    bind("apply", "java/util/function/Function", "($OBJ)$OBJ", "($CONT)$OBJ")
                    loadArg(args.lastIndex)
                    invokeVirtual(runtime, Method("await", "(Ljava/util/function/Function;$CONT)$OBJ"))
                }
                result == Type.VOID_TYPE -> {
                    bind("run", "java/lang/Runnable", "()V")
                    invokeVirtual(runtime, Method("run", "(Ljava/lang/Runnable;)V"))
                }
                else -> {
                    bind("get", "java/util/function/Supplier", "()$OBJ")
                    invokeVirtual(runtime, Method("call", "(Ljava/util/function/Supplier;)$OBJ"))
                    unbox(result)
                }
            }
            returnValue()
            endMethod()
        }
    }

    // Kotlin's invokeSuspend calls the original entry point with the high bit
    // of label set. Only re-entry skips tracing. Recursion has a nonnegative label.
    private fun GeneratorAdapter.resumeDirectly(
        body: MethodNode,
        target: Handle,
        last: Int,
    ) {
        val ops = body.instructions.toArray()
        val state = ops.filterIsInstance<TypeInsnNode>().firstOrNull { it.opcode == INSTANCEOF }?.desc ?: return
        if (!state.startsWith("${this@SpanVisitor.name}\$") ||
            ops.none {
                it is FieldInsnNode && it.owner == state && it.name == "label" && it.desc == "I"
            }
        ) {
            return
        }
        val entry = Label()
        val type = Type.getObjectType(state)
        loadArg(last)
        instanceOf(type)
        ifZCmp(GeneratorAdapter.EQ, entry)
        loadArg(last)
        checkCast(type)
        getField(type, "label", Type.INT_TYPE)
        ifZCmp(GeneratorAdapter.GE, entry)
        if (target.tag != H_INVOKESTATIC) loadThis()
        loadArgs()
        visitMethodInsn(
            if (target.tag == H_INVOKESTATIC) INVOKESTATIC else INVOKESPECIAL,
            target.owner,
            target.name,
            target.desc,
            false,
        )
        returnValue()
        mark(entry)
    }
}\n