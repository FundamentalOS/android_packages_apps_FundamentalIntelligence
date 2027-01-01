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

/**
 * Picks what to show. The topic stays while it is being looked at, and from one time to the next
 * unless something else is clearly more important.
 */
class HighlightPicker {
    private var shown: String? = null
    private var shownPublic: String? = null

    /**
     * The one to show, and, if it is private, the one for a locked phone after it.
     *
     * @param isVisible whether somebody is looking at the last pick
     */
    fun pick(candidates: List<Highlight>, now: Long, isVisible: Boolean): List<Highlight> {
        val valid = candidates.filter { it.expiresAt > now }.sortedWith(Order)
        val best = choose(valid, shown, isVisible)
        val public = choose(valid.filterNot { it.isPrivate }, shownPublic, isVisible)
        shown = best?.topic
        shownPublic = public?.topic
        return listOfNotNull(best, public).distinct()
    }

    private fun choose(valid: List<Highlight>, last: String?, isVisible: Boolean): Highlight? {
        val best = valid.firstOrNull() ?: return null
        val same = valid.find { it.topic == last } ?: return best
        return if (isVisible || same.urgency == best.urgency) same else best
    }

    private companion object {
        val Order = compareByDescending<Highlight> { it.urgency }.thenBy { it.at }
    }
}
