/*
 * Copyright (C) 2027 FundamentalOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.fundamentalos.intelligence.highlight

import android.content.Context
import android.os.Handler
import android.util.Log

/**
 * Works only while somebody looks: the sources are asked when the panel opens, and listen to
 * changes until it is closed.
 *
 * @param publish called on the thread of the handler with what there is to show, the best first
 */
class HighlightEngine(
    context: Context,
    private val handler: Handler,
    private val publish: (List<Highlight>) -> Unit,
) {
    private val sources =
        listOf(
            CalendarHighlights(context, handler),
            AlarmHighlights(context, handler),
            HeadsetHighlights(context, handler),
            WeatherHighlights(context, handler),
        )
    private val picker = HighlightPicker()
    private var isVisible = false
    private var isWaiting = false
    private var hasPicked = false
    private val update = Runnable { update() }
    private val giveUpWaiting = Runnable { pick() }

    fun show() {
        handler.post {
            if (isVisible) return@post
            isVisible = true
            isWaiting = true
            hasPicked = false
            for (source in sources) {
                source.start {
                    // Often many things change at once, for instance while a calendar is synced
                    handler.removeCallbacks(update)
                    handler.postDelayed(update, if (isWaiting) 0 else TOGETHER_MILLIS)
                }
            }
            // The topic must not change any more once it is there, so give all the same chance
            handler.postDelayed(giveUpWaiting, PATIENCE_MILLIS)
            update()
        }
    }

    fun hide() {
        handler.post {
            if (!isVisible) return@post
            isVisible = false
            handler.removeCallbacks(update)
            handler.removeCallbacks(giveUpWaiting)
            sources.forEach { it.stop() }
        }
    }

    private fun update() {
        // The weather app may still have something to say after it has been stopped
        if (!isVisible) return
        if (!isWaiting || sources.all { it.isReady }) pick()
    }

    private fun pick() {
        isWaiting = false
        handler.removeCallbacks(giveUpWaiting)
        handler.removeCallbacks(update)
        val now = System.currentTimeMillis()
        val candidates = sources.flatMap { source ->
            try {
                source.highlights(now)
            } catch (e: RuntimeException) {
                // For instance without a permission. The others can do without it.
                Log.w(TAG, "no highlights from ${source.javaClass.simpleName}", e)
                emptyList()
            }
        }
        val picked = picker.pick(candidates, now, isVisible = hasPicked)
        // What was picked before nothing was there does not count as seen
        hasPicked = picked.isNotEmpty()
        publish(picked)
        picked.minOfOrNull { it.expiresAt }?.let { handler.postDelayed(update, it - now) }
    }

    private companion object {
        const val TAG = "FundamentalHighlights"
        const val PATIENCE_MILLIS = 500L
        const val TOGETHER_MILLIS = 100L
    }
}
