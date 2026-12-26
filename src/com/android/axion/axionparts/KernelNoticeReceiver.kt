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

package com.android.axion.axionparts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.android.axion.axionparts.ui.screens.kernel.profileIcon
import com.android.internal.kernel.AxKernelManager

/** Shows what the Kernel Manager service has to tell: a pause for the heat, or settings turned off. */
class KernelNoticeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AxKernelManager.ACTION_HEAT ->
                if (intent.getBooleanExtra(AxKernelManager.EXTRA_HOT, false)) {
                    val profile = intent.getStringExtra(AxKernelManager.EXTRA_PROFILE)
                    show(
                        context,
                        ID_HEAT,
                        R.string.kernel_hot_title,
                        if (profile == AxKernelManager.PROFILE_CUSTOM) R.string.kernel_hot_custom
                        else R.string.kernel_hot_performance,
                    )
                } else {
                    context.getSystemService(NotificationManager::class.java)?.cancel(ID_HEAT)
                }
            AxKernelManager.ACTION_TURNED_OFF ->
                show(context, ID_OFF, R.string.kernel_off_title, R.string.kernel_off_summary)
        }
    }

    private fun show(context: Context, id: Int, title: Int, text: Int) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.kernel_manager),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
        val open =
            PendingIntent.getActivity(
                context,
                0,
                Intent("com.android.axion.axionparts.action.KERNEL_MANAGER")
                    .setPackage(context.packageName),
                PendingIntent.FLAG_IMMUTABLE,
            )
        manager.notify(
            id,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(profileIcon(AxKernelManager.PROFILE_PERFORMANCE))
                .setContentTitle(context.getString(title))
                .setContentText(context.getString(text))
                .setStyle(Notification.BigTextStyle().bigText(context.getString(text)))
                .setContentIntent(open)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .build(),
        )
    }

    private companion object {
        const val CHANNEL = "kernel_manager"
        const val ID_HEAT = 4701
        const val ID_OFF = 4702
    }
}
