package top.aiolife.system.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.UUID;
import org.apache.ibatis.session.SqlSession;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.feedback.service.FeedbackRecipients;
import top.aiolife.system.mapper.ISystemConfigMapper;
import top.aiolife.system.pojo.req.SystemConfigUpdateReq;
import top.aiolife.system.service.impl.SystemConfigServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class ConfigUpdateFieldsTest {
    private final ObjectMapper json = JsonConfig.apiMapper();
    private SqlSession session;

    @BeforeEach
    void setup() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:config_" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE");
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(ISystemConfigMapper.class);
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
    }

    @AfterEach
    void close() {
        session.close();
    }

    @Test
    void 普通配置省略拒绝且显式空值清空() throws Exception {
        var service = new SystemConfigServiceImpl(
                session.getMapper(ISystemConfigMapper.class),
                mock(WechatSystemConfigService.class),
                mock(IntegrationSystemConfigService.class),
                mock(FootprintMapConfigService.class),
                mock(FootprintTencentConfigService.class),
                mock(FeedbackRecipients.class));
        var missing = json.readValue("{}", SystemConfigUpdateReq.class);
        assertThrows(IllegalArgumentException.class, () -> service.update("test", missing, 7L));
        assertEquals("before", service.getValueByKey("test"));
        var clear = json.readValue("{\"configValue\":null}", SystemConfigUpdateReq.class);
        assertThrows(IllegalArgumentException.class, () -> service.update(WechatSystemConfigService.KEY, clear, 7L));
        service.update("test", clear, 7L);
        assertNull(service.getValueByKey("test"));
    }
}
