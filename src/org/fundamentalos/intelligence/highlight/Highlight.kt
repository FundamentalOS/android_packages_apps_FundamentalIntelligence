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

import android.app.PendingIntent

/** How much something has to do with right now. What is more urgent comes first. */
enum class Urgency {
    /** Always true, for when there is nothing else. */
    Ambient,
    /** Good to know today. */
    Later,
    /** Within the next hour or so. */
    Soon,
    /** Somebody may have to do something in the next minutes. */
    Now,
}

/** One thing worth telling, in a line: a symbol, some words, and details that matter less. */
class Highlight(
    /** What it is about, for instance "calendar". There is at most one highlight for each. */
    val topic: String,
    val urgency: Urgency,
    /** When it happens, in ms since 1970. Of two that are as urgent, the earlier one comes first. */
    val at: Long,
    /** From when on it is wrong. */
    val expiresAt: Long,
    /** Not for the eyes of others, so not on a locked phone. */
    val isPrivate: Boolean,
    val icon: Int,
    val title: String,
    val subtitle: String? = null,
    val details: List<Detail> = emptyList(),
    /** What a screen reader says instead of all of the above. */
    val description: String,
    val open: PendingIntent?,
) {
    class Detail(val icon: Int, val text: String)
}
