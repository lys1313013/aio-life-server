package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.exc.InvalidNullException;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.mybatis.NumericBooleanTypeHandler;
import top.aiolife.record.mapper.IPasswordVaultMapper;
import top.aiolife.record.mapper.PasswordVaultKeyMapper;
import top.aiolife.record.pojo.req.PasswordVaultUpdateReq;
import top.aiolife.record.pojo.req.VaultKeyReq;
import top.aiolife.record.service.VaultArchiveService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordVaultUpdateTest {
    private VaultArchiveService archives;
    private JdbcTemplate jdbc;
    private PasswordVaultServiceImpl service;

    @org.junit.jupiter.api.BeforeEach
    void setup() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:vault_" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE sys_user(id BIGINT PRIMARY KEY, is_deleted SMALLINT DEFAULT 0)");
        jdbc.execute("INSERT INTO sys_user(id) VALUES(42),(43)");
        jdbc.execute("CREATE TABLE password_vault_key(user_id BIGINT PRIMARY KEY, wrapped_key VARCHAR(188))");
        jdbc.execute("""
                CREATE TABLE password_vault(id BIGINT PRIMARY KEY, user_id BIGINT, title VARCHAR(100),
                    create_user BIGINT, create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    username VARCHAR, website VARCHAR, category VARCHAR, salt VARCHAR, password VARCHAR,
                    remark VARCHAR(255), favorite SMALLINT, is_deleted SMALLINT DEFAULT 0,
                    update_user BIGINT, update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP)
                """);
        jdbc.update("INSERT INTO password_vault(id,user_id,title,salt,password,remark,favorite) VALUES(1,42,'title',?,?,?,1)",
                "a".repeat(64), secret, note);
        var configuration = new MybatisConfiguration();
        configuration.getTypeHandlerRegistry().register(NumericBooleanTypeHandler.class);
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(PasswordVaultKeyMapper.class);
        configuration.addMapper(IPasswordVaultMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(configuration);
        var session = new SqlSessionTemplate(factory.getObject());
        archives = new VaultArchiveService(session.getMapper(IPasswordVaultMapper.class),
                session.getMapper(PasswordVaultKeyMapper.class));
        service = new PasswordVaultServiceImpl(archives);
        ReflectionTestUtils.setField(service, "baseMapper", session.getMapper(IPasswordVaultMapper.class));
    }

    @Test
    void 取消收藏保留其他字段且显式空值能清除备注() throws Exception {
        jdbc.update("INSERT INTO password_vault_key VALUES (42,?)", wrapped);
        var json = JsonConfig.apiMapper();
        var cancel = json.readValue("{\"favorite\":false}", PasswordVaultUpdateReq.class);
        service.updateForUser(42L, 1L, cancel);
        assertEquals(0, jdbc.queryForObject("SELECT favorite FROM password_vault", Integer.class));
        assertEquals(note, jdbc.queryForObject("SELECT remark FROM password_vault", String.class));
        var clear = json.readValue("{\"remark\":null}", PasswordVaultUpdateReq.class);
        assertThrows(ApiException.class, () -> service.updateForUser(43L, 1L, clear));
        service.updateForUser(42L, 1L, clear);
        assertNull(jdbc.queryForObject("SELECT remark FROM password_vault", String.class));
        assertEquals("title", jdbc.queryForObject("SELECT title FROM password_vault", String.class));
        assertThrows(InvalidNullException.class, () -> json.readValue("{\"title\":null}", PasswordVaultUpdateReq.class));
    }

    private final String wrapped = "k1." + "a".repeat(64) + "." + "b".repeat(120);
    private final String secret = "v1." + "a".repeat(58);

    private final String note = "v1." + "c".repeat(58);

    @Test
    void 初始化和改密必须匹配当前密钥封装() {
        var key = new VaultKeyReq();
        key.setWrappedKey(wrapped);
        assertNull(archives.status(43).getWrappedKey());
        assertThrows(ApiException.class, () -> archives.archive(43));
        archives.saveKey(43, key);
        assertEquals(wrapped, archives.status(43).getWrappedKey());
        assertThrows(ApiException.class, () -> archives.saveKey(43, key));
        key.setPreviousKey(wrapped);
        key.setWrappedKey(wrapped.replace('a', 'd'));
        archives.saveKey(43, key);
        assertEquals(key.getWrappedKey(), archives.status(43).getWrappedKey());
        assertThrows(ApiException.class, () -> archives.saveKey(43, key));
    }

    @Test
    void 仅剩已删除记录且没有密钥时拒绝初始化和备份() {
        jdbc.update("UPDATE password_vault SET is_deleted=1");
        var key = new VaultKeyReq();
        key.setWrappedKey(wrapped);
        assertThrows(ApiException.class, () -> archives.status(42));
        assertThrows(ApiException.class, () -> archives.saveKey(42, key));
        assertThrows(ApiException.class, () -> archives.archive(42));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM password_vault_key", Integer.class));
    }
}
