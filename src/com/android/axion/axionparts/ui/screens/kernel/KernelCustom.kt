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

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.axion.axionparts.R
import com.android.axion.axionparts.ui.components.toMhz
import com.android.axion.compose.preferences.DropdownPreference
import com.android.axion.compose.preferences.PreferenceGroup
import com.android.axion.compose.preferences.RangeSliderPreference
import com.android.axion.compose.preferences.SwitchPreference
import com.android.internal.kernel.AxKernelControl
import com.android.internal.kernel.AxKernelManager
import kotlin.math.roundToInt

/** Leaves the speed to an app that sets it: without one the CPU stays at the same speed. */
private const val USERSPACE = "userspace"
/** Stays at the lowest speed whatever the load is, so the phone can hardly be used. */
private const val POWERSAVE = "powersave"

/** For the profiles that raise speeds: whether they stop doing so while the phone is hot. */
@Composable
internal fun HeatProtection(state: KernelManagerState) {
    PreferenceGroup {
        item {
            SwitchPreference(
                title = stringResource(R.string.kernel_heat_protection),
                summary = stringResource(
                        if (state.profile == AxKernelManager.PROFILE_PERFORMANCE) {
                            R.string.kernel_heat_protection_performance
                        } else {
                            R.string.kernel_heat_protection_summary
                        }
                    ),
                checked = state.heatProtection,
                onCheckedChange = {
                    state.save(AxKernelManager.SETTING_HEAT_PROTECTION, if (it) null else "0")
                },
            )
        }
    }
    Spacer(Modifier.height(16.dp))
}

/** The custom profile: how the CPU picks its speed, and the range it may use. */
@Composable
internal fun CustomProfile(state: KernelManagerState) {
    if (state.governors.isNotEmpty()) {
        Governors(state)
        Spacer(Modifier.height(16.dp))
    }
    SpeedLimits(
        state = state,
        title = stringResource(R.string.kernel_cpu_speed),
        setting = AxKernelManager.SETTING_CPU_LIMITS,
        domains = state.clusters,
    )
    SpeedLimits(
        state = state,
        title = stringResource(R.string.kernel_gpu_speed),
        setting = AxKernelManager.SETTING_GPU_LIMITS,
        domains = listOfNotNull(state.gpu),
    )
}

/** One governor for the whole CPU, or one per cluster. */
@Composable
private fun Governors(state: KernelManagerState) {
    val governors = state.governors
    val chosen = governors.map { state.chosenName(it) ?: it.defaultText }
    // Without a common default there is nothing to show for all cores
    val sameDefault = governors.distinctBy { it.defaultText }.size == 1
    var separate by rememberSaveable { mutableStateOf(!sameDefault || chosen.distinct().size > 1) }
    PreferenceGroup(title = stringResource(R.string.cpu_governor)) {
        if (separate) {
            state.clusters.forEach { cluster ->
                val governor = cluster.governor ?: return@forEach
                item {
                    GovernorPreference(cluster.name, listOf(governor), state.chosenName(governor)) {
                        state.save(governor.id, it)
                    }
                }
            }
        } else {
            item {
                GovernorPreference(
                    stringResource(R.string.kernel_all_cores),
                    governors,
                    chosen.first(),
                ) { name ->
                    state.saveAll(governors.associate { it.id to name })
                }
            }
        }
        if (governors.size > 1 && sameDefault) {
            item {
                SwitchPreference(
                    title = stringResource(R.string.kernel_separate),
                    checked = separate,
                    onCheckedChange = { on ->
                        separate = on
                        if (!on && chosen.distinct().size > 1) {
                            state.saveAll(governors.associate { it.id to null })
                        }
                    },
                )
            }
        }
    }
}

/** The governors all of [governors] have. The default is saved as no value, so it can change. */
@Composable
private fun GovernorPreference(
    title: String,
    governors: List<AxKernelControl>,
    chosen: String?,
    onPick: (String?) -> Unit,
) {
    val default = governors.first().defaultText
    val names =
        governors.map { it.valueLabels.toSet() }.reduce { a, b -> a intersect b } -
            (setOf(USERSPACE, POWERSAVE) - default)
    val defaultLabel = stringResource(R.string.kernel_value_default, default)
    DropdownPreference(
        title = title,
        options = names.sorted().map { it to if (it == default) defaultLabel else it },
        value = chosen?.takeIf { it in names } ?: default,
        onValueChange = { name -> onPick(name.takeIf { it != default }) },
        optionSummaries =
            names
                .mapNotNull { name -> governorSummary(name)?.let { name to stringResource(it) } }
                .toMap(),
    )
}

/** What the governors of the mainline kernel do; the others only show their name. */
private fun governorSummary(name: String): Int? =
    when (name) {
        "performance" -> R.string.kernel_governor_performance
        "conservative" -> R.string.kernel_governor_conservative
        "ondemand" -> R.string.kernel_governor_ondemand
        "schedutil",
        "walt" -> R.string.kernel_governor_load
        else -> null
    }

/** The speed range of every domain. The whole range is no limit. */
@Composable
private fun SpeedLimits(
    state: KernelManagerState,
    title: String,
    setting: String,
    domains: List<FrequencyDomain>,
) {
    val limited = domains.filter { it.min != null && (it.max?.availableValues?.size ?: 0) > 1 }
    if (limited.isEmpty()) return
    PreferenceGroup(title = title) {
        limited.forEach { domain ->
            item {
                val speeds = domain.max!!.availableValues.sorted()
                val saved = state.speedRange(setting, domain)
                var range by
                    remember(domain.name, saved, speeds.size) {
                        val from = speeds.indexOfFirst { it >= saved.first }.coerceAtLeast(0)
                        val to = speeds.indexOfLast { it <= saved.last }.coerceAtLeast(from)
                        mutableStateOf(from..to)
                    }
                // A lower top speed than half makes the phone hard to use
                val floor = speeds.indexOfFirst { it >= speeds.last() / 2 }
                RangeSliderPreference(
                    title = domain.name,
                    value = range.first.toFloat()..range.last.toFloat(),
                    onValueChange = {
                        range =
                            it.start.roundToInt()..it.endInclusive.roundToInt().coerceAtLeast(floor)
                    },
                    onValueChangeFinished = {
                        state.saveSpeedRange(
                            setting,
                            limited,
                            domain,
                            speeds[range.first]..speeds[range.last],
                        )
                    },
                    valueRange = 0f..speeds.lastIndex.toFloat(),
                    displayValue =
                        if (range == speeds.indices) stringResource(R.string.kernel_no_limit)
                        else
                            stringResource(
                                R.string.kernel_speed_range,
                                speeds[range.first].toMhz(),
                                speeds[range.last].toMhz(),
                            ),
                )
            }
        }
    }
    Spacer(Modifier.height(16.dp))
}
