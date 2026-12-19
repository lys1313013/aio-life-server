package top.aiolife.record.service.impl;

import top.aiolife.config.JsonConfig;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import tools.jackson.databind.exc.InvalidNullException;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.mybatis.NumericBooleanTypeHandler;
import top.aiolife.record.mapper.IPasswordVaultMapper;
import top.aiolife.record.pojo.req.PasswordVaultUpdateReq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordVaultUpdateTest {
    @Test
    void 取消收藏保留其他字段且显式空值能清除备注() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:vault_" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        var jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                CREATE TABLE password_vault(id BIGINT PRIMARY KEY, user_id BIGINT, title VARCHAR(100),
                    remark VARCHAR(255), favorite SMALLINT, is_deleted SMALLINT DEFAULT 0,
                    update_user BIGINT, update_time TIMESTAMP)
                """);
        jdbc.update("INSERT INTO password_vault(id,user_id,title,remark,favorite) VALUES (1,42,'title','original',1)");
        var configuration = new MybatisConfiguration();
        configuration.getTypeHandlerRegistry().register(NumericBooleanTypeHandler.class);
        configuration.addMapper(IPasswordVaultMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(configuration);
        var service = new PasswordVaultServiceImpl();
        var session = new SqlSessionTemplate(factory.getObject());
        ReflectionTestUtils.setField(service, "baseMapper", session.getMapper(IPasswordVaultMapper.class));
        var json = JsonConfig.apiMapper();
        var cancel = json.readValue("{\"favorite\":false}", PasswordVaultUpdateReq.class);
        service.updateForUser(42L, 1L, cancel);
        assertEquals(0, jdbc.queryForObject("SELECT favorite FROM password_vault", Integer.class));
        assertEquals("original", jdbc.queryForObject("SELECT remark FROM password_vault", String.class));
        var clear = json.readValue("{\"remark\":null}", PasswordVaultUpdateReq.class);
        assertThrows(ApiException.class, () -> service.updateForUser(43L, 1L, clear));
        service.updateForUser(42L, 1L, clear);
        assertNull(jdbc.queryForObject("SELECT remark FROM password_vault", String.class));
        assertEquals("title", jdbc.queryForObject("SELECT title FROM password_vault", String.class));
        assertThrows(InvalidNullException.class, () -> json.readValue("{\"title\":null}", PasswordVaultUpdateReq.class));
    }
}
