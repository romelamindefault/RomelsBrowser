package com.obsidian.tvbrowser.adblock

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class AdblockEngine(private val repository: AdblockRepository) {

    @Volatile
    private var snapshot: AdblockSnapshot = AdblockSnapshot.EMPTY

    private val executor = Executors.newSingleThreadExecutor()

    private val _stats = MutableStateFlow(AdblockStats())
    val stats: StateFlow<AdblockStats> = _stats.asStateFlow()

    private val pageBlockedCounter = AtomicInteger(0)
    private val _pageBlockedCount = MutableStateFlow(0)
    val pageBlockedCount: StateFlow<Int> = _pageBlockedCount.asStateFlow()

    private val totalBlockedCounter = AtomicInteger(0)
    private val _totalBlockedCount = MutableStateFlow(0)
    val totalBlockedCount: StateFlow<Int> = _totalBlockedCount.asStateFlow()

    init {
        reloadFromDiskAsync()
    }

    fun reloadFromDiskAsync(
        braveEnabled: Boolean = true,
        ublockEnabled: Boolean = true,
        onDone: (() -> Unit)? = null
    ) {
        executor.execute {
            reloadFromDiskSync(braveEnabled = braveEnabled, ublockEnabled = ublockEnabled)
            onDone?.invoke()
        }
    }

    fun reloadFromDiskSync(
        braveEnabled: Boolean = true,
        ublockEnabled: Boolean = true
    ) {
        val builder = AdblockRuleBuilder()

        if (braveEnabled) {
            builder.parseText(DefaultRules.BUILTIN_BASELINE_RULES)
            for (preset in DefaultRules.bravePresetLists()) {
                repository.forEachPresetCachedLine(preset.id) { line ->
                    builder.parseLine(line)
                }
            }
        }

        if (ublockEnabled) {
            builder.parseText(DefaultRules.UBLOCK_BUILTIN_RULES)
            for (preset in DefaultRules.ublockPresetLists()) {
                repository.forEachPresetCachedLine(preset.id) { line ->
                    builder.parseLine(line)
                }
            }
        }

        for (entry in repository.lists.value) {
            if (!entry.enabled) continue
            repository.forEachCachedLine(entry.id) { line ->
                builder.parseLine(line)
            }
        }

        val custom = repository.customRules.value
        if (custom.isNotBlank()) {
            builder.parseText(custom)
        }

        val built = builder.build()
        snapshot = built
        _stats.value = built.stats
    }

    fun evaluateRequest(
        url: String,
        pageHost: String?,
        isMainFrame: Boolean,
        adblockEnabled: Boolean
    ): AdblockDecision {
        if (!adblockEnabled || isMainFrame) return AdblockDecision(false)
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return AdblockDecision(false)
        }
        val decision = snapshot.evaluate(url, pageHost)
        if (decision.blocked) {
            _pageBlockedCount.value = pageBlockedCounter.incrementAndGet()
            _totalBlockedCount.value = totalBlockedCounter.incrementAndGet()
        }
        return decision
    }

    fun shouldBlockRequest(
        url: String,
        pageHost: String?,
        isMainFrame: Boolean,
        adblockEnabled: Boolean
    ): Boolean = evaluateRequest(url, pageHost, isMainFrame, adblockEnabled).blocked

    fun resetPageBlockedCount() {
        pageBlockedCounter.set(0)
        _pageBlockedCount.value = 0
    }

    fun recordExternalBlock() {
        _pageBlockedCount.value = pageBlockedCounter.incrementAndGet()
        _totalBlockedCount.value = totalBlockedCounter.incrementAndGet()
    }

    fun recordExternalBlocks(count: Int) {
        if (count <= 0) return
        _pageBlockedCount.value = pageBlockedCounter.addAndGet(count)
        _totalBlockedCount.value = totalBlockedCounter.addAndGet(count)
    }

    fun exportExtensionRules(): ExtensionShieldsRules {
        val snap = snapshot
        return ExtensionShieldsRules(
            blockedDomains = snap.exportedBlockedDomains,
            allowedDomains = snap.exportedAllowedDomains,
            blockedPatterns = snap.blockedPatterns.take(1500),
            allowedPatterns = snap.allowedPatterns.take(1000)
        )
    }

    fun getCosmeticCss(pageHost: String?): String = snapshot.getCosmeticCss(pageHost)

    fun getScriptletsForHost(pageHost: String?): List<ScriptletRule> = snapshot.getScriptletsForHost(pageHost)

    fun shutdown() {
        executor.shutdownNow()
    }
}
