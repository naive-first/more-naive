package com.naivefirst.morenaive.featureflag

import com.naivefirst.morenaive.featureflag.infrastructure.out.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.config.FeatureFlagProperties
import com.naivefirst.morenaive.featureflag.domain.FeatureFlagSnapshot
import com.naivefirst.morenaive.featureflag.domain.FlagStatus
import io.micrometer.core.instrument.MeterRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.ObjectProvider
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

class FeatureFlagLocalCacheTest {
    private val noOpRegistryProvider = object : ObjectProvider<MeterRegistry> {
        override fun getObject(): MeterRegistry = throw UnsupportedOperationException()
        override fun getObject(vararg args: Any?): MeterRegistry = throw UnsupportedOperationException()
        override fun getIfAvailable(): MeterRegistry? = null
        override fun getIfUnique(): MeterRegistry? = null
    }

    private fun snapshot(version: Long, rollout: Int = 50): FeatureFlagSnapshot = FeatureFlagSnapshot(
        flagKey = "demo-v2-rollout",
        rolloutPercentage = rollout,
        status = FlagStatus.ACTIVE,
        autoRollbackEnabled = true,
        errorRateThreshold = 0.20,
        minSampleSize = 20,
        windowSeconds = 10,
        metricsResetAt = Instant.EPOCH,
        version = version,
    )

    @Test
    @DisplayName("version이 같거나 낮은 구버전 스냅샷은 L1 캐시를 덮어쓰지 않는다")
    fun `putIfNewer ignores equal or stale versions`() {
        val cache = FeatureFlagLocalCache(FeatureFlagProperties(), noOpRegistryProvider)

        assertThat(cache.putIfNewer(snapshot(version = 5, rollout = 50))).isTrue()
        assertThat(cache.putIfNewer(snapshot(version = 5, rollout = 10))).isFalse()
        assertThat(cache.putIfNewer(snapshot(version = 3, rollout = 0))).isFalse()
        assertThat(cache.getIfPresent("demo-v2-rollout")?.rolloutPercentage).isEqualTo(50)

        assertThat(cache.putIfNewer(snapshot(version = 6, rollout = 0))).isTrue()
        assertThat(cache.getIfPresent("demo-v2-rollout")?.rolloutPercentage).isEqualTo(0)
    }

    @Test
    @DisplayName("getOrLoad는 캐시 적중 시 로더를 재호출하지 않고 invalidate 후에만 다시 로드한다")
    fun `getOrLoad caches result until invalidated`() {
        val cache = FeatureFlagLocalCache(FeatureFlagProperties(), noOpRegistryProvider)
        val loads = AtomicInteger(0)

        val first = cache.getOrLoad("demo-v2-rollout") {
            loads.incrementAndGet()
            snapshot(version = 1, rollout = 25)
        }
        val second = cache.getOrLoad("demo-v2-rollout") {
            loads.incrementAndGet()
            snapshot(version = 2, rollout = 80)
        }

        assertThat(loads.get()).isEqualTo(1)
        assertThat(first?.rolloutPercentage).isEqualTo(25)
        assertThat(second?.rolloutPercentage).isEqualTo(25)

        cache.invalidate("demo-v2-rollout")
        val reloaded = cache.getOrLoad("demo-v2-rollout") {
            loads.incrementAndGet()
            snapshot(version = 2, rollout = 80)
        }
        assertThat(loads.get()).isEqualTo(2)
        assertThat(reloaded?.rolloutPercentage).isEqualTo(80)
    }
}
