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

package org.fundamentalos.intelligence.widgets;

import android.app.AlarmManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.RemoteCallbackList;
import android.os.RemoteException;
import android.os.UserManager;
import android.util.Log;

import org.fundamentalos.widget.IWidgetCallback;
import org.fundamentalos.widget.IWidgetProvider;
import org.fundamentalos.widget.WidgetContent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Hands out our own widgets for the lock screen; res/xml/widgets.xml declares them. SystemUI binds
 * to it, names the widgets on display and draws what it is sent. A widget only works while it is
 * shown. Each user has a process and so a service of their own.
 */
public class LockscreenWidgetService extends Service {

    private static final String TAG = "FundamentalWidgets";

    /** A widget and whether somebody shows it. Only used on the handler's thread. */
    private final class Slot {
        final LockscreenWidget widget;
        boolean active;

        private final AlarmManager.OnAlarmListener mAlarm = () -> publish(this);

        Slot(LockscreenWidget widget) {
            this.widget = widget;
        }

        void setActive(boolean on) {
            if (active == on) return;
            active = on;
            if (on) {
                widget.start(() -> mHandler.post(() -> publish(this)));
            } else {
                mAlarmManager.cancel(mAlarm);
                widget.stop();
            }
        }

        /** Does not wake the phone: while the lock screen is visible it is awake anyway. */
        void setAlarm() {
            mAlarmManager.cancel(mAlarm);
            final long at = widget.changesAt();
            if (at > 0) mAlarmManager.setExact(AlarmManager.RTC, at, TAG, mAlarm, mHandler);
        }
    }

    private final RemoteCallbackList<IWidgetCallback> mCallbacks =
            new RemoteCallbackList<>() {
                @Override
                public void onCallbackDied(IWidgetCallback callback, Object cookie) {
                    mHandler.post(LockscreenWidgetService.this::updateActive);
                }
            };

    /** Unlocked, or another time, time zone, or 12 instead of 24 hours. */
    private final BroadcastReceiver mChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateActive();
            for (Slot slot : mSlots) publish(slot);
        }
    };

    private final List<Slot> mSlots = new ArrayList<>();
    private AlarmManager mAlarmManager;
    private HandlerThread mThread;
    private Handler mHandler;

    @Override
    public void onCreate() {
        super.onCreate();
        mAlarmManager = getSystemService(AlarmManager.class);
        mThread = new HandlerThread(TAG);
        mThread.start();
        mHandler = new Handler(mThread.getLooper());
        // They end on their own thread, after this service. By then the system has already taken
        // away what was registered with it, and doing that a second time throws.
        final Context app = getApplicationContext();
        mSlots.add(new Slot(new WeatherWidget(app, mHandler)));
        mSlots.add(new Slot(new CalendarWidget(app, mHandler)));
        mSlots.add(new Slot(new BatteryWidget(app, mHandler)));
        final IntentFilter filter = new IntentFilter(Intent.ACTION_USER_UNLOCKED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(mChanged, filter, null, mHandler, RECEIVER_NOT_EXPORTED);
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(mChanged);
        mCallbacks.kill();
        mHandler.post(this::updateActive);
        mThread.quitSafely();
        super.onDestroy();
    }

    /** The language may have changed. */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        mHandler.post(() -> {
            for (Slot slot : mSlots) publish(slot);
        });
    }

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }

    private final IWidgetProvider.Stub mBinder = new IWidgetProvider.Stub() {
        @Override
        public int getVersion() {
            return VERSION;
        }

        @Override
        public void setObserved(IWidgetCallback callback, String[] ids) {
            if (callback == null) return;
            final Set<String> shown = ids == null ? Set.of() : new HashSet<>(Arrays.asList(ids));
            mHandler.post(() -> observe(callback, shown));
        }
    };

    private void observe(IWidgetCallback callback, Set<String> ids) {
        mCallbacks.unregister(callback);
        if (!ids.isEmpty()) mCallbacks.register(callback, ids);
        updateActive();
        for (Slot slot : mSlots) {
            if (!ids.contains(slot.widget.id)) continue;
            final WidgetContent content =
                    slot.active ? slot.widget.content() : slot.widget.unavailable();
            if (content != null) send(callback, slot.widget.id, content);
            if (slot.active) slot.setAlarm();
        }
    }

    /** Starts the widgets that somebody shows and stops the others. */
    @SuppressWarnings("unchecked")
    private void updateActive() {
        final Set<String> shown = new HashSet<>();
        final int count = mCallbacks.beginBroadcast();
        for (int i = 0; i < count; i++) {
            shown.addAll((Set<String>) mCallbacks.getBroadcastCookie(i));
        }
        mCallbacks.finishBroadcast();
        final boolean unlocked = getSystemService(UserManager.class).isUserUnlocked();
        for (Slot slot : mSlots) {
            slot.setActive(shown.contains(slot.widget.id)
                    && (unlocked || slot.widget.worksBeforeUnlock()));
        }
    }

    /** Sends the widget to everybody who shows it. */
    private void publish(Slot slot) {
        if (!slot.active) return;
        final WidgetContent content = slot.widget.content();
        if (content != null) {
            mCallbacks.broadcast((callback, ids) -> {
                if (((Set<?>) ids).contains(slot.widget.id)) {
                    send(callback, slot.widget.id, content);
                }
            });
        }
        slot.setAlarm();
    }

    private static void send(IWidgetCallback callback, String id, WidgetContent content) {
        try {
            callback.onContent(id, new WidgetContent[] {content});
        } catch (RemoteException e) {
            Log.w(TAG, "cannot send " + id, e);
        }
    }
}
