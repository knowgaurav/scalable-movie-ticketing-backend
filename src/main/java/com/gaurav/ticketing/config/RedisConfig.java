package com.gaurav.ticketing.config;

import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;

@Configuration
@EnableCaching
@EnableConfigurationProperties(SeatHoldProperties.class)
public class RedisConfig {

    public static final String MOVIES_CACHE = "movies";
    public static final String MOVIES_CATALOG_CACHE = "movies-catalog";

    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory) {
        GenericJacksonJsonRedisSerializer valueSerializer = jsonSerializer();

        RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith("ticketing:cache:")
                .entryTtl(Duration.ofMinutes(5))
                .disableCachingNullValues()
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(valueSerializer));

        RedisCacheWriter writer = RedisCacheWriter.create(
                connectionFactory,
                settings -> settings.immediateWrites().batchStrategy(BatchStrategies.scan(1000))
        );

        return RedisCacheManager.builder(writer)
                .cacheDefaults(defaultConfig)
                .transactionAware()
                .withCacheConfiguration(MOVIES_CACHE, defaultConfig.entryTtl(Duration.ofMinutes(10)))
                .withCacheConfiguration(MOVIES_CATALOG_CACHE, defaultConfig.entryTtl(Duration.ofMinutes(2)))
                .build();
    }

    private GenericJacksonJsonRedisSerializer jsonSerializer() {
        return GenericJacksonJsonRedisSerializer.builder()
                .enableDefaultTyping(BasicPolymorphicTypeValidator.builder()
                        .allowIfSubType("com.gaurav.ticketing.")
                        .allowIfSubType("java.util.")
                        .allowIfSubType("java.math.")
                        .allowIfSubType("java.time.")
                        .build())
                .build();
    }
}
