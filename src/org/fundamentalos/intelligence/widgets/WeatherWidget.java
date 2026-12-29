/*
 * Copyright (C) 2026 FundamentalOS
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

package org.fundamentalos.intelligence.widgets;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;

import org.fundamentalos.intelligence.R;
import org.fundamentalos.intelligence.weather.WeatherRepository;
import org.fundamentalos.lockscreen.widget.WeatherIcon;
import org.fundamentalos.lockscreen.widget.WeatherWidgetKt;
import org.fundamentalos.lockscreen.widget.WidgetContent;
import org.fundamentalos.lockscreen.widget.WidgetLayout;
import org.fundamentalos.lockscreen.widget.WidgetNode;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;

/** The weather now, from the weather app. */
class WeatherWidget extends LockscreenWidget {
    /** How long the weather app has to answer before the widget says that there is no weather. */
    private static final long PATIENCE_MS = 5_000L;

    /** The last snapshot. Kept for the next time the lock screen shows, when the app is still starting. */
    private static Bundle sLast;

    private WeatherRepository mRepository;
    private boolean mWaiting;
    private long mChangesAt;
    private Runnable mTimeout;

    WeatherWidget(Context context, Handler handler) {
        super(context, handler, "weather", 2);
    }

    @Override
    String name() {
        return context.getString(R.string.widget_weather);
    }

    @Override
    void start(Runnable changed) {
        final WeatherRepository repository = new WeatherRepository(context, changed::run);
        mRepository = repository;
        // It connects and reconnects on the main thread.
        context.getMainExecutor().execute(repository::start);
        mWaiting = true;
        mTimeout = () -> {
            mWaiting = false;
            changed.run();
        };
        handler.postDelayed(mTimeout, PATIENCE_MS);
    }

    @Override
    void stop() {
        handler.removeCallbacks(mTimeout);
        context.getMainExecutor().execute(mRepository::stop);
        mRepository = null;
    }

    @Override
    long changesAt() {
        return mChangesAt;
    }

    @Override
    WidgetContent content() {
        final Bundle fresh = mRepository.getCurrent();
        if (fresh != null) sLast = fresh;
        final Bundle weather = sLast;
        final long validUntil =
                weather == null ? 0 : weather.getLong(WeatherRepository.KEY_VALID_UNTIL);
        if (validUntil > System.currentTimeMillis()) return weather(weather, validUntil);
        mChangesAt = 0;
        return fresh == null && mWaiting ? null : noWeather(weather);
    }

    private WidgetContent weather(Bundle weather, long validUntil) {
        final String condition = weather.getString(WeatherRepository.KEY_DESCRIPTION, "");
        final WeatherIcon icon = WeatherWidgetKt.weatherIcon(
                weather.getInt(WeatherRepository.KEY_WMO_CODE, -1),
                weather.getBoolean(WeatherRepository.KEY_IS_DAY, true));
        // Already in the unit that the user has chosen in the weather app.
        final int now = (int) Math.round(weather.getDouble(WeatherRepository.KEY_TEMPERATURE));
        Integer high = null;
        Integer low = null;
        // A snapshot from before midnight has the range of yesterday. The place may be far away.
        final ZoneId zone = zone(weather.getString(WeatherRepository.KEY_TODAY_TIME_ZONE));
        final LocalDate today = LocalDate.now(zone);
        mChangesAt = Math.min(validUntil,
                today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli());
        if (weather.getLong(WeatherRepository.KEY_TODAY_EPOCH_DAY, -1) == today.toEpochDay()
                && weather.containsKey(WeatherRepository.KEY_TODAY_TEMP_MAX)
                && weather.containsKey(WeatherRepository.KEY_TODAY_TEMP_MIN)) {
            high = weather.getInt(WeatherRepository.KEY_TODAY_TEMP_MAX);
            low = weather.getInt(WeatherRepository.KEY_TODAY_TEMP_MIN);
        }
        final String description = high == null
                ? context.getString(R.string.widget_weather_description, condition, now)
                : context.getString(R.string.widget_weather_description_range, condition, now,
                        high, low);
        final WidgetContent content = content(
                WeatherWidgetKt.weatherLayout(condition, icon, now, high, low), description,
                weather);
        content.validUntil = validUntil;
        return content;
    }

    private static ZoneId zone(String name) {
        try {
            return name == null ? ZoneId.systemDefault() : ZoneId.of(name);
        } catch (DateTimeException e) {
            return ZoneId.systemDefault();
        }
    }

    /** Never fetched, too old, or there is no weather app. */
    private WidgetContent noWeather(Bundle old) {
        return content(WeatherWidgetKt.weatherLayout(name(), WeatherIcon.Cloud, null, null, null),
                context.getString(R.string.widget_unavailable, name()), old);
    }

    private WidgetContent content(WidgetNode layout, String description, Bundle weather) {
        final WidgetContent content = new WidgetContent();
        content.layout = WidgetLayout.INSTANCE.toJson(layout);
        content.description = description;
        if (weather != null) {
            content.open = weather.getParcelable(
                    WeatherRepository.KEY_TAP_INTENT, PendingIntent.class);
        }
        if (content.open == null) {
            final Intent app = context.getPackageManager()
                    .getLaunchIntentForPackage(WeatherRepository.WEATHER_PACKAGE);
            if (app != null) {
                content.open = PendingIntent.getActivity(context, 0, app,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            }
        }
        return content;
    }
}
