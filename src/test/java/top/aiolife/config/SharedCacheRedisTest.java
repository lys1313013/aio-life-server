package top.aiolife.config;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.record.mapper.ITimeRecordMapper;
import top.aiolife.record.pojo.entity.TimeRecordEntity;
import top.aiolife.record.service.TimeRecordDayCache;
import top.aiolife.record.service.impl.TimeRecordServiceImpl;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.mapper.UsernameChangeLogMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.pojo.entity.UsernameChangeLogEntity;
import top.aiolife.sso.pojo.req.ChangeUsernameReq;
import top.aiolife.sso.service.UserAvatarFileService;
import top.aiolife.sso.service.UserProfileCache;
import top.aiolife.sso.service.UsernameChangeService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static top.aiolife.support.MockMatchers.anyWrapper;

/** 两个独立的 Spring 上下文，只连接测试任务提供的临时 Redis。 */
@EnabledIfEnvironmentVariable(named = "AIO_LOCK_TEST_REDIS_PORT", matches = "[0-9]+")
class SharedCacheRedisTest {
    private AnnotationConfigApplicationContext instance() {
        var context = new AnnotationConfigApplicationContext();
        context.registerBean(
                LettuceConnectionFactory.class,
                () -> new LettuceConnectionFactory(
                        "127.0.0.1", Integer.parseInt(System.getenv("AIO_LOCK_TEST_REDIS_PORT"))));
        context.registerBean(JsonMapper.class, JsonConfig::apiMapper);
        context.registerBean(UserMapper.class, () -> mock(UserMapper.class));
        context.registerBean(UserAvatarFileService.class, () -> mock(UserAvatarFileService.class));
        context.registerBean(UsernameChangeLogMapper.class, () -> mock(UsernameChangeLogMapper.class));
        context.registerBean(ITimeRecordMapper.class, () -> mock(ITimeRecordMapper.class));
        context.register(
                RedisConfig.class, UserProfileCache.class, UsernameChangeService.class, TimeRecordDayCache.class);
        context.refresh();
        return context;
    }

    @Test
    void 默认管理器共享资料且另一实例修改账号后失效() {
        try (var first = instance();
                var second = instance()) {
            assertInstanceOf(RedisCacheManager.class, first.getBean(CacheManager.class));
            long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
            var reader = first.getBean(UserProfileCache.class);
            var users = first.getBean(UserMapper.class);
            var user = new UserEntity();
            user.setId(id);
            user.setUsername("before");
            when(users.selectById(id)).thenReturn(user);
            try {
                assertEquals("before", reader.get(id).accountUsername());
                var writer = second.getBean(UserMapper.class);
                assertEquals(
                        "before", second.getBean(UserProfileCache.class).get(id).accountUsername());
                verify(writer, never()).selectById(id);
                when(writer.lockUsername(id)).thenReturn("before");
                when(writer.usernameState(eq(id), anyInt())).thenReturn(new UserMapper.UsernameState("before", 0));
                when(writer.changeUsername(eq(id), eq("after"), any())).thenReturn(1);
                when(second.getBean(UsernameChangeLogMapper.class).insert(any(UsernameChangeLogEntity.class)))
                        .thenReturn(1);
                second.getBean(UsernameChangeService.class).change(id, new ChangeUsernameReq("before", "after"));
                user.setUsername("after");
                assertEquals("after", reader.get(id).accountUsername());
                verify(users, times(2)).selectById(id);
            } finally {
                first.getBean(CacheManager.class)
                        .getCache(UserProfileCache.CACHE_NAME)
                        .evict(id);
            }
        }
    }

    @Test
    void 另一实例清理日列表后推荐立即使用新增记录() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), "test"), TimeRecordEntity.class);
        try (var first = instance();
                var second = instance()) {
            var date = LocalDate.of(2026, 12, 21);
            long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
            var mapper = first.getBean(ITimeRecordMapper.class);
            var service = new TimeRecordServiceImpl(
                    mapper, null, null, null, null, first.getBean(TimeRecordDayCache.class), null, null, null);
            var before = new TimeRecordEntity();
            before.setStartMinute(0);
            before.setEndMinute(1131);
            var added = new TimeRecordEntity();
            added.setStartMinute(1132);
            added.setEndMinute(1334);
            when(mapper.selectList(anyWrapper())).thenReturn(List.of(before)).thenReturn(List.of(before, added));
            var shared = second.getBean(CacheManager.class).getCache(TimeRecordDayCache.CACHE_NAME);
            try {
                assertEquals(
                        1132,
                        service.recommendNext(id, date.toString())
                                .getRecommend()
                                .getStartMinute());
                assertEquals(
                        1,
                        second.getBean(TimeRecordDayCache.class)
                                .queryDay(id, date)
                                .size());
                shared.evict(id + ":" + date);
                assertEquals(
                        1335,
                        service.recommendNext(id, date.toString())
                                .getRecommend()
                                .getStartMinute());
                assertEquals(
                        2,
                        second.getBean(TimeRecordDayCache.class)
                                .queryDay(id, date)
                                .size());
            } finally {
                shared.evict(id + ":" + date);
            }
        }
    }
}
