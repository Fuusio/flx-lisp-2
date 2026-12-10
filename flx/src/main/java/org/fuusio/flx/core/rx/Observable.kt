/*
 * Copyright (C) 2016 - 2021 Marko Salmela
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
package org.fuusio.flx.core.rx

import org.fuusio.flx.core.function.FunctionObject
import org.fuusio.flx.core.vm.*

abstract class Observable(protected val ctx: Ctx) : VmObserver {

    protected var errorMessage = "Unknown error"
    @Volatile
    protected var executionState: ExecutionState = ExecutionState.IDLE
    protected lateinit var subscription: Subscription

    private val observerFunctions = mutableListOf<FunctionObject>()

    fun subscribe(observer: FunctionObject): Subscription {
        synchronized(observerFunctions) {
            observerFunctions.add(observer)
        }
        subscription = Subscription(this, observer)
        return subscription
    }

    fun unsubscribe(subscription: Subscription) {
        synchronized(observerFunctions) {
            observerFunctions.remove(subscription.observer)
        }
    }

    fun dispatch(ctx: Ctx, eventArgs: Array<Any>) {
        if (!executionState.isStarted()) return
        val snapshot = synchronized(observerFunctions) { observerFunctions.toList() }
        snapshot.forEach { function -> function.call(ctx, eventArgs) }
    }

    fun start(): Boolean =
        when (executionState) {
            ExecutionState.IDLE -> {
                val vm = ctx.getFlxVm()
                executionState = ExecutionState.STARTED
                val started = try {
                    doStart()
                } catch (e: Exception) {
                    errorMessage = e.message ?: e.javaClass.simpleName
                    false
                }
                if (started) {
                    vm.addObserver(this)
                    true
                } else {
                    executionState = ExecutionState.IDLE
                    false
                }
            }
            else -> { false }
        }

    fun pause() {
        when (executionState) {
            ExecutionState.STARTED -> {
                executionState = ExecutionState.PAUSED
                doPause()
            }
            else -> {}
        }
    }

    fun resume() {
        when (executionState) {
            ExecutionState.PAUSED -> {
                executionState = ExecutionState.STARTED
                doResume()
            }
            else -> {}
        }
    }

    fun stop() {
        when (executionState) {
            ExecutionState.STARTED, ExecutionState.PAUSED -> {
                executionState = ExecutionState.STOPPED
                ctx.vm?.removeObserver(this)
                doStop()
                synchronized(observerFunctions) {
                    observerFunctions.clear()
                }
            }
            else -> {}
        }
    }

    abstract fun doStart(): Boolean

    abstract fun doPause()

    abstract fun doResume()

    abstract fun doStop()

    override fun onStarted(vm: FlxVM) {}

    override fun onPaused(vm: FlxVM) {
        pause()
    }

    override fun onResumed(vm: FlxVM) {
        resume()
    }

    override fun onStopped(vm: FlxVM) {
        stop()
    }

    open fun getErrorDescription(): String = errorMessage
}