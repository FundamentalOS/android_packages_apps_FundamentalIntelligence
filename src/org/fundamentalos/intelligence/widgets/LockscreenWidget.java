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

import android.content.Context;
import android.os.Handler;

import org.fundamentalos.widget.WidgetContent;

/**
 * One widget of the lock screen. Everything runs on the thread of the handler, and only while
 * somebody shows the widget, between start() and stop().
 */
abstract class LockscreenWidget {
    /** As declared in res/xml/widgets.xml. */
    final String id;

    protected final Context context;
    protected final Handler handler;

    LockscreenWidget(Context context, Handler handler, String id) {
        this.context = context;
        this.handler = handler;
        this.id = id;
    }

    /**
     * Whether it can do without what is stored on the phone and without most other apps, until the
     * phone has been unlocked for the first time.
     */
    boolean worksBeforeUnlock() {
        return false;
    }

    /** From now on {@code changed} is to be called, on any thread, when content() has changed. */
    abstract void start(Runnable changed);

    abstract void stop();

    /**
     * What to show now; also says so if there is no data. Null only while it is still being
     * fetched: the lock screen then keeps what it has.
     */
    abstract WidgetContent content();

    /** Says that there is nothing to show, for the time before the first unlock. */
    WidgetContent unavailable() {
        return null;
    }

    /** When content() changes by itself because time passes, in ms since 1970; 0: never. */
    long changesAt() {
        return 0;
    }
}
