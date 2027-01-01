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

import android.Manifest
import android.app.PendingIntent
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Handler
import android.provider.Settings
import android.text.format.DateUtils.DAY_IN_MILLIS
import org.fundamentalos.intelligence.R

/** Headphones that will soon be empty. */
class HeadsetHighlights(context: Context, handler: Handler) : HighlightSource(context, handler) {
    private val bluetooth = context.getSystemService(BluetoothManager::class.java)
    private var receiver: BroadcastReceiver? = null

    private val hasPermission: Boolean
        get() =
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED

    override fun start(changed: () -> Unit) {
        if (!hasPermission) return
        receiver =
            object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) = changed()
                }
                .also {
                    val filter = IntentFilter(BluetoothDevice.ACTION_BATTERY_LEVEL_CHANGED)
                    filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                    context.registerReceiver(
                        it,
                        filter,
                        null,
                        handler,
                        Context.RECEIVER_EXPORTED,
                    )
                }
    }

    override fun stop() {
        receiver?.let(context::unregisterReceiver)
        receiver = null
    }

    override fun highlights(now: Long): List<Highlight> {
        val adapter = bluetooth?.adapter ?: return emptyList()
        if (!hasPermission || !adapter.isEnabled) return emptyList()
        val (device, level) =
            adapter.bondedDevices
                .filter {
                    it.isConnected &&
                        it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO
                }
                .map { it to it.batteryLevel }
                .filter { (_, level) -> level in 0..LOW_PERCENT }
                .minByOrNull { (_, level) -> level } ?: return emptyList()
        val name = device.alias ?: device.name ?: return emptyList()
        val percent = context.getString(R.string.highlight_percent, level)
        return listOf(
            Highlight(
                topic = "headset",
                urgency = if (level <= VERY_LOW_PERCENT) Urgency.Now else Urgency.Soon,
                at = now,
                expiresAt = now + DAY_IN_MILLIS,
                isPrivate = false,
                icon = R.drawable.ic_highlight_headset,
                title = name,
                subtitle = percent,
                description = context.getString(R.string.highlight_headset, name, level),
                open =
                    PendingIntent.getActivity(
                        context,
                        0,
                        Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
            )
        )
    }

    private companion object {
        const val LOW_PERCENT = 20
        const val VERY_LOW_PERCENT = 10
    }
}
