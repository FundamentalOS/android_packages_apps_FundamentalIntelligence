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

package org.fundamentalos.intelligence.widgets

import org.fundamentalos.widget.ColumnNode
import org.fundamentalos.widget.Frame
import org.fundamentalos.widget.LineNode
import org.fundamentalos.widget.RowNode
import org.fundamentalos.widget.TextNode
import org.fundamentalos.widget.WidgetNode

/** A little larger than the text of the weather, with its baselines where those of the weather are. */
private const val EVENT = 16f
private const val DETAIL = 15f
private val FRAME = Frame(top = 1.2f)

/**
 * An event of the calendar, two columns wide. [time] is when it is, null if that is not known. The last line is the
 * [place], or else the time left until [until], or there is none.
 */
fun calendarLayout(title: String, time: String?, place: String?, until: Long?): WidgetNode {
    val last = when {
        place != null -> TextNode(place, DETAIL, 500, secondary = true)
        until != null -> TextNode("", DETAIL, 500, until = until, secondary = true)
        else -> null
    }
    return RowNode(listOf(
        LineNode(Frame(5f, if (last == null) 36f else 54f), alpha = .9f, secondary = true),
        ColumnNode(listOfNotNull(TextNode(time ?: "--", EVENT, 600), TextNode(title, EVENT, 500), last), gap = 6.7f),
    ), gap = 4f, frame = FRAME)
}
