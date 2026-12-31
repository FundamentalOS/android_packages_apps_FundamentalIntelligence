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

import android.content.Context
import org.fundamentalos.intelligence.R
import org.fundamentalos.widget.Frame
import org.fundamentalos.widget.RingNode
import org.fundamentalos.widget.StackNode
import org.fundamentalos.widget.TextNode
import org.fundamentalos.widget.WidgetNode
import org.fundamentalos.widget.vectorIcon

/** The level in a ring, one column wide. While charging the ring makes room for a bolt at the top. */
fun batteryLayout(context: Context, percent: Int, isCharging: Boolean): WidgetNode = StackNode(listOfNotNull(
    RingNode(percent / 100f, stroke = 5f, gap = if (isCharging) 49f else 0f),
    TextNode("$percent", 18f, 600),
    // Its middle is on the ring; it stands out a little at the top.
    if (isCharging) vectorIcon(context, R.drawable.ic_widget_bolt, 20f, Frame(height = 58f, bottom = 46f)) else null,
))
