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
import android.database.ContentObserver
import android.os.Handler
import android.provider.CalendarContract
import android.text.format.DateUtils.HOUR_IN_MILLIS
import android.text.format.DateUtils.MINUTE_IN_MILLIS
import org.fundamentalos.intelligence.R
import org.fundamentalos.intelligence.calendar.CalendarRepository

/** The next event, shortly before it starts and a little longer. */
class CalendarHighlights(context: Context, handler: Handler) : HighlightSource(context, handler) {
    private val calendar = CalendarRepository(context)
    private var observer: ContentObserver? = null

    override fun start(changed: () -> Unit) {
        if (!calendar.hasPermission()) return
        observer =
            object : ContentObserver(handler) {
                    override fun onChange(selfChange: Boolean) = changed()
                }
                .also {
                    context.contentResolver.registerContentObserver(
                        CalendarContract.CONTENT_URI,
                        true,
                        it,
                    )
                }
    }

    override fun stop() {
        observer?.let(context.contentResolver::unregisterContentObserver)
        observer = null
    }

    override fun highlights(now: Long): List<Highlight> {
        // One that has been running for a while must not hide the next one
        val event = calendar.nextTimedEventFrom(now - LATE_MILLIS) ?: return emptyList()
        val ahead = event.beginMs - now
        val urgency =
            when {
                ahead > 3 * HOUR_IN_MILLIS -> return emptyList()
                ahead > HOUR_IN_MILLIS -> Urgency.Later
                ahead > 15 * MINUTE_IN_MILLIS -> Urgency.Soon
                else -> Urgency.Now
            }
        val time = calendar.formatTime(event)
        return listOf(
            Highlight(
                topic = "calendar",
                urgency = urgency,
                at = event.beginMs,
                expiresAt = minOf(event.beginMs + LATE_MILLIS, event.endMs),
                isPrivate = true,
                icon = R.drawable.ic_smartspace_calendar,
                title = event.title,
                subtitle = time,
                description = "${event.title}, $time",
                open = calendar.tapIntent(event.beginMs),
            )
        )
    }

    private companion object {
        /** So long after the start it can still be news. */
        const val LATE_MILLIS = 10 * MINUTE_IN_MILLIS
    }
}
