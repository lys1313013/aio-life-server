package top.aiolife.system.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.Mockito;
import org.springframework.core.io.FileSystemResource;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.util.ReflectionTestUtils;
import top.aiolife.core.mybatis.NumericBooleanTypeHandler;
import top.aiolife.record.mapper.ITimeRecordMapper;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.TimeRecordDayCache;
import top.aiolife.record.service.impl.TimeRecordServiceImpl;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.support.CurrentSchema;
import top.aiolife.system.mapper.IWorkCalendarMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 仅连接显式指定端口的本地临时 PostgreSQL/Redis，不启动应用或读取正式环境配置。 */
@EnabledIfEnvironmentVariable(named = "AIO_CALENDAR_TEST_PG_PORT", matches = "[0-9]+")
@EnabledIfEnvironmentVariable(named = "AIO_CALENDAR_TEST_REDIS_PORT", matches = "[0-9]+")
class WorkCalendarIntegrationTest {
    @Test
    void testCalendar_真实SQL及Redis缓存与推荐链路() throws Exception {
        var dataSource = new DriverManagerDataSource(
                "jdbc:postgresql://127.0.0.1:"
                        + System.getenv("AIO_CALENDAR_TEST_PG_PORT")
                        + "/aio_calendar_test?stringtype=unspecified",
                "postgres",
                "calendar_test");
        try (var connection = dataSource.getConnection()) {
            new JdbcTemplate(dataSource).execute(CurrentSchema.table("sys_work_calendar"));
            ScriptUtils.executeSqlScript(
                    connection, new FileSystemResource("sql/migrations/V20261110_02_007__work_calendar_2026.sql"));
        }
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("""
                CREATE TABLE time_record (
                    id BIGINT PRIMARY KEY, user_id BIGINT, date DATE, category_id BIGINT,
                    start_minute INT, end_minute INT, is_deleted INT DEFAULT 0, title TEXT,
                    relate_id BIGINT, relate_type INT, update_time TIMESTAMP
                )
                """);
        jdbc.execute("""
                INSERT INTO time_record (id,user_id,date,category_id,start_minute,end_minute,is_deleted) VALUES
                ('1',1,'2026-09-20',104,600,699,0),
                ('2',1,'2026-09-20',106,700,799,0),
                ('3',1,'2026-09-25',105,600,699,0),
                ('4',1,'2026-09-25',104,900,999,0),
                ('5',1,'2026-09-25',107,1000,1099,0),
                ('6',2,'2026-09-20',999,600,699,0),
                ('7',1,'2026-09-20',999,600,699,1),
                ('8',1,'2025-12-30',999,600,699,0)
                """);
        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.getTypeHandlerRegistry().register(NumericBooleanTypeHandler.class);
        configuration.addMapper(IWorkCalendarMapper.class);
        configuration.addMapper(ITimeRecordMapper.class);
        var factoryBean = new MybatisSqlSessionFactoryBean();
        factoryBean.setDataSource(dataSource);
        factoryBean.setConfiguration(configuration);
        var factory = factoryBean.getObject();
        assertNotNull(factory);
        var redisFactory = new LettuceConnectionFactory(
                "127.0.0.1", Integer.parseInt(System.getenv("AIO_CALENDAR_TEST_REDIS_PORT")));
        redisFactory.afterPropertiesSet();
        try (var session = factory.openSession(true)) {
            var redis = new StringRedisTemplate(redisFactory);
            var calendarMapper = spy(session.getMapper(IWorkCalendarMapper.class));
            var calendar = new WorkCalendarServiceImpl(calendarMapper, redis);
            var date = LocalDate.of(2026, 9, 21);
            var key = "workCalendar:prevDate:2026-09-21";
            assertEquals(LocalDate.of(2026, 9, 20), calendar.findPreviousComparableDate(date));
            assertEquals("2026-09-20", redis.opsForValue().get(key));
            Long ttl = redis.getExpire(key, TimeUnit.SECONDS);
            assertNotNull(ttl);
            assertTrue(ttl > 172_740 && ttl <= 172_800, "TTL 应为 2 天");
            clearInvocations(calendarMapper);
            assertEquals(LocalDate.of(2026, 9, 20), calendar.findPreviousComparableDate(date));
            verifyNoInteractions(calendarMapper);

            var timeMapper = session.getMapper(ITimeRecordMapper.class);
            var categories = mock(ITimeTrackerCategoryService.class);
            when(categories.listUserVisibleCategories(1L))
                    .thenReturn(Stream.of(104L, 105L, 106L, 107L)
                            .map(id -> {
                                var category = new TimeTrackerCategoryEntity();
                                category.setId(id);
                                category.setName("分类" + id);
                                return category;
                            })
                            .toList());
            var service = new TimeRecordServiceImpl(
                    timeMapper,
                    null,
                    null,
                    null,
                    calendar,
                    new TimeRecordDayCache(timeMapper),
                    categories,
                    Mockito.mock(SecondaryLockGuard.class),
                    null);
            ReflectionTestUtils.setField(service, "baseMapper", timeMapper);
            try (var clock = mockStatic(LocalDateTime.class, CALLS_REAL_METHODS)) {
                var now = LocalDateTime.of(2026, 12, 31, 12, 0);
                clock.when(LocalDateTime::now).thenReturn(now);
                assertEquals(104L, service.recommendType(1L, "2026-09-21", 600));
                assertEquals(105L, service.recommendType(1L, "2026-09-26", 600));
                assertEquals(2, service.queryDay(1L, date.minusDays(1)).size());
                assertEquals(104L, service.recommendType(1L, date.toString(), 699));
                assertEquals(106L, service.recommendType(1L, date.toString(), 700));
                assertTrue(service.queryDay(1L, date.minusDays(2)).isEmpty());
                // 单实体查询改为列表，重叠数据不会抛 TooManyResultsException。
                jdbc.update("INSERT INTO time_record VALUES ('9',1,'2026-09-20',106,600,699,0)");
                session.clearCache();
                assertEquals(3, service.queryDay(1L, date.minusDays(1)).size());
                assertNull(service.recommendType(1L, "2026-09-21", 601));
            }

            // 修正日历后只清除受影响的目标日期缓存，下次请求重新查库。
            jdbc.update("UPDATE sys_work_calendar SET day_type=1 WHERE calendar_date='2026-09-20'");
            session.clearCache();
            calendar.evictPreviousComparableDate(date);
            assertEquals(LocalDate.of(2026, 9, 18), calendar.findPreviousComparableDate(date));

            assertNull(calendar.findPreviousComparableDate(LocalDate.of(2026, 1, 1)));
            assertFalse(Boolean.TRUE.equals(redis.hasKey("workCalendar:prevDate:2026-01-01")));
            assertNull(service.recommendType(1L, "2027-01-04", 600));
        } finally {
            redisFactory.destroy();
        }
    }
}
