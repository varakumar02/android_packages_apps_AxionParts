/*
 * Copyright 2025-2026 AxionOS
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

package com.android.axion.axionparts.ui.screens.kernel

import android.content.ContentResolver
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.android.axion.axionparts.R
import com.android.internal.kernel.AxKernelControl
import com.android.internal.kernel.AxKernelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A CPU cluster, or the GPU: its limits and, for a cluster, its governor. */
internal data class FrequencyDomain(
    val name: String,
    val min: AxKernelControl?,
    val max: AxKernelControl?,
    val governor: AxKernelControl?,
)

/**
 * What the Kernel Manager service offers and what is saved. Everything goes through the secure
 * settings the service follows; the values shown are read back from the kernel.
 */
@Stable
internal class KernelManagerState(private val resolver: ContentResolver) {
    var controls by mutableStateOf<List<AxKernelControl>>(emptyList())
        private set

    private var saved by mutableStateOf<Map<String, String?>>(emptyMap())
    internal var changes by mutableIntStateOf(0)
        private set

    val clusters: List<FrequencyDomain>
        get() =
            controls
                .filter {
                    it.type == AxKernelControl.TYPE_CPU_MIN_FREQ ||
                        it.type == AxKernelControl.TYPE_CPU_MAX_FREQ ||
                        it.type == AxKernelControl.TYPE_CPU_GOVERNOR
                }
                .groupBy { it.group }
                .map { (group, items) ->
                    FrequencyDomain(
                        name = group,
                        min = items.find { it.type == AxKernelControl.TYPE_CPU_MIN_FREQ },
                        max = items.find { it.type == AxKernelControl.TYPE_CPU_MAX_FREQ },
                        governor = items.find { it.type == AxKernelControl.TYPE_CPU_GOVERNOR },
                    )
                }

    val gpu: FrequencyDomain?
        get() {
            val min = control(AxKernelControl.TYPE_GPU_MIN_FREQ) ?: return null
            val max = control(AxKernelControl.TYPE_GPU_MAX_FREQ) ?: return null
            return FrequencyDomain(min.group, min, max, null)
        }

    val governors: List<AxKernelControl>
        get() = clusters.mapNotNull { it.governor }

    /** Whether the kernel has an I/O scheduler, TCP congestion control or zram to choose. */
    val hasAdvanced: Boolean
        get() = controls.any { it.type in ADVANCED }

    /** Whether there is anything a profile could set. */
    val hasProfiles: Boolean
        get() = gpu != null || clusters.any { it.governor != null || it.max != null }

    /**
     * The profile the service runs without an app in front: the chosen one, or the one of the
     * device. Governors and limits from before there were profiles are custom.
     */
    val profile: String
        get() {
            if (off) return AxKernelManager.PROFILE_DEFAULT
            val chosen = saved[AxKernelManager.SETTING_PROFILE]
            val custom =
                chosen == null &&
                    (limitsOn(AxKernelManager.SETTING_CPU_LIMITS) ||
                        limitsOn(AxKernelManager.SETTING_GPU_LIMITS) ||
                        governors.any { it.currentText != it.defaultText })
            return when {
                custom -> AxKernelManager.PROFILE_CUSTOM
                chosen in PROFILES || chosen == AxKernelManager.PROFILE_CUSTOM -> chosen!!
                else -> saved[AxKernelManager.SETTING_DEVICE_PROFILE] ?: AxKernelManager.PROFILE_DEFAULT
            }
        }

    /** Raised speeds are paused while the phone is hot, unless this is off. */
    val heatProtection: Boolean
        get() = saved[AxKernelManager.SETTING_HEAT_PROTECTION] != "0"

    /** Why the profile is not fully used right now, or null. */
    val pausedSummary: Int?
        get() =
            when (saved[AxKernelManager.SETTING_PAUSED]) {
                AxKernelManager.PAUSED_HEAT -> R.string.kernel_hot_summary
                AxKernelManager.PAUSED_BATTERY_SAVER -> R.string.kernel_battery_saver_summary
                else -> null
            }

    /** The service does not use what is saved, because the phone failed to start with it. */
    val off: Boolean
        get() = saved[AxKernelManager.SETTING_OFF] == "1"

    /** Profile per package: what the user made of it, or the list of the device. */
    val appProfiles: Map<String, String>
        get() =
            (saved[AxKernelManager.SETTING_APP_PROFILES]
                    ?: saved[AxKernelManager.SETTING_DEVICE_APP_PROFILES])
                .orEmpty()
                .split(';')
                .filter { '=' in it }
                .associate { it.substringBefore('=') to it.substringAfter('=') }

    fun control(type: Int): AxKernelControl? = controls.find { it.type == type }

    fun limitsOn(setting: String): Boolean = saved[setting] == "1"

    /** What is saved for a control that only changes at boot, or its default. */
    fun wanted(control: AxKernelControl): String =
        saved[control.id]?.takeIf { it in control.valueLabels } ?: control.defaultText

    /** Whether a saved value waits for the next boot. */
    val restartNeeded: Boolean
        get() = BOOT_ONLY.any { type -> control(type)?.let { wanted(it) != it.currentText } == true }

    /** Saves a value; null goes back to the default. */
    fun save(key: String, value: String?) {
        saved = saved + (key to value)
        Settings.Secure.putString(resolver, key, value)
        changes++
    }

    fun saveAppProfiles(profiles: Map<String, String>) =
        save(
            AxKernelManager.SETTING_APP_PROFILES,
            // Empty, not null: the list of the device would come back
            profiles.entries.joinToString(";") { "${it.key}=${it.value}" },
        )

    /** Reads everything again when [key] is one of the settings shown. */
    fun onSettingChanged(key: String) {
        if (key in SETTINGS || key in WRITTEN_BY_SERVICE || controls.any { it.id == key }) changes++
    }

    /** Saves several values at once; null goes back to the default. */
    fun saveAll(values: Map<String, String?>) {
        saved = saved + values
        values.forEach { (key, value) -> Settings.Secure.putString(resolver, key, value) }
        changes++
    }

    /** The name saved for a control, or null when nothing is. Older versions saved the position. */
    fun chosenName(control: AxKernelControl): String? {
        val text = saved[control.id] ?: return null
        return text.takeIf { it in control.valueLabels }
            ?: text.toIntOrNull()?.let { control.valueLabels.getOrNull(it) }
    }

    /** The saved speeds of a domain, or all it has. */
    fun speedRange(setting: String, domain: FrequencyDomain): IntRange {
        fun speed(control: AxKernelControl) =
            saved[control.id]?.toIntOrNull()?.takeIf {
                limitsOn(setting) && it in control.availableValues
            } ?: control.defaultValue
        return speed(domain.min!!)..speed(domain.max!!)
    }

    /** The limits are on while a domain has one, so what the others saved earlier has to go. */
    fun saveSpeedRange(
        setting: String,
        domains: List<FrequencyDomain>,
        changed: FrequencyDomain,
        range: IntRange,
    ) {
        val values = mutableMapOf<String, String?>()
        domains.forEach { domain ->
            val min = domain.min!!
            val max = domain.max!!
            val speeds = if (domain == changed) range else speedRange(setting, domain)
            values[min.id] = speeds.first.takeIf { it != min.defaultValue }?.toString()
            values[max.id] = speeds.last.takeIf { it != max.defaultValue }?.toString()
        }
        values[setting] = if (values.values.any { it != null }) "1" else null
        saveAll(values)
    }

    fun resetAll() {
        (controls.map { it.id } + SETTINGS).forEach { Settings.Secure.putString(resolver, it, null) }
        saved = emptyMap()
        changes++
    }

    suspend fun refresh() {
        val (read, settings) =
            withContext(Dispatchers.IO) {
                val controls = AxKernelManager.getControls()
                val keys = SETTINGS + WRITTEN_BY_SERVICE + controls.map { it.id }
                controls to keys.associateWith { Settings.Secure.getString(resolver, it) }
            }
        controls = read
        saved = settings
    }

    private companion object {
        val ADVANCED =
            listOf(
                AxKernelControl.TYPE_IO_SCHEDULER,
                AxKernelControl.TYPE_TCP_CONGESTION,
                AxKernelControl.TYPE_ZRAM_ALGORITHM,
                AxKernelControl.TYPE_ZRAM_SIZE,
                AxKernelControl.TYPE_SWAPPINESS,
            )
        val BOOT_ONLY =
            listOf(AxKernelControl.TYPE_ZRAM_ALGORITHM, AxKernelControl.TYPE_ZRAM_SIZE)
        val SETTINGS =
            listOf(
                AxKernelManager.SETTING_PROFILE,
                AxKernelManager.SETTING_CPU_LIMITS,
                AxKernelManager.SETTING_GPU_LIMITS,
                AxKernelManager.SETTING_APP_PROFILES,
                AxKernelManager.SETTING_HEAT_PROTECTION,
                AxKernelManager.SETTING_OFF,
            )
        val WRITTEN_BY_SERVICE =
            listOf(
                AxKernelManager.SETTING_PAUSED,
                AxKernelManager.SETTING_DEVICE_PROFILE,
                AxKernelManager.SETTING_DEVICE_APP_PROFILES,
            )
    }
}

@Composable
internal fun rememberKernelManagerState(): KernelManagerState {
    val context = LocalContext.current
    val state = remember { KernelManagerState(context.contentResolver) }
    // The Quick Settings tile changes the same settings while this is open
    DisposableEffect(state) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    uri?.lastPathSegment?.let(state::onSettingChanged)
                }
            }
        context.contentResolver.registerContentObserver(Settings.Secure.CONTENT_URI, true, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    LaunchedEffect(state.changes) {
        state.refresh()
        if (state.changes > 0) {
            // The service applies a saved value a moment later
            delay(APPLY_MS)
            state.refresh()
        }
    }
    return state
}

private const val APPLY_MS = 400L
