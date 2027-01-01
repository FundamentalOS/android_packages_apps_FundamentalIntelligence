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

import android.app.smartspace.SmartspaceAction
import android.app.smartspace.SmartspaceTarget
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Process

/**
 * A highlight as a target of Smartspace: the header is the line itself, the chips are its details.
 * The service that this comes from is [provider].
 */
fun Highlight.toTarget(context: Context, provider: ComponentName): SmartspaceTarget {
    fun action(id: String, icon: Int, title: String) =
        SmartspaceAction.Builder("$topic-$id", title)
            .setIcon(Icon.createWithResource(context, icon))

    val header =
        action("header", icon, title).setSubtitle(subtitle).setContentDescription(description)
    // One of the two is required
    if (open != null) header.setPendingIntent(open) else header.setIntent(Intent())
    return SmartspaceTarget.Builder(topic, provider, Process.myUserHandle())
        .setHeaderAction(header.build())
        .setActionChips(
            details.mapIndexed { i, detail ->
                action("detail$i", detail.icon, detail.text).setIntent(Intent()).build()
            }
        )
        .setSensitive(isPrivate)
        .setScore(urgency.ordinal.toFloat())
        .setCreationTimeMillis(System.currentTimeMillis())
        .setExpiryTimeMillis(expiresAt)
        .build()
}
