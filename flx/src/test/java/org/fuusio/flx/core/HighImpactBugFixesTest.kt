/*
 * Copyright (C) 2016 - 2026 Marko Salmela
 *
 * http://fuusio.org
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.fuusio.flx.core

import org.fuusio.flx.Flx
import org.fuusio.flx.FlxUnitTest
import org.fuusio.flx.Program
import org.fuusio.flx.core.error.FlxException
import org.fuusio.flx.core.error.FormTrace
import org.fuusio.flx.core.error.InvalidArgException
import org.fuusio.flx.core.error.InvalidNumberOfArgsException
import org.fuusio.flx.core.error.ObjectException
import org.fuusio.flx.core.error.ParseException
import org.fuusio.flx.core.function.FunctionSpec
import org.fuusio.flx.core.logger.Logger
import org.fuusio.flx.core.macro.MacroSpec
import org.fuusio.flx.core.macro.fnWhenWithArgument
import org.fuusio.flx.core.`object`.MethodCall
import org.fuusio.flx.core.`object`.ObjectDeclaration
import org.fuusio.flx.core.`object`.ObjectMethod
import org.fuusio.flx.core.`object`.PropertyDeclaration
import org.fuusio.flx.core.`object`.PropertyGetter
import org.fuusio.flx.core.`object`.PropertySetter
import org.fuusio.flx.core.type.Array
import org.fuusio.flx.core.type.Map
import org.fuusio.flx.core.type.impl.ImmutableArray
import org.fuusio.flx.core.vm.Ctx
import org.fuusio.flx.core.vm.FlxVM
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Regression tests for deadlocks, NPEs, overflow bugs, and parser/evaluator edge cases. */
class HighImpactBugFixesTest : FlxUnitTest() {

    @Test
    fun `FlxVM reset wakes paused threads instead of deadlocking`() {
        initVM()
        val sessionCtx = Ctx(parent = Flx.ctx)
        val vm = FlxVM(sessionCtx).also {
            sessionCtx.vm = it
            sessionCtx.program = Program()
            it.start()
        }
        vm.pause()

        val exited = CountDownLatch(1)
        val worker = Thread {
            assertFalse(vm.canContinue())
            exited.countDown()
        }
        worker.start()
        Thread.sleep(50L)

        vm.reset()
        assertTrue(exited.await(2, TimeUnit.SECONDS), "Paused thread deadlocked in canContinue() after vm.reset()")
    }

    @Test
    fun `loops and macros work via Flx eval without a FlxVM attached`() {
        Flx.finalize()
        Flx.ctx = Ctx().apply { program = Program() }
        assertEquals(6L, Flx.eval("(var s 0) (for i 1 3 1 (= s (+ s i))) s"))
        assertEquals(Null, Flx.eval("(while false 1)"))
    }

    @Test
    fun `plain root Ctx onException rethrows FlxException instead of throwing NPE`() {
        Flx.finalize()
        val root = Ctx().apply { program = Program() }
        Flx.ctx = root
        val ex = InvalidNumberOfArgsException(root, "+", 0, 1)
        assertThrows(FlxException::class.java) {
            root.onException(ex)
        }
    }

    @Test
    fun `ObjectMethod tail recursion stops on vm stop and recovers after restart`() {
        initVM()
        val sessionCtx = Ctx(parent = Flx.ctx)
        val vm = FlxVM(sessionCtx).also {
            sessionCtx.vm = it
            sessionCtx.program = Program()
            it.start()
        }
        val iSym = Flx.getSymbol("i")
        val spinnerDecl = ObjectDeclaration(
            "Spinner",
            1,
            emptyList(),
            listOf(
                ObjectMethod(
                    Flx.getSymbol("spin"),
                    arrayOf(iSym),
                    list(MacroSpec.RECUR, list(FunctionSpec.ADDITION, iSym, 1L)),
                ),
            ),
        )
        list(MacroSpec.VAL, Flx.getSymbol("Spinner.new"), spinnerDecl).eval(sessionCtx)
        vm.evalWithLargeStack("(val s (Spinner.new))")

        val scheduler = Executors.newSingleThreadScheduledExecutor()
        val task = scheduler.schedule({ vm.stop() }, 100L, TimeUnit.MILLISECONDS)
        val stoppedResult = try {
            FlxVM.runWithStack(FlxVM.LARGE_STACK_SIZE) {
                list(MethodCall("spin"), Flx.getSymbol("s"), 0L).eval(sessionCtx)
            }
        } finally {
            task.cancel(false)
            scheduler.shutdown()
        }

        assertEquals(Null, stoppedResult)
        assertTrue(vm.isStopped())
        vm.start()
        assertEquals(3L, vm.evalWithLargeStack("(+ 1 2)"))
        vm.stop()
    }

    @Test
    fun `ImmutableArray primitive type checks work with boxed elements`() {
        assertTrue(ImmutableArray.create(listOf(1, 2, 3)).isIntArray())
        assertTrue(ImmutableArray.create(listOf(1L, 2L)).isLongArray())
        assertTrue(ImmutableArray.create(listOf(true, false)).isBooleanArray())
        assertTrue(ImmutableArray.create(listOf(1.5, 2.5)).isDoubleArray())
        assertTrue(ImmutableArray.create(listOf(1.5f, 2.5f)).isFloatArray())
        assertTrue(ImmutableArray.create(listOf(1.toByte(), 2.toByte())).isByteArray())
        assertTrue(ImmutableArray.create(listOf('a', 'b')).isCharArray())
        assertFalse(ImmutableArray.create(listOf(1, "x")).isIntArray())
        assertFalse(ImmutableArray.create(emptyList()).isIntArray())
    }

    @Test
    fun `OPTIONAL argument enforces upper bound`() {
        assertThrows(InvalidNumberOfArgsException::class.java) {
            eval("(if true 1 2 3)")
        }
    }

    @Test
    fun `fnWhenWithArgument with even argument count does not throw ArrayIndexOutOfBoundsException`() {
        val ctx = initVM()
        assertEquals(Null, fnWhenWithArgument(ctx, arrayOf(99, 1, "one", 2), 0))
        assertEquals("one", fnWhenWithArgument(ctx, arrayOf(1, 1, "one", 2), 0))
    }

    @Test
    fun `forEach evaluates sequence in outer scope before binding loop variable`() {
        assertEquals(6L, eval("(val x [1 2 3]) (var s 0) (forEach x x (= s (+ s x))) s"))
    }

    @Test
    fun `for supports negative step and rejects zero step`() {
        assertEquals(9L, eval("(var s 0) (for i 5 1 -2 (= s (+ s i))) s"))
        assertThrows(InvalidArgException::class.java) {
            eval("(for i 1 5 0 i)")
        }
    }

    @Test
    fun `range handles Long boundary and large step without overflow or infinite loop`() {
        val nearMax = eval("(range (- ${Long.MAX_VALUE}L 1L) ${Long.MAX_VALUE}L 2L)") as Array
        assertEquals(1, nearMax.size())
        assertEquals(Long.MAX_VALUE - 1L, nearMax[0])

        val hugeStep = eval("(range 0L 10L ${Long.MAX_VALUE}L)") as Array
        assertEquals(1, hugeStep.size())
        assertEquals(0L, hugeStep[0])

        val minStep = eval("(range 10L 0L ${Long.MIN_VALUE}L)") as Array
        assertEquals(1, minStep.size())
        assertEquals(10L, minStep[0])
    }

    @Test
    fun `groupBy normalizes Int and Long keys without losing elements`() {
        val grouped = eval("(groupBy [1 1L 2] (fn [x] x))") as Map
        val ones = grouped[1L] as Array
        assertEquals(2, ones.size())
    }

    @Test
    fun `jsonGet returns default or Null when intermediate path segment is not an object`() {
        assertEquals(Null, eval("(val j (.toJson \"{\\\"a\\\": 42}\")) (.get j \"a/b/c\")"))
        assertEquals("fallback", eval("(val j (.toJson \"{\\\"a\\\": 42}\")) (.get j \"a/b/c\" \"fallback\")"))
    }

    @Test
    fun `parser reports unclosed form before EOF comment and handles trailing Unicode whitespace`() {
        assertThrows(ParseException::class.java) {
            eval("(+ 1 2 ;; comment")
        }
        assertEquals(42, eval("42\u3000"))
    }

    @Test
    fun `Evaluator eval returns list instead of Evaluator singleton for non-callable head`() {
        val ctx = initVM()
        val nonCallable = list(1, 2, 3)
        assertEquals(nonCallable, Evaluator.eval(ctx, nonCallable))
    }

    @Test
    fun `Logger bounds entries and returns defensive snapshot`() {
        val logger = Logger(maxEntries = 3)
        for (i in 1..5) logger.info("msg-$i")
        val snapshot = logger.getEntries()
        assertEquals(listOf("msg-3", "msg-4", "msg-5"), snapshot.map { it.message })
        logger.clearLog()
        assertEquals(3, snapshot.size)
        assertTrue(logger.getEntries().isEmpty())
    }

    @Test
    fun `Flx reset does not throw NPE when uninitialized`() {
        Flx.finalize()
        Flx.reset()
        assertFalse(Flx.isInitialized())
    }

    @Test
    fun `FormTrace records and clears atomically`() {
        val error = IllegalStateException("boom")
        val form = "failed-form"
        FormTrace.clear()
        FormTrace.record(error, form)
        assertEquals(form, FormTrace.formOf(error))
        FormTrace.clear()
        assertEquals(null, FormTrace.formOf(error))
    }

    @Test
    fun `BaseIntegerToken handles uppercase hex digits and negative base literals`() {
        assertEquals(27, eval("16r1B"))
        assertEquals(11, eval("16rB"))
        assertEquals(-255, eval("-16rFF"))
        assertEquals(-5, eval("-2r101"))
    }

    @Test
    fun `HexadecimalToken rejects invalid prefixes like 1xFF`() {
        assertThrows(ParseException::class.java) { eval("1xFF") }
        assertThrows(ParseException::class.java) { eval("-5x10") }
        assertEquals(255, eval("0xFF"))
        assertEquals(-255, eval("-0xFF"))
    }

    @Test
    fun `RegexToken reports ParseException for invalid syntax and handles escaped quotes`() {
        assertThrows(ParseException::class.java) { eval("#\"[\"") }
        val regex = eval("#\"a\\\"b\"") as Regex
        assertTrue(regex.matches("a\"b"))
    }

    @Test
    fun `ObjectInstance does not read or mutate enclosing scope for uninitialized property`() {
        val ctx = initVM()
        list(MacroSpec.VAR, Flx.getSymbol("b"), 99L).eval(ctx)
        val decl = ObjectDeclaration(
            "EarlyAccess",
            1,
            listOf(
                PropertyDeclaration(
                    Flx.getSymbol("a"),
                    isMutable = false,
                    initialValue = list(PropertySetter("b"), Flx.getSymbol("this"), 1L),
                ),
                PropertyDeclaration(Flx.getSymbol("b"), isMutable = true, initialValue = 2L),
            ),
            emptyList(),
        )
        list(MacroSpec.VAL, Flx.getSymbol("EarlyAccess.new"), decl).eval(ctx)
        assertThrows(ObjectException::class.java) {
            list(Flx.getSymbol("EarlyAccess.new")).eval(ctx)
        }
        assertEquals(99L, Flx.getSymbol("b").eval(ctx))
    }
}
