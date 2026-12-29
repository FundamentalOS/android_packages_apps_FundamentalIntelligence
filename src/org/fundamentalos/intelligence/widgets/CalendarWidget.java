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

import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.provider.CalendarContract;
import android.text.format.DateUtils;
import android.util.Log;

import org.fundamentalos.intelligence.R;
import org.fundamentalos.intelligence.calendar.CalendarRepository;
import org.fundamentalos.lockscreen.widget.WeatherWidgetKt;
import org.fundamentalos.lockscreen.widget.WidgetContent;
import org.fundamentalos.lockscreen.widget.WidgetLayout;
import org.fundamentalos.lockscreen.widget.WidgetNode;

import java.time.LocalDate;
import java.util.TimeZone;

/** The next event of the calendar with the time left until then. */
class CalendarWidget extends LockscreenWidget {
    private static final String TAG = "FundamentalWidgets";

    /** A sync changes many rows one after another. */
    private static final long SETTLE_MS = 1_000L;

    private final CalendarRepository mRepository;
    private ContentObserver mObserver;
    private Runnable mChanged;
    private long mChangesAt;

    CalendarWidget(Context context, Handler handler) {
        super(context, handler, "calendar", 2);
        mRepository = new CalendarRepository(context);
    }

    @Override
    String name() {
        return context.getString(R.string.widget_calendar);
    }

    @Override
    void start(Runnable changed) {
        mChanged = changed;
        mObserver = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange) {
                handler.removeCallbacks(changed);
                handler.postDelayed(changed, SETTLE_MS);
            }
        };
        try {
            context.getContentResolver().registerContentObserver(
                    CalendarContract.CONTENT_URI, true, mObserver);
        } catch (SecurityException e) {
            Log.w(TAG, "no access to the calendar", e);
        }
    }

    @Override
    void stop() {
        context.getContentResolver().unregisterContentObserver(mObserver);
        handler.removeCallbacks(mChanged);
    }

    @Override
    long changesAt() {
        return mChangesAt;
    }

    @Override
    WidgetContent content() {
        final long now = System.currentTimeMillis();
        // An event further away than the repository looks comes into view without any change.
        mChangesAt = now + DateUtils.HOUR_IN_MILLIS;
        // Where a tap opens the calendar if there is no event; not new for each call.
        final long hour = now - now % DateUtils.HOUR_IN_MILLIS;
        if (!mRepository.hasPermission()) {
            return content(WeatherWidgetKt.calendarLayout(name(), null, null),
                    context.getString(R.string.widget_unavailable, name()), hour, 0);
        }
        final CalendarRepository.Event timed = mRepository.nextTimedEvent();
        if (timed != null) return timed(timed, now);
        final CalendarRepository.Event allDay = mRepository.nextAllDayEvent();
        if (allDay != null) return allDay(allDay);
        final String none = context.getString(R.string.widget_calendar_none);
        return content(WeatherWidgetKt.calendarLayout(name(), none, null), none, hour, 0);
    }

    private WidgetContent timed(CalendarRepository.Event event, long now) {
        final boolean ahead = event.beginMs > now;
        mChangesAt = Math.min(mChangesAt, ahead ? event.beginMs : event.endMs);
        final String time = ahead ? mRepository.formatTime(event)
                : context.getString(R.string.widget_calendar_until, DateUtils.formatDateTime(
                        context, event.endMs, DateUtils.FORMAT_SHOW_TIME));
        return content(
                WeatherWidgetKt.calendarLayout(event.title, time, ahead ? event.beginMs : null),
                event.title + ", " + time, event.beginMs, event.endMs);
    }

    private WidgetContent allDay(CalendarRepository.Event event) {
        // Stored as midnight in UTC, but meant in the time zone where the phone is.
        final long begin = event.beginMs - TimeZone.getDefault().getOffset(event.beginMs);
        final long end = event.endMs - TimeZone.getDefault().getOffset(event.endMs);
        mChangesAt = Math.min(mChangesAt, begin > System.currentTimeMillis() ? begin : end);
        final boolean today =
                event.beginMs / DateUtils.DAY_IN_MILLIS <= LocalDate.now().toEpochDay();
        final String day = today ? context.getString(R.string.widget_calendar_all_day)
                : DateUtils.formatDateTime(context, begin, DateUtils.FORMAT_SHOW_WEEKDAY);
        return content(WeatherWidgetKt.calendarLayout(event.title, day, null),
                event.title + ", " + day, begin, end);
    }

    /** @param openAt the time at which a tap opens the calendar */
    private WidgetContent content(WidgetNode layout, String description, long openAt,
            long validUntil) {
        final WidgetContent content = new WidgetContent();
        content.layout = WidgetLayout.INSTANCE.toJson(layout);
        content.description = description;
        content.open = mRepository.tapIntent(openAt);
        content.sensitive = true;
        content.validUntil = validUntil;
        return content;
    }
}
