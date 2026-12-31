/*
 * Copyright (C) 2026-2027 FundamentalOS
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

package org.fundamentalos.intelligence.widgets

import android.os.UserManager
import org.fundamentalos.widget.LockscreenWidgetService as WidgetService
import org.fundamentalos.widget.WidgetTimeline

/** Our widgets of the lock screen. All they need runs only while somebody can see them. */
class LockscreenWidgetService : WidgetService() {
    private val widgets: Map<String, LockscreenWidget> by lazy {
        // Not this service: what the widgets still have to put away on the main thread comes after
        // its end, and by then the system has already taken away what was registered with it.
        val app = applicationContext
        listOf(WeatherWidget(app, handler), CalendarWidget(app, handler), BatteryWidget(app, handler))
            .associateBy { it.id }
    }

    private val started = HashSet<String>()

    override fun onUpdate(id: String): WidgetTimeline? {
        val widget = widgets[id] ?: return null
        if (id !in started) {
            // After unlocking this is called again.
            val unlocked = getSystemService(UserManager::class.java).isUserUnlocked
            if (!unlocked && !widget.worksBeforeUnlock())
                return widget.unavailable()?.let { WidgetTimeline(it) } ?: WidgetTimeline.Unchanged
            started += id
            widget.start { update(id) }
        }
        val content = widget.content() ?: return WidgetTimeline.Unchanged
        return WidgetTimeline(content, updateAt = widget.changesAt())
    }

    override fun onStopWatching(id: String) {
        if (started.remove(id)) widgets.getValue(id).stop()
    }
}
