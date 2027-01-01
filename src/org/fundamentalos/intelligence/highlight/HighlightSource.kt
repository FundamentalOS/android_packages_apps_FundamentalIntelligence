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

import android.content.Context
import android.os.Handler

/** Where highlights of one topic come from. Everything happens on the thread of the handler. */
abstract class HighlightSource(protected val context: Context, protected val handler: Handler) {
    /** Whether it has asked everyone that it needs to. Until then, others may have to wait. */
    open val isReady: Boolean
        get() = true

    /** From now on [changed] is to be called, on that thread, when [highlights] would differ. */
    abstract fun start(changed: () -> Unit)

    abstract fun stop()

    /** Null if there is nothing worth telling. */
    abstract fun highlights(now: Long): List<Highlight>
}
