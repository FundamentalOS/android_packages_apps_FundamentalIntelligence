/*
 * Copyright (C) 2026-2027 FundamentalOS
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

package org.fundamentalos.intelligence.smartspace;

import android.app.PendingIntent;
import android.app.smartspace.SmartspaceAction;
import android.app.smartspace.SmartspaceConfig;
import android.app.smartspace.SmartspaceSessionId;
import android.app.smartspace.SmartspaceTarget;
import android.app.smartspace.SmartspaceTargetEvent;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.service.smartspace.SmartspaceService;
import android.util.Log;

import org.fundamentalos.intelligence.R;
import org.fundamentalos.intelligence.calendar.CalendarRepository;
import org.fundamentalos.intelligence.highlight.Highlight;
import org.fundamentalos.intelligence.highlight.HighlightEngine;
import org.fundamentalos.intelligence.highlight.HighlightTargetsKt;
import org.fundamentalos.intelligence.weather.WeatherRepository;

import kotlin.Unit;

import java.util.ArrayList;
import java.util.List;

/**
 * The provider of Smartspace. For the header of the quick settings it tells one thing, which
 * {@link HighlightEngine} picks. The screen saver and the widgets of tablets get the cards that
 * AOSP knows, for the weather and the next event. The lock screen has widgets for both.
 */
public class FundamentalSmartspaceService extends SmartspaceService
        implements WeatherRepository.Listener {

    private static final String TAG = "FundamentalSmartspace";

    private static final long TWO_HOURS_MS = 2 * 60 * 60 * 1000L;

    /** The quick settings. SystemUI knows this name too. */
    private static final String SURFACE_SHADE = "fundamental_shade";
    private static final String SURFACE_LOCK_SCREEN = "lockscreen";

    private final List<SmartspaceSessionId> mShadeSessions = new ArrayList<>();
    private final List<SmartspaceSessionId> mCardSessions = new ArrayList<>();

    private HandlerThread mThread;
    private HighlightEngine mHighlights;
    /** Only there while somebody wants cards. */
    private WeatherRepository mWeather;
    private CalendarRepository mCalendar;

    @Override
    public void onCreate() {
        super.onCreate();
        mCalendar = new CalendarRepository(this);
        mThread = new HandlerThread("highlights");
        mThread.start();
        mHighlights = new HighlightEngine(
                this, new Handler(mThread.getLooper()), highlights -> {
                    final ComponentName provider = new ComponentName(this, getClass());
                    final List<SmartspaceTarget> targets = new ArrayList<>();
                    for (Highlight highlight : highlights) {
                        targets.add(HighlightTargetsKt.toTarget(highlight, this, provider));
                    }
                    getMainExecutor().execute(() -> {
                        for (SmartspaceSessionId id : mShadeSessions) {
                            updateSmartspaceTargets(id, targets);
                        }
                    });
                    return Unit.INSTANCE;
                });
    }

    @Override
    public void onDestroy() {
        mHighlights.hide();
        // After what hide() still has to do there
        mThread.quitSafely();
        if (mWeather != null) {
            mWeather.stop();
            mWeather = null;
        }
        super.onDestroy();
    }

    @Override
    public void onCreateSmartspaceSession(SmartspaceConfig config, SmartspaceSessionId sessionId) {
        final String surface = config.getUiSurface();
        Log.i(TAG, "new session for " + surface);
        if (SURFACE_SHADE.equals(surface)) {
            if (!mShadeSessions.contains(sessionId)) mShadeSessions.add(sessionId);
        } else if (!SURFACE_LOCK_SCREEN.equals(surface)) {
            if (!mCardSessions.contains(sessionId)) mCardSessions.add(sessionId);
            if (mWeather == null) {
                mWeather = new WeatherRepository(this, this);
                mWeather.start();
            }
            pushCards(sessionId);
        }
    }

    @Override
    public void onRequestSmartspaceUpdate(SmartspaceSessionId sessionId) {
        if (mCardSessions.contains(sessionId)) pushCards(sessionId);
    }

    @Override
    public void notifySmartspaceEvent(SmartspaceSessionId sessionId, SmartspaceTargetEvent event) {
        if (!mShadeSessions.contains(sessionId)) return;
        switch (event.getEventType()) {
            case SmartspaceTargetEvent.EVENT_UI_SURFACE_SHOWN -> mHighlights.show();
            case SmartspaceTargetEvent.EVENT_UI_SURFACE_HIDDEN -> mHighlights.hide();
            default -> { }
        }
    }

    @Override
    public void onDestroySmartspaceSession(SmartspaceSessionId sessionId) {
        endSession(sessionId);
    }

    @Override
    public void onDestroy(SmartspaceSessionId sessionId) {
        endSession(sessionId);
    }

    private void endSession(SmartspaceSessionId sessionId) {
        if (mShadeSessions.remove(sessionId) && mShadeSessions.isEmpty()) mHighlights.hide();
        if (mCardSessions.remove(sessionId) && mCardSessions.isEmpty()) {
            mWeather.stop();
            mWeather = null;
        }
    }

    /** The weather has changed. */
    @Override
    public void onWeatherChanged() {
        for (SmartspaceSessionId sessionId : mCardSessions) pushCards(sessionId);
    }

    private void pushCards(SmartspaceSessionId sessionId) {
        final List<SmartspaceTarget> targets = new ArrayList<>();
        final SmartspaceTarget weather = buildWeatherTarget();
        if (weather != null) targets.add(weather);
        final SmartspaceTarget calendar = buildCalendarTarget();
        if (calendar != null) targets.add(calendar);
        updateSmartspaceTargets(sessionId, targets);
    }

    /** Builds the weather target from the cached snapshot, or null if none. */
    private SmartspaceTarget buildWeatherTarget() {
        final Bundle wx = mWeather != null ? mWeather.getCurrent() : null;
        if (wx == null) {
            return null;
        }

        final long now = System.currentTimeMillis();

        final double temperature = wx.getDouble(WeatherRepository.KEY_TEMPERATURE);
        final boolean useCelsius = wx.getBoolean(WeatherRepository.KEY_USE_CELSIUS, true);
        final int wmoCode = wx.getInt(WeatherRepository.KEY_WMO_CODE, -1);
        final boolean isDay = wx.getBoolean(WeatherRepository.KEY_IS_DAY, true);
        final String description = wx.getString(WeatherRepository.KEY_DESCRIPTION, "");
        final long validUntil = wx.getLong(WeatherRepository.KEY_VALID_UNTIL, 0L);

        final long tempRounded = Math.round(temperature);
        final String tempText = tempRounded + "°";

        // Condition icon from the snapshot, else fall back to the bundled test icon.
        Icon icon = wx.getParcelable(WeatherRepository.KEY_CONDITION_ICON, Icon.class);
        if (icon == null) {
            icon = Icon.createWithResource(getPackageName(), R.drawable.ic_weather_test);
        }

        final PendingIntent tapIntent =
                wx.getParcelable(WeatherRepository.KEY_TAP_INTENT, PendingIntent.class);

        // --- headerAction (smartspace weather row) ---
        SmartspaceAction.Builder headerBuilder =
                new SmartspaceAction.Builder("wx-header", tempText)
                        .setIcon(icon)
                        .setContentDescription(description);
        if (tapIntent != null) {
            headerBuilder.setPendingIntent(tapIntent);
        } else {
            headerBuilder.setIntent(new Intent(Intent.ACTION_MAIN)); // placeholder, never tapped
        }
        SmartspaceAction header = headerBuilder.build();

        // --- baseAction.extras (clock-face weather via WeatherData.fromBundle) ---
        // Contract: description(String), state(Int 0..31), use_celsius(Boolean),
        // temperature(String). temperature MUST be a String or the whole thing is dropped.
        Bundle extras = new Bundle();
        extras.putString("description", description);
        extras.putInt("state", wmoToState(wmoCode, isDay));
        extras.putBoolean("use_celsius", useCelsius);
        extras.putString("temperature", String.valueOf(tempRounded));

        SmartspaceAction base = new SmartspaceAction.Builder("wx-base", tempText)
                .setExtras(extras)
                .build();

        ComponentName cn = new ComponentName(this, FundamentalSmartspaceService.class);

        final long expiry = (validUntil > now) ? validUntil : (now + TWO_HOURS_MS);

        return new SmartspaceTarget.Builder("wx-v0b", cn, Process.myUserHandle())
                .setFeatureType(SmartspaceTarget.FEATURE_WEATHER)
                .setHeaderAction(header)
                .setBaseAction(base)
                .setCreationTimeMillis(now - 60_000L)
                .setExpiryTimeMillis(expiry)
                .build();
    }

    /** Builds the calendar target from the next upcoming event, or null if none / no permission. */
    private SmartspaceTarget buildCalendarTarget() {
        final CalendarRepository.Event event = mCalendar != null ? mCalendar.nextEvent() : null;
        if (event == null) {
            return null;
        }

        final long now = System.currentTimeMillis();
        final String timeText = mCalendar.formatTime(event);

        final Icon icon = Icon.createWithResource(getPackageName(), R.drawable.ic_smartspace_calendar);

        SmartspaceAction.Builder headerBuilder =
                new SmartspaceAction.Builder("cal-header", event.title)
                        .setIcon(icon)
                        .setContentDescription(
                                timeText.isEmpty() ? event.title : (event.title + ", " + timeText));
        if (!timeText.isEmpty()) {
            headerBuilder.setSubtitle(timeText);
        }
        headerBuilder.setPendingIntent(mCalendar.tapIntent(event.beginMs));
        SmartspaceAction header = headerBuilder.build();

        ComponentName cn = new ComponentName(this, FundamentalSmartspaceService.class);
        // Keep it around until a couple of hours after it starts, then let it drop.
        final long expiry = Math.max(event.beginMs, now) + TWO_HOURS_MS;

        return new SmartspaceTarget.Builder("cal-v0", cn, Process.myUserHandle())
                .setFeatureType(SmartspaceTarget.FEATURE_CALENDAR)
                .setHeaderAction(header)
                .setCreationTimeMillis(now)
                .setExpiryTimeMillis(expiry)
                .build();
    }

    /**
     * Maps a WMO weather interpretation code (open-meteo style, 0..99) to a
     * WeatherData.WeatherStateIcon id (0..31), selecting the day/night variant
     * from isDay where one exists. Unmapped codes fall back to CLOUDY(9).
     *
     * WeatherStateIcon ids used here:
     *   1 SUNNY / 2 CLEAR_NIGHT / 3 MOSTLY_SUNNY / 4 MOSTLY_CLEAR_NIGHT
     *   5 PARTLY_CLOUDY / 6 PARTLY_CLOUDY_NIGHT / 9 CLOUDY / 10 HAZE_FOG_DUST_SMOKE
     *   11 DRIZZLE / 12 HEAVY_RAIN / 13 SHOWERS_RAIN
     *   14 SCATTERED_SHOWERS_DAY / 15 SCATTERED_SHOWERS_NIGHT
     *   16 ISOLATED_SCATTERED_TSTORMS_DAY / 17 ISOLATED_SCATTERED_TSTORMS_NIGHT
     *   18 STRONG_TSTORMS / 21 FLURRIES / 22 HEAVY_SNOW / 25 SNOW_SHOWERS_SNOW
     *   23 SCATTERED_SNOW_SHOWERS_DAY / 24 SCATTERED_SNOW_SHOWERS_NIGHT
     *   31 WINTRY_MIX_RAIN_SNOW
     */
    private static int wmoToState(int wmo, boolean isDay) {
        switch (wmo) {
            case 0:  return isDay ? 1 : 2;    // clear sky
            case 1:  return isDay ? 3 : 4;    // mainly clear
            case 2:  return isDay ? 5 : 6;    // partly cloudy
            case 3:  return 9;                // overcast -> CLOUDY
            case 45:
            case 48: return 10;               // fog / rime fog -> HAZE_FOG_DUST_SMOKE
            case 51:
            case 53:
            case 55: return 11;               // drizzle -> DRIZZLE
            case 56:
            case 57: return 31;               // freezing drizzle -> WINTRY_MIX_RAIN_SNOW
            case 61:
            case 63: return 13;               // rain slight/moderate -> SHOWERS_RAIN
            case 65: return 12;               // rain heavy -> HEAVY_RAIN
            case 66:
            case 67: return 31;               // freezing rain -> WINTRY_MIX_RAIN_SNOW
            case 71:
            case 73: return 25;               // snow slight/moderate -> SNOW_SHOWERS_SNOW
            case 75: return 22;               // snow heavy -> HEAVY_SNOW
            case 77: return 21;               // snow grains -> FLURRIES
            case 80:
            case 81: return isDay ? 14 : 15;  // rain showers slight/moderate
            case 82: return 12;               // rain showers violent -> HEAVY_RAIN
            case 85: return isDay ? 23 : 24;  // snow showers slight
            case 86: return 22;               // snow showers heavy -> HEAVY_SNOW
            case 95: return isDay ? 16 : 17;  // thunderstorm
            case 96:
            case 99: return 18;               // thunderstorm with hail -> STRONG_TSTORMS
            default: return 9;                // safe default -> CLOUDY
        }
    }
}
