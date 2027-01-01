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

/*
 * FundamentalOS — FundamentalIntelligence
 *
 * Reads the next upcoming (or ongoing) calendar event through CalendarContract, for the
 * smartspace calendar card and the lock screen widget. No Google Play Services; the platform
 * calendar provider only. Requires READ_CALENDAR (pre-granted via default-permissions, since
 * there is no UI to request a runtime permission).
 */
package org.fundamentalos.intelligence.calendar;

import android.Manifest;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.Log;

import org.fundamentalos.intelligence.R;

import java.util.TimeZone;

public class CalendarRepository {

    private static final String TAG = "FundamentalCalendarRepo";

    /** Of a title or a place, in characters. */
    private static final int MAX_LENGTH = 200;

    /** How far ahead to look for the next event. */
    private static final long WINDOW_MS = 24L * 60 * 60 * 1000;

    /** A single resolved calendar instance. */
    public static final class Event {
        public final long eventId;
        public final String title;
        public final long beginMs;
        public final long endMs;
        public final boolean allDay;
        /** Null if there is none. */
        public final String place;

        Event(long eventId, String title, long beginMs, long endMs, boolean allDay,
                String place) {
            this.eventId = eventId;
            this.title = title;
            this.beginMs = beginMs;
            this.endMs = endMs;
            this.allDay = allDay;
            this.place = place;
        }
    }

    private final Context context;

    public CalendarRepository(Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean hasPermission() {
        return context.checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * The soonest event whose end is still in the future, beginning within the look-ahead window.
     * Recurrences are expanded by querying CalendarContract.Instances over [now, now + window].
     * Returns null when there is no such event (or no permission).
     */
    public Event nextEvent() {
        final Event timed = nextTimedEvent();
        final Event allDay = nextAllDayEvent();
        if (timed == null || allDay == null) return timed == null ? allDay : timed;
        final long begin = allDay.beginMs - TimeZone.getDefault().getOffset(allDay.beginMs);
        return begin <= timed.beginMs ? allDay : timed;
    }

    /** As {@link #nextEvent()}, but only events that have a time of day. */
    public Event nextTimedEvent() {
        return query(System.currentTimeMillis(),
                " AND " + CalendarContract.Instances.ALL_DAY + " = 0");
    }

    /** As {@link #nextTimedEvent()}, but not one that has started before that time. */
    public Event nextTimedEventFrom(long timeMs) {
        return query(System.currentTimeMillis(),
                " AND " + CalendarContract.Instances.ALL_DAY + " = 0"
                        + " AND " + CalendarContract.Instances.BEGIN + " >= " + timeMs);
    }

    /** As {@link #nextEvent()}, but only events that take whole days. */
    public Event nextAllDayEvent() {
        // They last from midnight to midnight in UTC, whatever the time zone is.
        final long now = System.currentTimeMillis();
        return query(now + TimeZone.getDefault().getOffset(now),
                " AND " + CalendarContract.Instances.ALL_DAY + " = 1");
    }

    private Event query(long now, String condition) {
        if (!hasPermission()) {
            return null;
        }

        final Uri.Builder builder = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(builder, now);
        ContentUris.appendId(builder, now + WINDOW_MS);

        final String[] projection = {
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.EVENT_LOCATION,
        };
        // Not yet ended and shown on a visible calendar; soonest first.
        final String selection = CalendarContract.Instances.END + " >= ? AND "
                + CalendarContract.Instances.VISIBLE + " = 1" + condition;
        final String[] args = { String.valueOf(now) };
        final String sortOrder = CalendarContract.Instances.BEGIN + " ASC";

        try (Cursor c = context.getContentResolver()
                .query(builder.build(), projection, selection, args, sortOrder)) {
            if (c != null && c.moveToFirst()) {
                final long eventId = c.getLong(0);
                String title = c.getString(1);
                final long begin = c.getLong(2);
                final long end = c.getLong(3);
                final boolean allDay = c.getInt(4) != 0;
                if (title == null || title.trim().isEmpty()) {
                    title = context.getString(R.string.calendar_no_title);
                }
                String place = c.getString(5);
                if (place != null) {
                    // Some calendars put a whole address in it, one part in each line.
                    place = place.trim().lines().findFirst().orElse("");
                }
                return new Event(eventId, shorten(title), begin, end, allDay,
                        place == null || place.isEmpty() ? null : shorten(place));
            }
        } catch (Exception e) {
            Log.w(TAG, "calendar query failed", e);
        }
        return null;
    }

    /** Nobody sees more of it, and the lock screen does not take a layout of any length. */
    private static String shorten(String s) {
        final int length = Math.min(s.codePointCount(0, s.length()), MAX_LENGTH);
        return s.substring(0, s.offsetByCodePoints(0, length));
    }

    /** A short, locale-formatted time for the event: a time today, a weekday+time otherwise. */
    public String formatTime(Event event) {
        if (event.allDay) {
            return DateUtils.formatDateTime(context, event.beginMs,
                    DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH
                            | DateUtils.FORMAT_UTC);
        }
        int flags = DateUtils.FORMAT_SHOW_TIME;
        if (!DateUtils.isToday(event.beginMs)) {
            flags |= DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY;
        }
        return DateUtils.formatDateTime(context, event.beginMs, flags);
    }

    /**
     * From when to when an event is that has a time of day. If it is on another day, only the
     * weekday and when it starts; if it has been running since another day, only when it ends.
     */
    public String formatRange(Event event, long now) {
        if (!DateUtils.isToday(event.beginMs)) {
            if (event.beginMs > now) return formatTime(event);
            return context.getString(R.string.widget_calendar_until, formatEnd(event, now));
        }
        final String range;
        if (DateUtils.isToday(event.endMs)) {
            range = DateUtils.formatDateRange(context, event.beginMs, event.endMs,
                    DateUtils.FORMAT_SHOW_TIME);
        } else if (event.endMs - event.beginMs < DateUtils.DAY_IN_MILLIS) {
            // Over midnight, where formatDateRange() would add both dates.
            range = DateUtils.formatDateTime(context, event.beginMs, DateUtils.FORMAT_SHOW_TIME)
                    + "\u2009\u2013\u2009"
                    + DateUtils.formatDateTime(context, event.endMs, DateUtils.FORMAT_SHOW_TIME);
        } else if (event.beginMs > now) {
            return formatTime(event);
        } else {
            return context.getString(R.string.widget_calendar_until, formatEnd(event, now));
        }
        // "11:30 AM – 12:30 PM" is too wide for the widget.
        return DateFormat.is24HourFormat(context) ? range
                : range.replaceAll("[\\s\\u202f\\u2009\\u00a0]+", "");
    }

    private String formatEnd(Event event, long now) {
        int flags = DateUtils.FORMAT_SHOW_TIME;
        if (event.endMs - now >= 6 * DateUtils.DAY_IN_MILLIS) {
            flags = DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH;
        } else if (!DateUtils.isToday(event.endMs)) {
            flags |= DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY;
        }
        return DateUtils.formatDateTime(context, event.endMs, flags);
    }

    /** Opens the calendar app at that day and time. */
    public PendingIntent tapIntent(long timeMs) {
        final Intent intent = new Intent(Intent.ACTION_VIEW)
                .setData(Uri.parse("content://com.android.calendar/time/" + timeMs))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
