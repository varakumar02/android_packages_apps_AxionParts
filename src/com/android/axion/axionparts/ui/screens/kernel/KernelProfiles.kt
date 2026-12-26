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

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.android.axion.axionparts.R
import com.android.internal.kernel.AxKernelControl
import com.android.internal.kernel.AxKernelManager

/** The profiles to pick from. What they set comes from the service, whichever governors there are. */
internal val PROFILES =
    listOf(
        AxKernelManager.PROFILE_DEFAULT,
        AxKernelManager.PROFILE_POWER_SAVER,
        AxKernelManager.PROFILE_PERFORMANCE,
    )

@StringRes
internal fun profileName(profile: String): Int =
    when (profile) {
        AxKernelManager.PROFILE_POWER_SAVER -> R.string.kernel_profile_power_saver
        AxKernelManager.PROFILE_PERFORMANCE -> R.string.performance
        AxKernelManager.PROFILE_CUSTOM -> R.string.kernel_profile_custom
        else -> R.string.kernel_profile_balanced
    }

@StringRes
internal fun profileSummary(profile: String): Int =
    when (profile) {
        AxKernelManager.PROFILE_POWER_SAVER -> R.string.kernel_profile_power_saver_summary
        AxKernelManager.PROFILE_PERFORMANCE -> R.string.kernel_profile_performance_summary
        AxKernelManager.PROFILE_CUSTOM -> R.string.kernel_profile_custom_summary
        else -> R.string.kernel_profile_balanced_summary
    }

@DrawableRes
internal fun profileIcon(profile: String): Int =
    when (profile) {
        AxKernelManager.PROFILE_POWER_SAVER -> R.drawable.ic_kernel_profile_power_saver
        AxKernelManager.PROFILE_PERFORMANCE -> R.drawable.ic_kernel_profile_performance
        AxKernelManager.PROFILE_CUSTOM -> R.drawable.ic_kernel_profile_custom
        else -> R.drawable.ic_kernel_profile_balanced
    }

/** The profiles by name, for a list to pick from. */
@Composable
internal fun namedProfiles(profiles: List<String>): List<Pair<String, String>> =
    profiles.map { it to stringResource(profileName(it)) }

/** A name with a mark on the value the device booted with. */
@Composable
internal fun AxKernelControl.namedOptions(): List<Pair<String, String>> =
    valueLabels.map {
        it to if (it == defaultText) stringResource(R.string.kernel_value_default, it) else it
    }
