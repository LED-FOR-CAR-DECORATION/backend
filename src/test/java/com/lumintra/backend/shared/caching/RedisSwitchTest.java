package com.lumintra.backend.shared.caching;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.RedisConnectionFailureException;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** app.redis.enabled: Redis on by default, fully off (no Redis calls at all) when false. */
@ExtendWith(MockitoExtension.class)
class RedisSwitchTest {

    @Mock
    private RedisTemplate<String, Object> redisTemplate;
    @Mock
    private ValueOperations<String, Object> valueOperations;
    @Mock
    private RedisConnectionFactory connectionFactory;

    @Test
    @DisplayName("UTCID01 [N]: with Redis disabled every SafeCacheService call fails fast without touching Redis")
    void safeCacheService_disabled_failsFastWithoutRedis() {
        SafeCacheService service = new SafeCacheService(redisTemplate, false);

        assertThatThrownBy(() -> service.hasKey("k")).isInstanceOf(CacheUnavailableException.class)
                .hasMessageContaining("disabled");
        assertThatThrownBy(() -> service.get("k")).isInstanceOf(CacheUnavailableException.class);
        assertThatThrownBy(() -> service.set("k", "v", Duration.ofMinutes(1))).isInstanceOf(CacheUnavailableException.class);
        verifyNoInteractions(redisTemplate);
    }

    @Test
    @DisplayName("UTCID02 [N]: with Redis enabled SafeCacheService reads from Redis")
    void safeCacheService_enabled_usesRedis() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("k")).thenReturn("v");

        assertThat(new SafeCacheService(redisTemplate, true).get("k")).isEqualTo("v");
    }

    @Test
    @DisplayName("UTCID03 [A]: when enabled Redis fails, the circuit opens and the next call fails fast without Redis")
    void safeCacheService_failure_opensCircuit() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("k")).thenThrow(new RedisConnectionFailureException("refused"));
        SafeCacheService service = new SafeCacheService(redisTemplate, true);

        assertThatThrownBy(() -> service.get("k")).isInstanceOf(CacheUnavailableException.class);
        assertThatThrownBy(() -> service.get("k")).isInstanceOf(CacheUnavailableException.class)
                .hasMessageContaining("OPEN");
        verify(redisTemplate, times(1)).opsForValue();
    }

    @Test
    @DisplayName("UTCID04 [N]: the cache manager is a no-op when Redis is disabled and Redis-backed otherwise")
    void cacheManager_followsSwitch() {
        RedisConfig config = new RedisConfig();

        CacheManager disabled = config.cacheManager(connectionFactory, false);
        CacheManager enabled = config.cacheManager(connectionFactory, true);

        assertThat(disabled).isInstanceOf(NoOpCacheManager.class);
        assertThat(enabled).isInstanceOf(RedisCacheManager.class);
        verifyNoInteractions(connectionFactory);
    }
}
