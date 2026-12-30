package top.aiolife.config;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.vo.TimeRecordListVO;
import top.aiolife.record.service.TimeRecordDayCache;
import top.aiolife.record.service.TimeTrackerCategoryCache;
import top.aiolife.record.service.UserDictDataCache;
import top.aiolife.sso.service.UserProfileCache;

/**
 * Redis配置类
 *
 * @author Lys
 * @date 2025/12/06 23:58
 */
@Configuration
// 让缓存切面包裹事务，普通写方法成功提交后再执行 @CacheEvict。
@EnableCaching(order = Ordered.LOWEST_PRECEDENCE - 1)
@Slf4j
public class RedisConfig implements CachingConfigurer {

    /**
     * 配置 CacheManager
     */
    @Bean
    @Primary
    public RedisCacheManager cacheManager(RedisConnectionFactory factory, ObjectMapper objectMapper) {
        // 通用缓存保留 @class，独立于业务列表和 HTTP 的无类型标记 JSON。
        var defaultSerializer = GenericJacksonJsonRedisSerializer.builder(JsonMapper::builderWithJackson2Defaults)
                .enableDefaultTyping(BasicPolymorphicTypeValidator.builder()
                        .allowIfSubType("top.aiolife.")
                        .allowIfSubType(Collection.class)
                        .allowIfSubType(Map.class)
                        .build())
                .build();
        RedisCacheConfiguration cacheConfiguration = RedisCacheConfiguration.defaultCacheConfig()
                .computePrefixWith(name -> name + ":") // 替换默认的 "::" 分隔符为 ":"
                .entryTtl(Duration.ofHours(1)) // 默认缓存1小时
                .disableCachingNullValues()
                .serializeKeysWith(
                        RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(defaultSerializer));

        var profileConfiguration =
                cacheConfiguration.serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(
                        new JacksonJsonRedisSerializer<>(objectMapper, UserProfileCache.Profile.class)));
        var daySerializer = new JacksonJsonRedisSerializer<List<TimeRecordListVO>>(
                objectMapper,
                objectMapper.getTypeFactory().constructCollectionType(List.class, TimeRecordListVO.class));
        var dayConfiguration = cacheConfiguration
                .entryTtl(Duration.ofHours(1))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(daySerializer));
        var dictSerializer = new JacksonJsonRedisSerializer<List<UserDictDataEntity>>(
                objectMapper,
                objectMapper.getTypeFactory().constructCollectionType(List.class, UserDictDataEntity.class));
        var dictConfiguration = cacheConfiguration
                .entryTtl(Duration.ofMinutes(60))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(dictSerializer));
        var categorySerializer = new JacksonJsonRedisSerializer<List<TimeTrackerCategoryEntity>>(
                objectMapper,
                objectMapper.getTypeFactory().constructCollectionType(List.class, TimeTrackerCategoryEntity.class));
        var categoryConfiguration = cacheConfiguration
                .entryTtl(Duration.ofMinutes(5))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(categorySerializer));
        // 保证提交后失效与回源重建在返回前可见，写入故障交由 CacheErrorHandler 处理。
        var writer = RedisCacheWriter.create(factory, RedisCacheWriter.RedisCacheWriterConfigurer::immediateWrites);
        return RedisCacheManager.builder(writer)
                .cacheDefaults(cacheConfiguration)
                .withInitialCacheConfigurations(Map.of(
                        UserProfileCache.CACHE_NAME,
                        profileConfiguration,
                        TimeRecordDayCache.CACHE_NAME,
                        dayConfiguration,
                        UserDictDataCache.CACHE_NAME,
                        dictConfiguration,
                        TimeTrackerCategoryCache.CACHE_NAME,
                        categoryConfiguration))
                .build();
    }

    /** 用户资料、日列表、字典和时迹分类缓存故障时回源；其他缓存保留原有异常行为。 */
    @Override
    @Bean
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            private void handle(RuntimeException exception, Cache cache) {
                if (!UserProfileCache.CACHE_NAME.equals(cache.getName())
                        && !TimeRecordDayCache.CACHE_NAME.equals(cache.getName())
                        && !UserDictDataCache.CACHE_NAME.equals(cache.getName())
                        && !TimeTrackerCategoryCache.CACHE_NAME.equals(cache.getName())) {
                    throw exception;
                }
                log.warn("Cache operation failed: cache={}", cache.getName(), exception);
            }

            @Override
            public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
                handle(e, cache);
            }

            @Override
            public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
                handle(e, cache);
            }

            @Override
            public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
                handle(e, cache);
            }

            @Override
            public void handleCacheClearError(RuntimeException e, Cache cache) {
                handle(e, cache);
            }
        };
    }
}
