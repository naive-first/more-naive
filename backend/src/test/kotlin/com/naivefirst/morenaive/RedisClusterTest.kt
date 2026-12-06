package com.naivefirst.morenaive

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.core.StringRedisTemplate
import java.time.Duration
import java.util.UUID

@SpringBootTest
class RedisClusterTest @Autowired constructor(
    private val connectionFactory: RedisConnectionFactory,
    private val redis: StringRedisTemplate,
) {
    @Test
    @DisplayName("설정한 Redis에 cluster 모드로 접속하고 모든 slot이 할당된 정상 클러스터를 본다")
    fun `설정한 Redis에 cluster 모드로 접속하고 모든 slot이 할당된 정상 클러스터를 본다`() {
        // Given: REDIS_CLUSTER_NODES로 받은 cluster 설정
        // When: cluster 전용 연결을 열어 클러스터 상태를 조회한다. 단일 노드 설정이면 여기서 예외가 난다.
        val clusterInfo = connectionFactory.clusterConnection.use { it.clusterGetClusterInfo() }
        // Then
        assertThat(clusterInfo.state).isEqualTo("ok")
        assertThat(clusterInfo.slotsAssigned).isEqualTo(16384L)
    }

    @Test
    @DisplayName("비밀번호로 인증한 연결로 key를 쓰고 같은 값을 다시 읽는다")
    fun `비밀번호로 인증한 연결로 key를 쓰고 같은 값을 다시 읽는다`() {
        // Given: 다른 실행과 겹치지 않는 key
        val key = "redis-cluster-test:${UUID.randomUUID()}"
        try {
            // When
            redis.opsForValue().set(key, "hello 한글", Duration.ofMinutes(1))
            val storedValue = redis.opsForValue().get(key)
            // Then
            assertThat(storedValue).isEqualTo("hello 한글")
        } finally {
            redis.delete(key)
        }
    }
}
