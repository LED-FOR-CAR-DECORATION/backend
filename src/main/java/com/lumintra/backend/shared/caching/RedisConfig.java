package com.lumintra.backend.shared.caching;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.time.Duration;

@Configuration
@EnableCaching
public class RedisConfig implements CachingConfigurer {

    /**
     * Redis-backed caches by default. With {@code app.redis.enabled=false} every {@code @Cacheable} call goes
     * straight to the database (no Redis attempt, no timeout), which is what we want when measuring queries.
     */
    @Bean
    public CacheManager cacheManager(RedisConnectionFactory connectionFactory,
                                     @Value("${app.redis.enabled:true}") boolean redisEnabled) {
        if (!redisEnabled) {
            return new NoOpCacheManager();
        }
        // default TTL is 15min
        RedisCacheConfiguration defaultCacheConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(15))
                .disableCachingNullValues()
                .computePrefixWith(cacheName -> cacheName + ":")
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(RedisSerializer.string()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(RedisSerializer.json()));

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaultCacheConfig)
                .withCacheConfiguration("store:products", defaultCacheConfig.entryTtl(Duration.ofMinutes(15)))
                .withCacheConfiguration("store:product", defaultCacheConfig.entryTtl(Duration.ofMinutes(30)))
                .withCacheConfiguration("store:tags", defaultCacheConfig.entryTtl(Duration.ofMinutes(60)))
                .withCacheConfiguration("store:product-facets", defaultCacheConfig.entryTtl(Duration.ofMinutes(15)))
                .withCacheConfiguration("store:recommendations", defaultCacheConfig.entryTtl(Duration.ofMinutes(10)))
                .withCacheConfiguration("dashboard:manager:kpi", defaultCacheConfig.entryTtl(Duration.ofSeconds(300)))
                .build();
    }

    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(RedisSerializer.string());
        template.setValueSerializer(RedisSerializer.json());
        return template;
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new CustomCacheErrorHandler();
    }
}
