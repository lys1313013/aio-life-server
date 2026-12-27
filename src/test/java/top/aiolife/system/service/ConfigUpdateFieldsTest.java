package top.aiolife.system.service;

import top.aiolife.feedback.service.FeedbackRecipients;
import top.aiolife.config.JsonConfig;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.session.SqlSession;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.record.mapper.NotificationChannelConfigMapper;
import top.aiolife.record.mapper.NotificationDeliveryMapper;
import top.aiolife.record.mapper.NotificationPreferenceMapper;
import top.aiolife.record.notification.FeishuAppClient;
import top.aiolife.record.notification.NotificationCryptoService;
import top.aiolife.record.pojo.req.FeishuChannelSaveReq;
import top.aiolife.record.service.impl.FeishuNotificationServiceImpl;
import top.aiolife.system.mapper.ISystemConfigMapper;
import top.aiolife.system.pojo.req.SystemConfigUpdateReq;
import top.aiolife.system.service.impl.SystemConfigServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConfigUpdateFieldsTest {
    private final ObjectMapper json = JsonConfig.apiMapper();
    private SqlSession session;

    @BeforeEach void setup() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:config_" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE");
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(ISystemConfigMapper.class);
        config.addMapper(NotificationChannelConfigMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(config);
        session = factory.getObject().openSession(true);
        session.getConnection();
        var jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                CREATE TABLE sys_config (
                    id BIGINT PRIMARY KEY, config_key VARCHAR(128), config_value TEXT, config_type VARCHAR(32),
                    description TEXT, is_deleted INT DEFAULT 0, create_user BIGINT, update_user BIGINT,
                    create_time TIMESTAMP, update_time TIMESTAMP)
                """);
        jdbc.execute("INSERT INTO sys_config(id,config_key,config_value) VALUES(1,'test','before')");
        jdbc.execute("""
                CREATE TABLE notification_channel_config (
                    id BIGINT PRIMARY KEY, user_id BIGINT, channel VARCHAR(32), is_enabled INT,
                    app_id VARCHAR(128), app_secret_ciphertext TEXT, receiver_open_id VARCHAR(128), receiver_name TEXT,
                    is_deleted INT DEFAULT 0, create_user BIGINT, update_user BIGINT,
                    create_time TIMESTAMP, update_time TIMESTAMP)
                """);
        jdbc.execute("""
                INSERT INTO notification_channel_config
                (id,user_id,channel,is_enabled,app_id,app_secret_ciphertext,receiver_open_id,receiver_name)
                VALUES (1,7,'FEISHU',1,'fixture','mock','ou_original','原接收人')
                """);
    }

    @AfterEach void close() {
        session.close();
    }

    @Test void 普通配置省略拒绝且显式空值清空() throws Exception {
        var service = new SystemConfigServiceImpl(session.getMapper(ISystemConfigMapper.class),
                mock(WechatSystemConfigService.class), mock(IntegrationSystemConfigService.class),
                mock(FootprintMapConfigService.class), mock(FootprintTencentConfigService.class),
                mock(FeedbackRecipients.class));
        var missing = json.readValue("{}", SystemConfigUpdateReq.class);
        assertThrows(IllegalArgumentException.class, () -> service.update("test", missing, 7L));
        assertEquals("before", service.getValueByKey("test"));
        var clear = json.readValue("{\"configValue\":null}", SystemConfigUpdateReq.class);
        assertThrows(IllegalArgumentException.class, () -> service.update(WechatSystemConfigService.KEY, clear, 7L));
        service.update("test", clear, 7L);
        assertNull(service.getValueByKey("test"));
    }

    @Test void 飞书保留缺省字段并允许禁用换绑与清空接收人() throws Exception {
        var crypto = mock(NotificationCryptoService.class);
        when(crypto.decrypt("mock")).thenReturn("fixture");
        var service = new FeishuNotificationServiceImpl(session.getMapper(NotificationChannelConfigMapper.class),
                mock(NotificationPreferenceMapper.class), mock(NotificationDeliveryMapper.class), crypto,
                mock(FeishuAppClient.class), json, mock(DistributedLockExecutor.class), mock(DataSourceTransactionManager.class),
                mock(FeedbackRecipients.class));
        var unchanged = service.saveConfig(7L, json.readValue("{\"appId\":\"fixture\"}", FeishuChannelSaveReq.class));
        assertEquals(1, unchanged.getIsEnabled());
        assertEquals("原接收人", unchanged.getReceiverName());
        var switched = service.saveConfig(7L, json.readValue("""
                {"openId":"ou_new","isEnabled":0}
                """, FeishuChannelSaveReq.class));
        assertEquals(0, switched.getIsEnabled());
        assertEquals("ou_new", switched.getReceiverOpenId());
        assertNull(switched.getReceiverName());
        service.saveConfig(7L, json.readValue("{\"isEnabled\":1}", FeishuChannelSaveReq.class));
        var cleared = service.saveConfig(7L, json.readValue("{\"openId\":null}", FeishuChannelSaveReq.class));
        assertFalse(cleared.isBound());
        assertEquals(0, cleared.getIsEnabled());
        for (String key : List.of("isEnabled", "appId", "appSecret")) {
            assertThrows(DatabindException.class, () -> json.readValue("{\"" + key + "\":null}", FeishuChannelSaveReq.class));
        }
    }
}
