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
import top.aiolife.record.service.VaultKeyService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordVaultUpdateTest {
    private VaultKeyService vaultKeys;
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
        jdbc.update(
                "INSERT INTO password_vault(id,user_id,title,salt,password,remark,favorite) VALUES(1,42,'title',?,?,?,1)",
                "a".repeat(64),
                secret,
                note);
        var configuration = new MybatisConfiguration();
        configuration.getTypeHandlerRegistry().register(NumericBooleanTypeHandler.class);
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(PasswordVaultKeyMapper.class);
        configuration.addMapper(IPasswordVaultMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(configuration);
        var session = new SqlSessionTemplate(factory.getObject());
        vaultKeys = new VaultKeyService(
                session.getMapper(IPasswordVaultMapper.class), session.getMapper(PasswordVaultKeyMapper.class));
        service = new PasswordVaultServiceImpl(vaultKeys);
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
        assertThrows(ApiException.class, () -> service.updateForUser(42L, 1L, clear));
        clear.setSalt(salt);
        clear.setPreviousRemark(note);
        assertThrows(ApiException.class, () -> service.updateForUser(43L, 1L, clear));
        service.updateForUser(42L, 1L, clear);
        assertNull(jdbc.queryForObject("SELECT remark FROM password_vault", String.class));
        assertEquals("title", jdbc.queryForObject("SELECT title FROM password_vault", String.class));
        assertThrows(
                InvalidNullException.class, () -> json.readValue("{\"title\":null}", PasswordVaultUpdateReq.class));
    }

    private final String wrapped = "k1." + "a".repeat(64) + "." + "b".repeat(120);
    private final String secret = "v1." + "a".repeat(58);
    private final String salt = "a".repeat(64);

    private final String note = "v1." + "c".repeat(58);

    @Test
    void 修改密码后旧表单可改标题或备注但不能覆盖新密码() {
        jdbc.update("INSERT INTO password_vault_key VALUES (42,?)", wrapped);
        var changed = new PasswordVaultUpdateReq();
        changed.setSalt(salt);
        changed.setPassword("v1." + "d".repeat(58));
        assertThrows(ApiException.class, () -> service.updateForUser(42, 1, changed));
        changed.setPreviousPassword(secret);
        changed.setTitle("首次修改");
        service.updateForUser(42, 1, changed);
        service.updateForUser(42, 1, changed);
        assertEquals(note, service.getOwned(42, 1).getRemark());

        var metadata = new PasswordVaultUpdateReq();
        metadata.setTitle("仅改标题");
        service.updateForUser(42, 1, metadata);
        var editNote = new PasswordVaultUpdateReq();
        editNote.setSalt(salt);
        editNote.setPreviousRemark(note);
        editNote.setRemark("v1." + "e".repeat(58));
        service.updateForUser(42, 1, editNote);
        assertThrows(ApiException.class, () -> service.updateForUser(42, 1, changed));
        String latest = changed.getPassword();
        changed.setPassword("v1." + "b".repeat(58));
        changed.setFavorite(false);
        assertThrows(ApiException.class, () -> service.updateForUser(42, 1, changed));
        var current = service.getOwned(42, 1);
        assertEquals(latest, current.getPassword());
        assertEquals(editNote.getRemark(), current.getRemark());
        assertEquals("仅改标题", current.getTitle());
        assertEquals(true, current.getFavorite());
    }

    @Test
    void 新增备注需显式传原空值且旧清空不能删除新备注() throws Exception {
        jdbc.update("INSERT INTO password_vault_key VALUES (42,?)", wrapped);
        var clear = new PasswordVaultUpdateReq();
        clear.setSalt(salt);
        clear.setPreviousRemark(note);
        clear.setRemark(null);
        service.updateForUser(42, 1, clear);
        var insert = new PasswordVaultUpdateReq();
        insert.setSalt(salt);
        insert.setRemark("v1." + "d".repeat(58));
        assertThrows(ApiException.class, () -> service.updateForUser(42, 1, insert));
        var add = JsonConfig.apiMapper().readValue("{\"previousRemark\":null}", PasswordVaultUpdateReq.class);
        add.setSalt(salt);
        add.setRemark(secret);
        assertThrows(ApiException.class, () -> service.updateForUser(42, 1, add));
        add.setRemark(insert.getRemark());
        service.updateForUser(42, 1, add);
        assertThrows(ApiException.class, () -> service.updateForUser(42, 1, clear));
        assertEquals(insert.getRemark(), service.getOwned(42, 1).getRemark());
        assertEquals(secret, service.getOwned(42, 1).getPassword());
    }

    @Test
    void 初始化和改密必须匹配当前密钥封装() {
        var key = new VaultKeyReq();
        key.setWrappedKey(wrapped);
        assertNull(vaultKeys.status(43).getWrappedKey());
        vaultKeys.saveKey(43, key);
        assertEquals(wrapped, vaultKeys.status(43).getWrappedKey());
        assertThrows(ApiException.class, () -> vaultKeys.saveKey(43, key));
        key.setPreviousKey(wrapped);
        key.setWrappedKey(wrapped.replace('a', 'd'));
        vaultKeys.saveKey(43, key);
        assertEquals(key.getWrappedKey(), vaultKeys.status(43).getWrappedKey());
        assertThrows(ApiException.class, () -> vaultKeys.saveKey(43, key));
    }

    @Test
    void 仅剩已删除记录且没有密钥时拒绝初始化() {
        jdbc.update("UPDATE password_vault SET is_deleted=1");
        var key = new VaultKeyReq();
        key.setWrappedKey(wrapped);
        assertThrows(ApiException.class, () -> vaultKeys.status(42));
        assertThrows(ApiException.class, () -> vaultKeys.saveKey(42, key));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM password_vault_key", Integer.class));
    }
}
