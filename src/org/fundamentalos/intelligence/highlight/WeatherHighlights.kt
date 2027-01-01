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
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.text.format.DateFormat
import android.text.format.DateUtils.HOUR_IN_MILLIS
import android.text.format.DateUtils.MINUTE_IN_MILLIS
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import org.fundamentalos.intelligence.R
import org.fundamentalos.intelligence.highlight.Highlight.Detail
import org.fundamentalos.intelligence.weather.WeatherRepository
import org.fundamentalos.intelligence.widgets.weatherIcon

/** Rain or snow that is about to start, and the weather now for when there is nothing else. */
class WeatherHighlights(context: Context, handler: Handler) : HighlightSource(context, handler) {
    private var repository: WeatherRepository? = null

    /** Also from the last time: the weather app may have to start first. */
    private var last: Bundle? = null

    override val isReady: Boolean
        get() =
            repository?.current != null ||
                (last?.getLong(WeatherRepository.KEY_VALID_UNTIL) ?: 0) > System.currentTimeMillis()

    override fun start(changed: () -> Unit) {
        val repository = WeatherRepository(context) { handler.post(changed) }
        this.repository = repository
        // It connects and reconnects on the main thread
        context.mainExecutor.execute(repository::start)
    }

    override fun stop() {
        repository?.let { context.mainExecutor.execute(it::stop) }
        repository = null
    }

    override fun highlights(now: Long): List<Highlight> {
        val weather = repository?.current?.also { last = it } ?: last ?: return emptyList()
        val validUntil = weather.getLong(WeatherRepository.KEY_VALID_UNTIL)
        if (validUntil <= now) return emptyList()
        return listOfNotNull(precipitation(weather, now), current(weather, validUntil))
    }

    private fun precipitation(weather: Bundle, now: Long): Highlight? {
        val start = weather.getLong(WeatherRepository.KEY_PRECIPITATION_STARTS_AT)
        val ahead = start - now
        if (ahead <= 0 || ahead > 2 * HOUR_IN_MILLIS) return null
        val isSnow = weather.getBoolean(WeatherRepository.KEY_PRECIPITATION_IS_SNOW)
        val time = DateFormat.getTimeFormat(context).format(start)
        val text =
            context.getString(if (isSnow) R.string.highlight_snow else R.string.highlight_rain, time)
        return Highlight(
            topic = "precipitation",
            urgency = if (ahead <= 30 * MINUTE_IN_MILLIS) Urgency.Now else Urgency.Soon,
            at = start,
            expiresAt = start,
            isPrivate = false,
            icon =
                if (isSnow) R.drawable.ic_widget_weather_snow
                else R.drawable.ic_widget_weather_rain,
            title = text,
            description = text,
            open = openWeather(),
        )
    }

    private fun current(weather: Bundle, validUntil: Long): Highlight {
        // Already in the unit that the user has chosen in the weather app
        val temperature = weather.getDouble(WeatherRepository.KEY_TEMPERATURE).roundToInt()
        val condition = weather.getString(WeatherRepository.KEY_DESCRIPTION, "")
        // A snapshot from before midnight has the range of yesterday. The place may be far away.
        val zone = zone(weather.getString(WeatherRepository.KEY_TODAY_TIME_ZONE))
        val today = LocalDate.now(zone)
        val hasRange =
            weather.getLong(WeatherRepository.KEY_TODAY_EPOCH_DAY, -1) == today.toEpochDay() &&
                weather.containsKey(WeatherRepository.KEY_TODAY_TEMP_MAX) &&
                weather.containsKey(WeatherRepository.KEY_TODAY_TEMP_MIN)
        val high = weather.getInt(WeatherRepository.KEY_TODAY_TEMP_MAX)
        val low = weather.getInt(WeatherRepository.KEY_TODAY_TEMP_MIN)
        val midnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return Highlight(
            topic = "weather",
            urgency = Urgency.Ambient,
            at = Long.MAX_VALUE,
            expiresAt = if (hasRange) minOf(validUntil, midnight) else validUntil,
            isPrivate = false,
            icon =
                weatherIcon(
                    weather.getInt(WeatherRepository.KEY_WMO_CODE, -1),
                    weather.getBoolean(WeatherRepository.KEY_IS_DAY, true),
                ),
            title = "$temperature°",
            details =
                if (!hasRange) emptyList()
                else
                    listOf(
                        Detail(R.drawable.ic_widget_arrow_up, "$high°"),
                        Detail(R.drawable.ic_widget_arrow_down, "$low°"),
                    ),
            description =
                if (!hasRange)
                    context.getString(R.string.widget_weather_description, condition, temperature)
                else
                    context.getString(
                        R.string.widget_weather_description_range,
                        condition,
                        temperature,
                        high,
                        low,
                    ),
            open = openWeather(),
        )
    }

    private fun openWeather(): PendingIntent? =
        context.packageManager
            .getLaunchIntentForPackage(WeatherRepository.WEATHER_PACKAGE)
            ?.let { intent: Intent ->
                PendingIntent.getActivity(
                    context,
                    0,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            }

    private fun zone(name: String?): ZoneId =
        try {
            if (name == null) ZoneId.systemDefault() else ZoneId.of(name)
        } catch (e: DateTimeException) {
            ZoneId.systemDefault()
        }
}
