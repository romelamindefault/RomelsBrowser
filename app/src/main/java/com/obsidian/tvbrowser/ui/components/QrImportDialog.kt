package com.obsidian.tvbrowser.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.adblock.FilterListEntry
import com.obsidian.tvbrowser.model.Favorite
import com.obsidian.tvbrowser.server.LocalConfigServer
import com.obsidian.tvbrowser.server.NetworkUtils
import com.obsidian.tvbrowser.server.QrCodeGenerator
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.speedFocusScale

@Composable
fun QrImportDialog(
    focusRecoveryTick: Int,
    getLists: () -> List<FilterListEntry>,
    getCustomRules: () -> String,
    getFavorites: () -> List<Favorite>,
    onApplyPayload: (LocalConfigServer.ConfigPayload) -> Unit,
    onDismiss: () -> Unit
) {
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val closeFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    var serverPort by remember { mutableIntStateOf(8765) }
    var syncCount by remember { mutableIntStateOf(0) }
    var serverError by remember { mutableStateOf<String?>(null) }
    val localIp = remember { NetworkUtils.findLocalIpv4Address() }

    val serverUrl = remember(localIp, serverPort) {
        if (localIp != null) "http://$localIp:$serverPort" else null
    }
    val qrBitmap = remember(serverUrl) {
        serverUrl?.let { QrCodeGenerator.generate(it, sizePx = 360) }
    }

    DisposableEffect(Unit) {
        val server = LocalConfigServer(
            getCurrentConfig = {
                LocalConfigServer.ConfigPayload(
                    lists = getLists(),
                    customRules = getCustomRules(),
                    favorites = getFavorites()
                )
            },
            onApplyConfig = { payload ->
                onApplyPayload(payload)
                scope.launch(Dispatchers.Main) {
                    syncCount++
                }
            }
        )
        runCatching {
            serverPort = server.start(8765)
        }.onFailure { err ->
            serverError = err.message ?: "Failed to start local server"
        }
        onDispose {
            server.stop()
        }
    }

    LaunchedEffect(focusRecoveryTick) {
        withFrameNanos { }
        runCatching { closeFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.OverlayScrim)
            .focusProperties { canFocus = true },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(min = 520.dp, max = 720.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(ObsidianColors.Surface)
                .padding(28.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: crisp scannable QR code
            Box(
                modifier = Modifier
                    .size(210.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White)
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap,
                        contentDescription = "QR code to open TV config page",
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "No Wi-Fi IP",
                        color = Color.Black,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Right: instructions, URL, sync state, and close button
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Paste from Phone",
                    color = ObsidianColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Scan the QR code with your phone camera (on the same Wi-Fi network) or open this address in any browser:",
                    color = ObsidianColors.TextSecondary,
                    fontSize = 13.sp
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianColors.Bg)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = serverUrl ?: "Connect TV to Wi-Fi or Ethernet first",
                        color = ObsidianColors.Accent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (serverError != null) {
                    Text(
                        text = serverError ?: "",
                        color = ObsidianColors.Danger,
                        fontSize = 12.sp
                    )
                } else if (syncCount > 0) {
                    Text(
                        text = "Synced $syncCount update(s) from phone. Rules & favorites applied.",
                        color = ObsidianColors.ShieldGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Text(
                        text = "Waiting for Save from phone... Server stops automatically when closed.",
                        color = ObsidianColors.TextMuted,
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                TvActionButton(
                    label = "Close Server",
                    focusScale = focusScale,
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(closeFocus),
                    accent = true
                )
            }
        }
    }
}
