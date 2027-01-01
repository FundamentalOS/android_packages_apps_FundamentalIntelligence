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

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.text.format.DateFormat
import android.text.format.DateUtils.HOUR_IN_MILLIS
import java.time.LocalTime
import org.fundamentalos.intelligence.R

/** The next alarm if it is close, and in the evening and at night the one of the morning. */
class AlarmHighlights(context: Context, handler: Handler) : HighlightSource(context, handler) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private var receiver: BroadcastReceiver? = null

    override fun start(changed: () -> Unit) {
        receiver =
            object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) = changed()
                }
                .also {
                    context.registerReceiver(
                        it,
                        IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED),
                        null,
                        handler,
                        Context.RECEIVER_NOT_EXPORTED,
                    )
                }
    }

    override fun stop() {
        receiver?.let(context::unregisterReceiver)
        receiver = null
    }

    override fun highlights(now: Long): List<Highlight> {
        val alarm = alarms.nextAlarmClock ?: return emptyList()
        val ahead = alarm.triggerTime - now
        val hour = LocalTime.now().hour
        val isNight = hour >= 21 || hour < 6
        val urgency =
            when {
                ahead <= 0 -> return emptyList()
                ahead <= HOUR_IN_MILLIS -> Urgency.Soon
                isNight && ahead <= 12 * HOUR_IN_MILLIS -> Urgency.Later
                else -> return emptyList()
            }
        val time = DateFormat.getTimeFormat(context).format(alarm.triggerTime)
        return listOf(
            Highlight(
                topic = "alarm",
                urgency = urgency,
                at = alarm.triggerTime,
                expiresAt = alarm.triggerTime,
                isPrivate = false,
                icon = R.drawable.ic_smartspace_alarm,
                title = time,
                description = context.getString(R.string.highlight_alarm, time),
                open = alarm.showIntent,
            )
        )
    }
}
