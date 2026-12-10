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

import android.os.Handler
import android.os.Looper
import org.fuusio.flx.core.util.Literals
import org.fuusio.flx.core.vm.Ctx
import java.util.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.fixedRateTimer

class PeriodicTimerObservable(ctx: Ctx, private val initialDelay: Long = 0L, private val period: Long = 1000L)
    : Observable(ctx) {

    private var elapsedTime = 0L

    private var timer: Timer? = null
    private var handler: Handler? = null

    override fun doStart(): Boolean {
        if (initialDelay < 0L || period <= 0L) {
            errorMessage = "PeriodicTimerObservable requires initialDelay >= 0 and period > 0"
            return false
        }
        startTimer()
        return true
    }

    override fun doPause() {}

    override fun doResume() {}

    override fun doStop() {
        stopTimer()
    }

    override fun getErrorDescription() = errorMessage.ifEmpty { Literals.EMPTY_STRING }

    private fun startTimer() {
        val mainHandler = Handler(Looper.getMainLooper())
        handler = mainHandler

        timer = fixedRateTimer(
            name = "PeriodicTimerObservable-Timer-${index.incrementAndGet()}",
            daemon = true,
            initialDelay = initialDelay,
            period = period,
        ) {
            if (executionState.isStarted()) {
                val timeNow = System.currentTimeMillis()
                elapsedTime += period
                val elapsed = elapsedTime
                mainHandler.post {
                    if (executionState.isStarted()) dispatch(ctx, arrayOf(timeNow, elapsed))
                }
            }
        }
    }

    private fun stopTimer() {
        timer?.cancel()
        timer?.purge()
        timer = null
        handler?.removeCallbacksAndMessages(null)
        handler = null
    }

    companion object {
        private val index = AtomicInteger(0)
    }

    override fun toString(): String =
        "PeriodicTimerObservable [ initialDelay = $initialDelay, period = $period ]"
}