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

package com.android.axion.axionparts.ui.screens

import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.android.axion.axionparts.R
import com.android.axion.axionparts.ui.screens.kernel.AppProfiles
import com.android.axion.axionparts.ui.screens.kernel.CustomProfile
import com.android.axion.axionparts.ui.screens.kernel.HeatProtection
import com.android.axion.axionparts.ui.screens.kernel.KernelManagerState
import com.android.axion.axionparts.ui.screens.kernel.PROFILES
import com.android.axion.axionparts.ui.screens.kernel.namedOptions
import com.android.axion.axionparts.ui.screens.kernel.namedProfiles
import com.android.axion.axionparts.ui.screens.kernel.profileIcon
import com.android.axion.axionparts.ui.screens.kernel.profileSummary
import com.android.axion.axionparts.ui.screens.kernel.rememberKernelManagerState
import com.android.axion.compose.preferences.ClickablePreference
import com.android.axion.compose.preferences.DropdownPreference
import com.android.axion.compose.preferences.PreferenceGroup
import com.android.axion.compose.preferences.PreferenceGroupScope
import com.android.axion.compose.scaffold.AxionScaffold
import com.android.internal.kernel.AxKernelControl
import com.android.internal.kernel.AxKernelManager

private enum class Page(val title: Int) {
    MAIN(R.string.kernel_manager),
    ADVANCED(R.string.kernel_advanced),
    APP_PROFILES(R.string.kernel_app_profiles),
    APP_PICKER(R.string.select_apps),
}

@Composable
fun KernelManagerScreen(
    onBackClick: (() -> Unit)? = null,
    showTopBar: Boolean = true,
) {
    val state = rememberKernelManagerState()
    var page by rememberSaveable { mutableStateOf(Page.MAIN) }
    val back = { page = if (page == Page.APP_PICKER) Page.APP_PROFILES else Page.MAIN }
    BackHandler(enabled = page != Page.MAIN) { back() }

    if (page == Page.APP_PICKER) {
        val profiles = state.appProfiles
        AppPickerScreen(
            selectedApps = profiles.keys,
            onBackClick = back,
            onAppsSelected = { apps ->
                state.saveAppProfiles(apps.associateWith { profiles[it] ?: AxKernelManager.PROFILE_PERFORMANCE })
                back()
            },
        )
        return
    }

    // The main page keeps its place, the others open at the top
    val mainScroll = rememberScrollState()
    val scroll = if (page == Page.MAIN) mainScroll else key(page) { rememberScrollState() }
    AxionScaffold(
        title = stringResource(page.title),
        onBackClick = { if (page == Page.MAIN) onBackClick?.invoke() else back() },
        showTopBar = showTopBar || page != Page.MAIN,
    ) { innerPadding ->
        Column(
            modifier =
                Modifier.padding(innerPadding)
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            when (page) {
                Page.ADVANCED -> AdvancedPage(state)
                Page.APP_PROFILES -> AppProfiles(state) { page = Page.APP_PICKER }
                else -> MainPage(state) { page = it }
            }
            Spacer(Modifier.height(24.dp))
            Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun MainPage(state: KernelManagerState, onOpen: (Page) -> Unit) {
    if (state.off) {
        PreferenceGroup {
            item {
                ClickablePreference(
                    title = stringResource(R.string.kernel_off_title),
                    summary = stringResource(R.string.kernel_off_summary),
                    onClick = {},
                )
            }
            item {
                ClickablePreference(
                    title = stringResource(R.string.kernel_off_undo),
                    summary = stringResource(R.string.kernel_off_undo_summary),
                    onClick = { state.save(AxKernelManager.SETTING_OFF, null) },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    if (state.hasProfiles && !state.off) {
        val chosen = state.profile
        val profiles = PROFILES + AxKernelManager.PROFILE_CUSTOM
        PreferenceGroup {
            item {
                DropdownPreference(
                    title = stringResource(R.string.kernel_power_profile),
                    options = namedProfiles(profiles),
                    value = chosen,
                    onValueChange = { state.save(AxKernelManager.SETTING_PROFILE, it) },
                    icon = ImageVector.vectorResource(profileIcon(chosen)),
                    optionSummaries = profiles.associateWith { stringResource(profileSummary(it)) },
                )
            }
        }
        Text(
            text = stringResource(state.pausedSummary ?: profileSummary(chosen)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        Spacer(Modifier.height(4.dp))
        if (
            chosen == AxKernelManager.PROFILE_PERFORMANCE ||
                chosen == AxKernelManager.PROFILE_CUSTOM
        ) {
            HeatProtection(state)
        }
        if (chosen == AxKernelManager.PROFILE_CUSTOM) CustomProfile(state)
    }

    var confirmReset by remember { mutableStateOf(false) }
    PreferenceGroup {
        if (state.hasProfiles && !state.off) {
            item {
                ClickablePreference(
                    title = stringResource(R.string.kernel_app_profiles),
                    summary = stringResource(R.string.kernel_app_profiles_summary),
                    onClick = { onOpen(Page.APP_PROFILES) },
                )
            }
        }
        if (state.hasAdvanced && !state.off) {
            item {
                ClickablePreference(
                    title = stringResource(R.string.kernel_advanced),
                    summary = stringResource(R.string.kernel_advanced_summary),
                    onClick = { onOpen(Page.ADVANCED) },
                )
            }
        }
        item {
            ClickablePreference(
                title = stringResource(R.string.kernel_reset),
                summary = stringResource(R.string.kernel_reset_summary),
                onClick = { confirmReset = true },
            )
        }
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.kernel_reset)) },
            text = { Text(stringResource(R.string.kernel_reset_summary)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.resetAll()
                        confirmReset = false
                    }
                ) {
                    Text(stringResource(R.string.kernel_reset_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

/** What has nothing to do with the profile. A kernel without one of these leaves it out. */
@Composable
private fun AdvancedPage(state: KernelManagerState) {
    val scheduler = state.control(AxKernelControl.TYPE_IO_SCHEDULER)
    val congestion = state.control(AxKernelControl.TYPE_TCP_CONGESTION)
    if (scheduler != null || congestion != null) {
        val schedulerTitle = stringResource(R.string.kernel_io_scheduler)
        val congestionTitle = stringResource(R.string.kernel_tcp_congestion)
        PreferenceGroup(title = stringResource(R.string.kernel_storage_network)) {
            scheduler?.let { choice(state, it, schedulerTitle) }
            congestion?.let { choice(state, it, congestionTitle) }
        }
        Spacer(Modifier.height(16.dp))
    }
    Memory(state)
}

/** zram, when the device uses it. */
@Composable
private fun Memory(state: KernelManagerState) {
    val algorithm = state.control(AxKernelControl.TYPE_ZRAM_ALGORITHM)
    val size = state.control(AxKernelControl.TYPE_ZRAM_SIZE)
    val swappiness = state.control(AxKernelControl.TYPE_SWAPPINESS)
    if (algorithm == null && size == null && swappiness == null) return
    val algorithmTitle = stringResource(R.string.kernel_zram_algorithm)
    val sizeTitle = stringResource(R.string.kernel_zram_size)
    val sizeOptions =
        size?.valueLabels?.map { mb ->
            val label =
                if (mb.toInt() % 1024 == 0) {
                    stringResource(R.string.kernel_size_gb, mb.toInt() / 1024)
                } else {
                    stringResource(R.string.kernel_size_mb, mb.toInt())
                }
            mb to if (mb == size.defaultText) stringResource(R.string.kernel_value_default, label) else label
        }
    val swappinessTitle = stringResource(R.string.kernel_swappiness)
    var confirmRestart by remember { mutableStateOf(false) }
    PreferenceGroup(title = stringResource(R.string.kernel_memory)) {
        algorithm?.let { choice(state, it, algorithmTitle, value = state.wanted(it)) }
        size?.let {
            choice(state, it, sizeTitle, value = state.wanted(it), options = sizeOptions)
        }
        swappiness?.let { choice(state, it, swappinessTitle) }
        if (state.restartNeeded) {
            item {
                ClickablePreference(
                    title = stringResource(R.string.ram_plus_restart_now),
                    summary = stringResource(R.string.kernel_zram_restart_summary),
                    onClick = { confirmRestart = true },
                )
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    if (confirmRestart) {
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = { confirmRestart = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.ram_plus_restart_title)) },
            text = { Text(stringResource(R.string.kernel_zram_restart_summary)) },
            confirmButton = {
                TextButton(
                    onClick = { context.getSystemService(PowerManager::class.java)?.reboot(null) }
                ) {
                    Text(stringResource(R.string.ram_plus_restart_now))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestart = false }) {
                    Text(stringResource(R.string.ram_plus_restart_later))
                }
            },
        )
    }
}

/** A list of names. Picking the default forgets the saved value. */
private fun PreferenceGroupScope.choice(
    state: KernelManagerState,
    control: AxKernelControl,
    title: String,
    value: String = control.currentText,
    options: List<Pair<String, String>>? = null,
) = item {
    DropdownPreference(
        title = title,
        options = options ?: control.namedOptions(),
        value = value,
        onValueChange = { state.save(control.id, it.takeIf { name -> name != control.defaultText }) },
    )
}
