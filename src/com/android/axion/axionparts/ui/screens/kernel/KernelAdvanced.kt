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

import android.content.pm.PackageManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.android.axion.axionparts.R
import com.android.axion.compose.preferences.ClickablePreference
import com.android.axion.compose.preferences.DropdownPreference
import com.android.axion.compose.preferences.PreferenceGroup

private const val REMOVE = "remove"

/** Apps that switch the profile while they are in front. */
@Composable
internal fun AppProfiles(state: KernelManagerState, onAddApps: () -> Unit) {
    val packageManager = LocalContext.current.packageManager
    val profiles = state.appProfiles
    // The list of a device names many apps, most of them not installed
    val apps =
        remember(profiles.keys) {
            profiles.keys.mapNotNull { name ->
                try {
                    name to packageManager.getApplicationInfo(name, 0)
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }
        }
    PreferenceGroup {
        item {
            ClickablePreference(
                title = stringResource(R.string.kernel_app_profiles_add),
                icon = Icons.Outlined.Add,
                onClick = onAddApps,
            )
        }
        apps.forEach { (packageName, app) ->
            val profile = profiles.getValue(packageName)
            item {
                DropdownPreference(
                    title = app.loadLabel(packageManager).toString(),
                    options =
                        namedProfiles(PROFILES) +
                            (REMOVE to stringResource(R.string.kernel_app_profiles_remove)),
                    value = profile.takeIf { it in PROFILES } ?: state.profile,
                    onValueChange = {
                        state.saveAppProfiles(
                            if (it == REMOVE) profiles - packageName else profiles + (packageName to it)
                        )
                    },
                    iconDrawable = remember(app) { app.loadIcon(packageManager) },
                )
            }
        }
    }
}
