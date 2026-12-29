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

import org.fundamentalos.lockscreen.widget.ILockscreenWidgetCallback;
import org.fundamentalos.lockscreen.widget.ILockscreenWidgetProvider;
import org.fundamentalos.lockscreen.widget.WidgetContent;
import org.fundamentalos.lockscreen.widget.WidgetInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Hands out the widgets of the lock screen. SystemUI and the lock screen editor bind to it, name
 * the widgets they show and draw what they are sent. A widget only works while it is shown. Each
 * user has a process and so a service of their own.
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

    private final RemoteCallbackList<ILockscreenWidgetCallback> mCallbacks =
            new RemoteCallbackList<>() {
                @Override
                public void onCallbackDied(ILockscreenWidgetCallback callback, Object cookie) {
                    mHandler.post(LockscreenWidgetService.this::updateActive);
                }
            };

    private final BroadcastReceiver mUnlocked = new BroadcastReceiver() {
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
        // In the order in which the editor shows them.
        mSlots.add(new Slot(new WeatherWidget(this, mHandler)));
        mSlots.add(new Slot(new CalendarWidget(this, mHandler)));
        registerReceiver(mUnlocked, new IntentFilter(Intent.ACTION_USER_UNLOCKED), null, mHandler,
                RECEIVER_NOT_EXPORTED);
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(mUnlocked);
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
            mCallbacks.broadcast(callback -> {
                try {
                    callback.onWidgetsChanged();
                } catch (RemoteException ignored) {
                    // Gone; the list notices by itself.
                }
            });
            for (Slot slot : mSlots) publish(slot);
        });
    }

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }

    private final ILockscreenWidgetProvider.Stub mBinder = new ILockscreenWidgetProvider.Stub() {
        @Override
        public int getVersion() {
            return VERSION;
        }

        @Override
        public List<WidgetInfo> getWidgets() {
            final List<WidgetInfo> widgets = new ArrayList<>();
            for (Slot slot : mSlots) {
                final WidgetInfo info = new WidgetInfo();
                info.id = slot.widget.id;
                info.name = slot.widget.name();
                info.columns = slot.widget.columns;
                widgets.add(info);
            }
            return widgets;
        }

        @Override
        public void setObserved(ILockscreenWidgetCallback callback, String[] ids) {
            if (callback == null) return;
            final Set<String> shown = ids == null ? Set.of() : new HashSet<>(Arrays.asList(ids));
            mHandler.post(() -> observe(callback, shown));
        }
    };

    private void observe(ILockscreenWidgetCallback callback, Set<String> ids) {
        mCallbacks.unregister(callback);
        if (!ids.isEmpty()) mCallbacks.register(callback, ids);
        updateActive();
        for (Slot slot : mSlots) {
            if (!slot.active || !ids.contains(slot.widget.id)) continue;
            final WidgetContent content = slot.widget.content();
            if (content != null) send(callback, slot.widget.id, content);
            slot.setAlarm();
        }
    }

    /** Starts the widgets that somebody shows and stops the others. */
    @SuppressWarnings("unchecked")
    private void updateActive() {
        final Set<String> shown = new HashSet<>();
        // Before the first unlock neither the weather app nor the calendar can run.
        if (getSystemService(UserManager.class).isUserUnlocked()) {
            final int count = mCallbacks.beginBroadcast();
            for (int i = 0; i < count; i++) {
                shown.addAll((Set<String>) mCallbacks.getBroadcastCookie(i));
            }
            mCallbacks.finishBroadcast();
        }
        for (Slot slot : mSlots) slot.setActive(shown.contains(slot.widget.id));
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

    private static void send(ILockscreenWidgetCallback callback, String id, WidgetContent content) {
        try {
            callback.onContent(id, content);
        } catch (RemoteException e) {
            Log.w(TAG, "cannot send " + id, e);
        }
    }
}
