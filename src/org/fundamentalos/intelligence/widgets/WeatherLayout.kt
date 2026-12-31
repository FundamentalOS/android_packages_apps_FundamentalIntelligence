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
import org.fundamentalos.widget.ColumnNode
import org.fundamentalos.widget.Frame
import org.fundamentalos.widget.RowNode
import org.fundamentalos.widget.TextNode
import org.fundamentalos.widget.WidgetAlign
import org.fundamentalos.widget.WidgetNode
import org.fundamentalos.widget.vectorIcon

/** The symbol for a weather code of the WMO as Open-Meteo uses them (0 to 99). A cloud if it is unknown. */
fun weatherIcon(wmo: Int, isDay: Boolean): Int = when (wmo) {
    0, 1 -> if (isDay) R.drawable.ic_widget_weather_sun else R.drawable.ic_widget_weather_moon
    2 -> if (isDay) R.drawable.ic_widget_weather_partly_cloudy else R.drawable.ic_widget_weather_cloud
    45, 48 -> R.drawable.ic_widget_weather_fog
    in 51..67, in 80..82 -> R.drawable.ic_widget_weather_rain
    in 71..77, 85, 86 -> R.drawable.ic_widget_weather_snow
    in 95..99 -> R.drawable.ic_widget_weather_thunder
    else -> R.drawable.ic_widget_weather_cloud
}

private const val TEXT = 15f
private const val ICON = 20f
/** Three lines, their baselines 18.3 dp apart, so that they fill the height of the round widgets. */
private const val GAP = 7.4f
private val WIDE = Frame(top = 2f)
/** Symbols do not make a line any higher than its text. */
private val LINE = Frame(height = 11f)

private fun text(s: String, left: Float, secondary: Boolean = false) =
    TextNode(s, TEXT, 600, frame = Frame(left = left), secondary = secondary)

private fun layout(context: Context, icon: Int, temperature: String, text: String, range: WidgetNode?) =
    ColumnNode(listOfNotNull(
        RowNode(listOf(vectorIcon(context, icon, ICON, LINE), text(temperature, left = 3f))),
        text(text, left = 0f),
        range,
    ), gap = GAP, align = WidgetAlign.Auto, frame = WIDE)

/** The weather, two columns wide. [icon] is a drawable, see [weatherIcon]. The last line needs [high] and [low]. */
fun weatherLayout(context: Context, condition: String, icon: Int, now: Int, high: Int?, low: Int?): WidgetNode {
    // Without the empty sides of the symbol, so that it lines up with the text above.
    fun arrow(id: Int, left: Float) =
        vectorIcon(context, id, ICON, LINE.copy(width = 12f + left, left = left), secondary = true)
    val range = if (high == null || low == null) null else RowNode(listOf(
        arrow(R.drawable.ic_widget_arrow_up, left = 0f), text("$high°", left = 2f, secondary = true),
        arrow(R.drawable.ic_widget_arrow_down, left = 5f), text("$low°", left = 2f, secondary = true),
    ))
    return layout(context, icon, "$now°", condition, range)
}

/** There is no weather. [name] is that of the widget. */
fun noWeatherLayout(context: Context, name: String): WidgetNode =
    layout(context, R.drawable.ic_widget_weather_cloud, "--", name, range = null)
