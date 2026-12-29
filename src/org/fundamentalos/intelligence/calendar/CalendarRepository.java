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
import android.text.format.DateUtils;
import android.util.Log;

import org.fundamentalos.intelligence.R;

import java.util.TimeZone;

public class CalendarRepository {

    private static final String TAG = "FundamentalCalendarRepo";

    /** How far ahead to look for the next event. */
    private static final long WINDOW_MS = 24L * 60 * 60 * 1000;

    /** A single resolved calendar instance. */
    public static final class Event {
        public final long eventId;
        public final String title;
        public final long beginMs;
        public final long endMs;
        public final boolean allDay;

        Event(long eventId, String title, long beginMs, long endMs, boolean allDay) {
            this.eventId = eventId;
            this.title = title;
            this.beginMs = beginMs;
            this.endMs = endMs;
            this.allDay = allDay;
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
                return new Event(eventId, title, begin, end, allDay);
            }
        } catch (Exception e) {
            Log.w(TAG, "calendar query failed", e);
        }
        return null;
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

    /** Opens the calendar app at that day and time. */
    public PendingIntent tapIntent(long timeMs) {
        final Intent intent = new Intent(Intent.ACTION_VIEW)
                .setData(Uri.parse("content://com.android.calendar/time/" + timeMs))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
