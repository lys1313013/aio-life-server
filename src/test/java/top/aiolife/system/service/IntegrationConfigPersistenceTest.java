package top.aiolife.system.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.LocalCacheScope;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.record.config.FootprintMapProperties;
import top.aiolife.record.notification.NotificationCryptoService;
import top.aiolife.system.mapper.ISystemConfigMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IntegrationConfigPersistenceTest {
    @Test
    void testPersistence_独立读取实例即时读取更新且密钥仅保存密文() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:integration_config;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        var jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                CREATE TABLE sys_config (
                    id BIGINT PRIMARY KEY, config_key VARCHAR(100) NOT NULL UNIQUE,
                    config_value TEXT, config_type VARCHAR(20), description VARCHAR(255),
                    is_deleted INT DEFAULT 0, create_user BIGINT, update_user BIGINT,
                    create_time TIMESTAMP, update_time TIMESTAMP
                )
                """);
        var configuration = new MybatisConfiguration();
        configuration.setLocalCacheScope(LocalCacheScope.STATEMENT);
        configuration.addMapper(ISystemConfigMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(configuration);
        var locks = mock(DistributedLockExecutor.class);
        when(locks.tryRun(anyString(), any())).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return true;
        });
        var crypto = new NotificationCryptoService("synthetic-test-master-key");
        var json = JsonConfig.apiMapper();
        var defaults = new IntegrationConfigProperties();
        try (var writerSession = factory.getObject().openSession(true);
                var readerSession = factory.getObject().openSession(true)) {
            var writer = new IntegrationSystemConfigService(
                    writerSession.getMapper(ISystemConfigMapper.class), crypto, json, locks, defaults);
            var reader = new IntegrationSystemConfigService(
                    readerSession.getMapper(ISystemConfigMapper.class), crypto, json, locks, defaults);
            assertEquals("https://api.devil.ai", reader.mbti().baseUrl());
            writer.save(
                    IntegrationSystemConfigService.MBTI_KEY,
                    "{\"apiKey\":\"synthetic-secret\",\"baseUrl\":\"https://api.example.com\"}",
                    7L);
            assertEquals("https://api.example.com", reader.mbti().baseUrl());
            assertEquals("synthetic-secret", reader.mbti().apiKey());
            String stored = jdbc.queryForObject(
                    "SELECT config_value FROM sys_config WHERE config_key = ?",
                    String.class,
                    IntegrationSystemConfigService.MBTI_KEY);
            assertFalse(stored.contains("synthetic-secret"));
            assertTrue(stored.contains("apiKeyCiphertext"));
            writer.save(IntegrationSystemConfigService.MBTI_KEY, "{\"clearApiKey\":true}", 8L);
            assertEquals("", reader.mbti().apiKey());
            var mapWriter = new FootprintMapConfigService(
                    writerSession.getMapper(ISystemConfigMapper.class),
                    crypto,
                    json,
                    locks,
                    new FootprintMapProperties());
            var mapReader = new FootprintMapConfigService(
                    readerSession.getMapper(ISystemConfigMapper.class),
                    crypto,
                    json,
                    locks,
                    new FootprintMapProperties());
            assertEquals(5000, mapReader.timeoutMs());
            mapWriter.save("{\"timeoutMs\":1500}", 7L);
            assertEquals(1500, mapReader.timeoutMs());
            mapWriter.save("{\"timeoutMs\":8000}", 8L);
            assertEquals(8000, mapReader.timeoutMs());
            assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM sys_config", Integer.class));
        }
    }
}
