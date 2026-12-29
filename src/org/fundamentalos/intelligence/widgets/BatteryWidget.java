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
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Handler;

import org.fundamentalos.intelligence.R;
import org.fundamentalos.lockscreen.widget.BatteryWidgetKt;
import org.fundamentalos.widget.WidgetContent;
import org.fundamentalos.widget.WidgetLayout;

/** The level of the battery, and whether it is being charged. */
class BatteryWidget extends LockscreenWidget {
    private BroadcastReceiver mReceiver;
    private int mPercent;
    private boolean mCharging;
    /** Whether the two above are known. */
    private boolean mKnown;

    BatteryWidget(Context context, Handler handler) {
        super(context, handler, "battery");
    }

    @Override
    boolean worksBeforeUnlock() {
        return true;
    }

    @Override
    void start(Runnable changed) {
        mReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                // It is also sent when only the temperature or the voltage is different.
                if (read(intent)) changed.run();
            }
        };
        // Sticky: the current state is there at once.
        final Intent now = context.registerReceiver(mReceiver,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED), null, handler,
                Context.RECEIVER_NOT_EXPORTED);
        if (now != null) read(now);
    }

    @Override
    void stop() {
        context.unregisterReceiver(mReceiver);
        mKnown = false;
    }

    /** @return whether anything has changed */
    private boolean read(Intent intent) {
        final int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0);
        final int scale = Math.max(1, intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
        final int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS,
                BatteryManager.BATTERY_STATUS_UNKNOWN);
        final int percent = Math.round(level * 100f / scale);
        final boolean charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                && (status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL);
        if (mKnown && percent == mPercent && charging == mCharging) return false;
        mPercent = percent;
        mCharging = charging;
        mKnown = true;
        return true;
    }

    @Override
    WidgetContent content() {
        if (!mKnown) return null;
        final WidgetContent content = new WidgetContent();
        content.layout = WidgetLayout.INSTANCE.toJson(
                BatteryWidgetKt.batteryLayout(mPercent, mCharging));
        content.description = context.getString(mCharging ? R.string.widget_battery_charging
                : R.string.widget_battery_level, mPercent);
        content.open = PendingIntent.getActivity(context, 0,
                new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        content.isPublic = true;
        return content;
    }
}
