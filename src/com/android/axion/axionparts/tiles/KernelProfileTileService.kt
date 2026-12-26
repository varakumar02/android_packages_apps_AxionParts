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

package com.android.axion.axionparts.tiles

import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.android.axion.axionparts.ui.screens.kernel.KernelManagerState
import com.android.axion.axionparts.ui.screens.kernel.PROFILES
import com.android.axion.axionparts.ui.screens.kernel.profileIcon
import com.android.axion.axionparts.ui.screens.kernel.profileName
import com.android.internal.kernel.AxKernelManager
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Shows the Kernel Manager profile; a tap goes to the next one the device has. */
class KernelProfileTileService : TileService() {

    private val state by lazy { KernelManagerState(contentResolver) }
    private val scope = MainScope()

    private val observer =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refresh()
            }
        }

    override fun onStartListening() {
        contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(AxKernelManager.SETTING_PROFILE),
            false,
            observer,
        )
        refresh()
    }

    override fun onStopListening() {
        contentResolver.unregisterContentObserver(observer)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        // The tile may be unbound right after the tap, and a tap can come before the first refresh
        scope.launch(NonCancellable) {
            state.refresh()
            if (state.hasProfiles && !state.off) {
                val profiles = PROFILES + AxKernelManager.PROFILE_CUSTOM
                val next = profiles[(profiles.indexOf(state.profile) + 1) % profiles.size]
                state.save(AxKernelManager.SETTING_PROFILE, next)
            }
            show()
        }
    }

    private fun refresh() {
        scope.launch {
            state.refresh()
            show()
        }
    }

    private fun show() {
        val tile = qsTile ?: return
        // No answer from the service: leave the tile, taps on an unavailable one are ignored
        if (state.controls.isEmpty()) return
        if (!state.hasProfiles) {
            tile.state = Tile.STATE_UNAVAILABLE
        } else {
            val profile = state.profile
            tile.state =
                if (profile == AxKernelManager.PROFILE_DEFAULT) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            tile.icon = Icon.createWithResource(this, profileIcon(profile))
            tile.subtitle = getString(profileName(profile))
        }
        tile.updateTile()
    }
}
