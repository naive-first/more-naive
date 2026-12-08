package com.naivefirst.morenaive.featureflag.cache

import com.github.benmanes.caffeine.cache.Caffeine
import com.github.benmanes.caffeine.cache.LoadingCache
import com.github.benmanes.caffeine.cache.Ticker
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.Optional
import java.util.concurrent.Executor
import java.util.concurrent.ForkJoinPool

@Component
class FeatureFlagLocalCache internal constructor(
    featureFlagLoader: FeatureFlagLoader,
    ticker: Ticker,
    refreshExecutor: Executor,
) {
    @Autowired
    constructor(featureFlagLoader: FeatureFlagLoader) : this(featureFlagLoader, Ticker.systemTicker(), ForkJoinPool.commonPool())

    private val caffeineCache: LoadingCache<String, Optional<FeatureFlagState>> = Caffeine.newBuilder()
        .refreshAfterWrite(SOFT_TTL)
        .expireAfterWrite(HARD_TTL)
        .maximumSize(MAX_SIZE)
        .ticker(ticker)
        .executor(refreshExecutor)
        .build { flagKey -> Optional.ofNullable(featureFlagLoader.load(flagKey)) }

    fun find(flagKey: String): FeatureFlagState? {
        return caffeineCache.get(flagKey).orElse(null)
    }

    fun putIfNewer(newState: FeatureFlagState): Boolean {
        if (!isNewerThanCached(newState)) {
            return false
        }
        var isUpdated = false
        caffeineCache.asMap().compute(newState.flagKey) { _, cachedEntry ->
            val cachedState = cachedEntry?.orElse(null)
            if (cachedState != null && cachedState.version >= newState.version) {
                cachedEntry
            } else {
                isUpdated = true
                Optional.of(newState)
            }
        }
        return isUpdated
    }

    fun evict(flagKey: String) {
        caffeineCache.invalidate(flagKey)
    }

    private fun isNewerThanCached(newState: FeatureFlagState): Boolean {
        val cachedState = caffeineCache.policy().getIfPresentQuietly(newState.flagKey)?.orElse(null)
        return cachedState == null || cachedState.version < newState.version
    }

    companion object {
        private val SOFT_TTL: Duration = Duration.ofSeconds(30)
        private val HARD_TTL: Duration = Duration.ofSeconds(60)
        private const val MAX_SIZE = 1_000L
    }
}
