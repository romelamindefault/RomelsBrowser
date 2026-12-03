package com.obsidian.tvbrowser.ui.components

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.adblock.AdblockStats
import com.obsidian.tvbrowser.adblock.FilterListEntry
import com.obsidian.tvbrowser.model.BrowserSettings
import com.obsidian.tvbrowser.model.BrowserViewMode
import com.obsidian.tvbrowser.model.SearchEngine
import com.obsidian.tvbrowser.model.SpeedMode
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceBorder
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceColors
import com.obsidian.tvbrowser.ui.theme.speedFocusScale

@Composable
fun SettingsDialog(
    isActive: Boolean,
    focusRecoveryTick: Int,
    initialTab: Int,
    settings: BrowserSettings,
    adblockStats: AdblockStats,
    totalBlockedSession: Int,
    filterLists: List<FilterListEntry>,
    customRules: String,
    isUpdatingLists: Boolean,
    updateStatusMessage: String?,
    onSelectSpeedMode: (SpeedMode) -> Unit,
    onToggleWebpageBoost: (Boolean) -> Unit,
    onToggleNativePlayer: (Boolean) -> Unit,
    onSelectViewMode: (BrowserViewMode) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onClearBrowsingData: () -> Unit,
    onToggleAdblock: (Boolean) -> Unit,
    onToggleBraveAdblock: (Boolean) -> Unit,
    onToggleUblockAdblock: (Boolean) -> Unit,
    onUpdateAllLists: () -> Unit,
    onToggleList: (String) -> Unit,
    onRemoveList: (String) -> Unit,
    onPasteRulesOrUrls: (String) -> Unit,
    onSaveCustomRules: (String) -> Unit,
    onOpenQrImport: () -> Unit,
    onRegisterTextExit: (((() -> Unit)?) -> Unit),
    onDismiss: () -> Unit
) {
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    val tab0Focus = remember { FocusRequester() }
    val tab1Focus = remember { FocusRequester() }
    val tab2Focus = remember { FocusRequester() }
    val contentFirstFocus = remember { FocusRequester() }
    var lastFocusedTarget by remember(activeTab) { mutableStateOf<FocusRequester?>(null) }

    LaunchedEffect(isActive) {
        if (isActive) {
            withFrameNanos { }
            val target = when (activeTab) {
                0 -> tab0Focus
                1 -> tab1Focus
                else -> tab2Focus
            }
            runCatching { target.requestFocus() }
        }
    }

    LaunchedEffect(focusRecoveryTick) {
        if (isActive && focusRecoveryTick > 0) {
            withFrameNanos { }
            val restored = lastFocusedTarget?.let { req ->
                runCatching { req.requestFocus(); true }.getOrDefault(false)
            } == true
            if (!restored) {
                val fallback = when (activeTab) {
                    0 -> tab0Focus
                    1 -> tab1Focus
                    else -> tab2Focus
                }
                runCatching { fallback.requestFocus() }
            }
        }
    }

    val tabDownModifier = Modifier.focusProperties {
        down = if (activeTab == 2) FocusRequester.Cancel else contentFirstFocus
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.OverlayScrim)
            .focusProperties { canFocus = isActive },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 660.dp, max = 820.dp)
                .height(500.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(ObsidianColors.Surface)
                .padding(24.dp)
        ) {
            // Header + Tabs + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TabPill(
                        label = "Speed & General",
                        selected = activeTab == 0,
                        focusScale = focusScale,
                        modifier = Modifier
                            .focusRequester(tab0Focus)
                            .then(tabDownModifier)
                    ) { activeTab = 0 }
                    TabPill(
                        label = "Adblocker",
                        selected = activeTab == 1,
                        focusScale = focusScale,
                        modifier = Modifier
                            .focusRequester(tab1Focus)
                            .then(tabDownModifier)
                    ) { activeTab = 1 }
                    TabPill(
                        label = "Remote Controls",
                        selected = activeTab == 2,
                        focusScale = focusScale,
                        modifier = Modifier
                            .focusRequester(tab2Focus)
                            .then(tabDownModifier)
                    ) { activeTab = 2 }
                }

                Surface(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .then(tabDownModifier),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                    colors = obsidianSurfaceColors(),
                    border = obsidianSurfaceBorder(radiusDp = 10)
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ObsidianIcons.Close,
                            contentDescription = "Close Settings",
                            tint = ObsidianColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            when (activeTab) {
                0 -> GeneralAndSpeedTab(
                    settings = settings,
                    focusScale = focusScale,
                    firstItemFocus = contentFirstFocus,
                    tabBarFocus = tab0Focus,
                    onSelectSpeedMode = onSelectSpeedMode,
                    onToggleWebpageBoost = onToggleWebpageBoost,
                    onToggleNativePlayer = onToggleNativePlayer,
                    onSelectViewMode = onSelectViewMode,
                    onSelectSearchEngine = onSelectSearchEngine,
                    onClearBrowsingData = onClearBrowsingData
                )

                1 -> AdblockerTab(
                    adblockEnabled = settings.adblockEnabled,
                    braveAdblockEnabled = settings.braveAdblockEnabled,
                    ublockAdblockEnabled = settings.ublockAdblockEnabled,
                    stats = adblockStats,
                    totalBlockedSession = totalBlockedSession,
                    filterLists = filterLists,
                    customRules = customRules,
                    isUpdating = isUpdatingLists,
                    updateStatusMessage = updateStatusMessage,
                    focusScale = focusScale,
                    firstItemFocus = contentFirstFocus,
                    tabBarFocus = tab1Focus,
                    onToggleAdblock = onToggleAdblock,
                    onToggleBraveAdblock = onToggleBraveAdblock,
                    onToggleUblockAdblock = onToggleUblockAdblock,
                    onUpdateAllLists = onUpdateAllLists,
                    onToggleList = onToggleList,
                    onRemoveList = onRemoveList,
                    onPasteRulesOrUrls = onPasteRulesOrUrls,
                    onSaveCustomRules = onSaveCustomRules,
                    onOpenQrImport = onOpenQrImport,
                    onRegisterTextExit = onRegisterTextExit,
                    onRememberFocus = { req -> lastFocusedTarget = req }
                )

                else -> RemoteControlsTab()
            }
        }
    }
}

@Composable
private fun TabPill(
    label: String,
    selected: Boolean,
    focusScale: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = if (selected) ObsidianColors.Accent.copy(alpha = 0.16f) else ObsidianColors.SurfaceElevated,
            focusedContainerColor = ObsidianColors.SurfaceFocused
        ),
        border = obsidianSurfaceBorder(
            focusedColor = ObsidianColors.FocusRing,
            defaultColor = if (selected) ObsidianColors.Accent else ObsidianColors.BorderSubtle,
            radiusDp = 50
        )
    ) {
        Text(
            text = label,
            color = if (selected) ObsidianColors.Accent else ObsidianColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun GeneralAndSpeedTab(
    settings: BrowserSettings,
    focusScale: Float,
    firstItemFocus: FocusRequester,
    tabBarFocus: FocusRequester,
    onSelectSpeedMode: (SpeedMode) -> Unit,
    onToggleWebpageBoost: (Boolean) -> Unit,
    onToggleNativePlayer: (Boolean) -> Unit,
    onSelectViewMode: (BrowserViewMode) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onClearBrowsingData: () -> Unit
) {
    var clearedNotice by remember { mutableStateOf(false) }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Column {
            SectionTitle("Built-In Speed Mode (Animation Scale)")
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SpeedMode.entries.forEachIndexed { index, mode ->
                    val selected = settings.speedMode == mode
                    Surface(
                        onClick = { onSelectSpeedMode(mode) },
                        modifier = Modifier
                            .weight(1f)
                            .then(if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                            .focusProperties { up = tabBarFocus },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                        colors = obsidianSurfaceColors(
                            containerColor = if (selected) ObsidianColors.Accent.copy(alpha = 0.14f) else ObsidianColors.SurfaceElevated,
                            focusedContainerColor = ObsidianColors.SurfaceFocused
                        ),
                        border = obsidianSurfaceBorder(
                            focusedColor = ObsidianColors.FocusRing,
                            defaultColor = if (selected) ObsidianColors.Accent else ObsidianColors.BorderSubtle,
                            radiusDp = 12
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = mode.label,
                                color = if (selected) ObsidianColors.Accent else ObsidianColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = mode.description,
                                color = ObsidianColors.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        ToggleRow(
            title = "In-Page Webpage Boost",
            subtitle = "Injects lightweight ES5 CSS to eliminate webpage transition & smooth-scroll lag",
            checked = settings.webpageBoostEnabled,
            focusScale = focusScale,
            onClick = { onToggleWebpageBoost(!settings.webpageBoostEnabled) }
        )

        ToggleRow(
            title = "Auto-Open AnantPlayer",
            subtitle = "ON (default): opens streaming videos in the native AnantPlay hardware player automatically. OFF: use the floating AnantPlayer pill.",
            checked = settings.nativePlayerEnabled,
            focusScale = focusScale,
            onClick = { onToggleNativePlayer(!settings.nativePlayerEnabled) }
        )

        Column {
            SectionTitle("Website Mode")
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BrowserViewMode.entries.forEach { mode ->
                    val selected = settings.viewMode == mode
                    val modeIcon = when (mode) {
                        BrowserViewMode.DESKTOP -> ObsidianIcons.Desktop
                        BrowserViewMode.MOBILE -> ObsidianIcons.Mobile
                        BrowserViewMode.TV -> ObsidianIcons.Tv
                    }
                    Surface(
                        onClick = { onSelectViewMode(mode) },
                        modifier = Modifier.weight(1f),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                        colors = obsidianSurfaceColors(
                            containerColor = if (selected) ObsidianColors.Accent.copy(alpha = 0.14f) else ObsidianColors.SurfaceElevated,
                            focusedContainerColor = ObsidianColors.SurfaceFocused
                        ),
                        border = obsidianSurfaceBorder(
                            focusedColor = ObsidianColors.FocusRing,
                            defaultColor = if (selected) ObsidianColors.Accent else ObsidianColors.BorderSubtle,
                            radiusDp = 12
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = modeIcon,
                                    contentDescription = null,
                                    tint = if (selected) ObsidianColors.Accent else ObsidianColors.TextPrimary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = mode.label,
                                    color = if (selected) ObsidianColors.Accent else ObsidianColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = mode.description,
                                color = ObsidianColors.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        Column {
            SectionTitle("Default Search Engine")
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SearchEngine.entries.forEach { engine ->
                    val selected = settings.searchEngine == engine
                    Surface(
                        onClick = { onSelectSearchEngine(engine) },
                        modifier = Modifier.weight(1f),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                        colors = obsidianSurfaceColors(
                            containerColor = if (selected) ObsidianColors.Accent.copy(alpha = 0.14f) else ObsidianColors.SurfaceElevated,
                            focusedContainerColor = ObsidianColors.SurfaceFocused
                        ),
                        border = obsidianSurfaceBorder(
                            focusedColor = ObsidianColors.FocusRing,
                            defaultColor = if (selected) ObsidianColors.Accent else ObsidianColors.BorderSubtle,
                            radiusDp = 12
                        )
                    ) {
                        Box(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = engine.label,
                                color = if (selected) ObsidianColors.Accent else ObsidianColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Browsing Data",
                    color = ObsidianColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (clearedNotice) "WebView cache, cookies & history cleared" else "Clear WebView cache, cookies, site data & history",
                    color = if (clearedNotice) ObsidianColors.ShieldGreen else ObsidianColors.TextMuted,
                    fontSize = 12.sp
                )
            }
            TvActionButton(
                label = "Clear Now",
                focusScale = focusScale,
                onClick = {
                    onClearBrowsingData()
                    clearedNotice = true
                },
                modifier = Modifier.width(130.dp),
                danger = true
            )
        }
    }
}

@Composable
private fun AdblockerTab(
    adblockEnabled: Boolean,
    braveAdblockEnabled: Boolean,
    ublockAdblockEnabled: Boolean,
    stats: AdblockStats,
    totalBlockedSession: Int,
    filterLists: List<FilterListEntry>,
    customRules: String,
    isUpdating: Boolean,
    updateStatusMessage: String?,
    focusScale: Float,
    firstItemFocus: FocusRequester,
    tabBarFocus: FocusRequester,
    onToggleAdblock: (Boolean) -> Unit,
    onToggleBraveAdblock: (Boolean) -> Unit,
    onToggleUblockAdblock: (Boolean) -> Unit,
    onUpdateAllLists: () -> Unit,
    onToggleList: (String) -> Unit,
    onRemoveList: (String) -> Unit,
    onPasteRulesOrUrls: (String) -> Unit,
    onSaveCustomRules: (String) -> Unit,
    onOpenQrImport: () -> Unit,
    onRegisterTextExit: (((() -> Unit)?) -> Unit),
    onRememberFocus: (FocusRequester) -> Unit
) {
    var pasteBox by remember { mutableStateOf("") }
    var editingCustom by remember(customRules) { mutableStateOf(customRules) }
    var pasteFeedback by remember { mutableStateOf<String?>(null) }

    val pasteInputFocus = remember { FocusRequester() }
    val addPastedBtnFocus = remember { FocusRequester() }
    val customRulesFocus = remember { FocusRequester() }
    val saveCustomBtnFocus = remember { FocusRequester() }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "toggle_brave") {
            ToggleRow(
                title = "Brave Shields",
                subtitle = "Built-in EasyList + Peter Lowe ad & tracker protection",
                checked = braveAdblockEnabled && adblockEnabled,
                focusScale = focusScale,
                modifier = Modifier
                    .focusRequester(firstItemFocus)
                    .onFocusChanged { if (it.hasFocus) onRememberFocus(firstItemFocus) }
                    .focusProperties { up = tabBarFocus },
                onClick = {
                    val next = !(braveAdblockEnabled && adblockEnabled)
                    if (next && !adblockEnabled) onToggleAdblock(true)
                    onToggleBraveAdblock(next)
                }
            )
        }

        item(key = "toggle_ublock") {
            ToggleRow(
                title = "uBlock Origin",
                subtitle = "Built-in uBlock Filters, Quick Fixes & video ad/pop-up scriptlets",
                checked = ublockAdblockEnabled && adblockEnabled,
                focusScale = focusScale,
                onClick = {
                    val next = !(ublockAdblockEnabled && adblockEnabled)
                    if (next && !adblockEnabled) onToggleAdblock(true)
                    onToggleUblockAdblock(next)
                }
            )
        }

        item(key = "actions_row") {
            Text(
                text = "${stats.domainRuleCount} domains · ${stats.patternRuleCount} patterns · ${stats.cosmeticSelectorCount} selectors · $totalBlockedSession blocked this session",
                color = ObsidianColors.TextMuted,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvActionButton(
                    label = if (isUpdating) "Updating..." else "Update Lists",
                    focusScale = focusScale,
                    onClick = { if (!isUpdating) onUpdateAllLists() },
                    modifier = Modifier.weight(1f),
                    accent = true
                )
                TvActionButton(
                    label = "QR Import",
                    focusScale = focusScale,
                    onClick = onOpenQrImport,
                    modifier = Modifier.weight(1f)
                )
            }
            if (!updateStatusMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = updateStatusMessage,
                    color = ObsidianColors.Accent,
                    fontSize = 12.sp
                )
            }
        }

        item(key = "lists_header") {
            SectionTitle("Custom Filter Lists (${filterLists.size})")
        }

        if (filterLists.isEmpty()) {
            item(key = "lists_empty") {
                Text(
                    text = "No custom filter lists added yet. Paste a list URL below or use QR Import.",
                    color = ObsidianColors.TextMuted,
                    fontSize = 12.sp
                )
            }
        }

        items(filterLists, key = { it.id }) { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianColors.SurfaceElevated)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = { onToggleList(entry.id) },
                    modifier = Modifier.weight(1f),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                    colors = obsidianSurfaceColors(
                        containerColor = ObsidianColors.Surface,
                        focusedContainerColor = ObsidianColors.SurfaceFocused
                    ),
                    border = obsidianSurfaceBorder(radiusDp = 8)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name,
                                color = ObsidianColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = buildString {
                                append(if (entry.ruleCount > 0) "${entry.ruleCount} lines" else "Not cached yet")
                                if (!entry.lastError.isNullOrBlank()) append(" · ${entry.lastError}")
                            }
                            Text(
                                text = meta,
                                color = if (!entry.lastError.isNullOrBlank()) ObsidianColors.Danger else ObsidianColors.TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (entry.enabled) "ON" else "OFF",
                            color = if (entry.enabled) ObsidianColors.ShieldGreen else ObsidianColors.TextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    onClick = { onRemoveList(entry.id) },
                    modifier = Modifier.size(38.dp),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                    colors = obsidianSurfaceColors(),
                    border = obsidianSurfaceBorder(radiusDp = 8)
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ObsidianIcons.Trash,
                            contentDescription = "Remove List",
                            tint = ObsidianColors.Danger,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        item(key = "direct_paste") {
            SectionTitle("Direct Copy-Paste (URLs or Raw Rules)")
            Spacer(modifier = Modifier.height(6.dp))
            TvTextInputField(
                value = pasteBox,
                onValueChange = { pasteBox = it },
                placeholder = "Select to paste filter list URLs (https://...) or raw rules (||ads.example.com^, 0.0.0.0 tracker.net, @@||ok.com^, ##.ad)...",
                focusScale = focusScale,
                surfaceFocusRequester = pasteInputFocus,
                singleLine = false,
                height = 84.dp,
                fontSize = 12.sp,
                onRegisterTextExit = onRegisterTextExit,
                onFocused = { onRememberFocus(pasteInputFocus) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvActionButton(
                    label = "Add Pasted URLs / Rules",
                    focusScale = focusScale,
                    onClick = {
                        if (pasteBox.isNotBlank()) {
                            onRememberFocus(addPastedBtnFocus)
                            onPasteRulesOrUrls(pasteBox)
                            pasteBox = ""
                            pasteFeedback = "Added and reloaded adblock rules."
                        }
                    },
                    modifier = Modifier
                        .width(220.dp)
                        .focusRequester(addPastedBtnFocus)
                        .onFocusChanged { if (it.hasFocus) onRememberFocus(addPastedBtnFocus) },
                    accent = true
                )
                if (pasteFeedback != null) {
                    Text(
                        text = pasteFeedback ?: "",
                        color = ObsidianColors.ShieldGreen,
                        fontSize = 12.sp
                    )
                }
            }
        }

        item(key = "custom_rules") {
            SectionTitle("Custom Raw Rules Editor")
            Spacer(modifier = Modifier.height(6.dp))
            TvTextInputField(
                value = editingCustom,
                onValueChange = { editingCustom = it },
                placeholder = "No custom rules saved yet. Select to edit.",
                focusScale = focusScale,
                surfaceFocusRequester = customRulesFocus,
                singleLine = false,
                height = 92.dp,
                fontSize = 12.sp,
                onRegisterTextExit = onRegisterTextExit,
                onFocused = { onRememberFocus(customRulesFocus) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            TvActionButton(
                label = "Save Custom Rules",
                focusScale = focusScale,
                onClick = {
                    onRememberFocus(saveCustomBtnFocus)
                    onSaveCustomRules(editingCustom)
                    pasteFeedback = "Custom rules saved."
                },
                modifier = Modifier
                    .width(190.dp)
                    .focusRequester(saveCustomBtnFocus)
                    .onFocusChanged { if (it.hasFocus) onRememberFocus(saveCustomBtnFocus) }
            )
        }
    }
}

@Composable
private fun RemoteControlsTab() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ControlHintRow("D-Pad Arrows", "Move virtual mouse cursor; auto-scrolls at screen edges")
        ControlHintRow("OK / Center", "Click at cursor (opens keyboard in text fields)")
        ControlHintRow("Fullscreen Video", "Hardware WebView / Media3 4K player; cursor auto-hides after 2.5s (move D-pad to reveal controls)")
        ControlHintRow("AnantPlayer Remote", "OK pauses/plays, Left/Right skips, Up shows controls, Down opens player buttons, Back exits to webpage")
        ControlHintRow("Menu or Long-Press Back", "Toggle Brave Multi-Tab Bar & Shields overlay while browsing")
        ControlHintRow("Push Cursor to Top Edge", "Summon Multi-Tab & Shields Bar when scrolled to top")
        ControlHintRow("Back", "Exit fullscreen video -> Close modal/overlay -> Tab Back -> Home -> Exit")
        ControlHintRow("Hold OK on Favorite", "Rename, reorder, or delete pinned favorite")
    }
}

@Composable
private fun ControlHintRow(keyLabel: String, desc: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianColors.SurfaceElevated)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = keyLabel,
            color = ObsidianColors.Accent,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = desc,
            color = ObsidianColors.TextSecondary,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    focusScale: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = ObsidianColors.SurfaceElevated,
            focusedContainerColor = ObsidianColors.SurfaceFocused
        ),
        border = obsidianSurfaceBorder(radiusDp = 12)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = ObsidianColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = ObsidianColors.TextMuted,
                    fontSize = 11.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = if (checked) "ON" else "OFF",
                color = if (checked) ObsidianColors.ShieldGreen else ObsidianColors.TextMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        color = ObsidianColors.TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.4.sp
    )
}
