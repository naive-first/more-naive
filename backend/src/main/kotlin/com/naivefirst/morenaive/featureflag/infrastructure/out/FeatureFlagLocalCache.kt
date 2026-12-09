package com.naivefirst.morenaive.featureflag.infrastructure.out

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.naivefirst.morenaive.featureflag.config.FeatureFlagProperties
import com.naivefirst.morenaive.featureflag.domain.FeatureFlagSnapshot
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Component
import java.time.Duration

@Component
class FeatureFlagLocalCache(
    properties: FeatureFlagProperties,
    meterRegistryProvider: ObjectProvider<MeterRegistry>,
) {
    private sealed interface CacheEntry {
        data class Present(val snapshot: FeatureFlagSnapshot) : CacheEntry
        data object Missing : CacheEntry
    }

    private val cache: Cache<String, CacheEntry> = Caffeine.newBuilder()
        .maximumSize(properties.cache.l1MaxSize)
        .expireAfterWrite(Duration.ofSeconds(properties.cache.l1TtlSeconds))
        .recordStats()
        .build<String, CacheEntry>()
        .also { built ->
            meterRegistryProvider.ifAvailable { registry ->
                CaffeineCacheMetrics.monitor(registry, built, "featureFlags")
            }
        }

    fun getOrLoad(flagKey: String, loader: () -> FeatureFlagSnapshot?): FeatureFlagSnapshot? {
        val entry = cache.get(flagKey) {
            val loaded = loader()
            if (loaded != null) CacheEntry.Present(loaded) else CacheEntry.Missing
        }
        return (entry as? CacheEntry.Present)?.snapshot
    }

    fun getIfPresent(flagKey: String): FeatureFlagSnapshot? =
        (cache.getIfPresent(flagKey) as? CacheEntry.Present)?.snapshot

    fun putIfNewer(snapshot: FeatureFlagSnapshot): Boolean {
        var updated = false
        cache.asMap().compute(snapshot.flagKey) { _, existing ->
            val current = (existing as? CacheEntry.Present)?.snapshot
            if (current != null && current.version >= snapshot.version) {
                existing
            } else {
                updated = true
                CacheEntry.Present(snapshot)
            }
        }
        return updated
    }

    fun invalidate(flagKey: String) {
        cache.invalidate(flagKey)
    }

    fun invalidateAll() {
        cache.invalidateAll()
    }
}
