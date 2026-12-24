package top.aiolife.record.service;

import org.junit.jupiter.api.Test;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.mybatis.NumericBooleanTypeHandler;
import top.aiolife.record.mapper.IPasswordVaultMapper;
import top.aiolife.record.mapper.PasswordVaultKeyMapper;
import top.aiolife.record.pojo.req.VaultArchiveReq;
import top.aiolife.support.AttachmentDatabaseFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VaultArchiveIntegrationTest extends AttachmentDatabaseFixture {
    @Test
    void 专用备份只恢复同账号空库且末条出错整批回滚() {
        var config = session.getConfiguration();
        config.getTypeHandlerRegistry().register(NumericBooleanTypeHandler.class);
        if (!config.hasMapper(IPasswordVaultMapper.class)) config.addMapper(IPasswordVaultMapper.class);
        if (!config.hasMapper(PasswordVaultKeyMapper.class)) config.addMapper(PasswordVaultKeyMapper.class);
        var json = JsonConfig.apiMapper();
        var service = proxy(new VaultArchiveService(mapper(IPasswordVaultMapper.class),
                mapper(PasswordVaultKeyMapper.class)));
        long owner = 9007199254740993L;
        jdbc.update("INSERT INTO sys_user(id,username,nickname) VALUES(?,?,?)", owner, "vault-fixture", "模拟");
        jdbc.update("INSERT INTO sys_user(id,username,nickname) VALUES(6,'another','其他账号')");
        jdbc.update("INSERT INTO password_vault_key(user_id,wrapped_key) VALUES (?,?)",
                owner, "k1." + "1".repeat(64) + "." + "a".repeat(120));
        jdbc.update("""
                INSERT INTO password_vault(id,user_id,title,username,salt,password,remark,favorite,category,is_deleted)
                SELECT ?::bigint+i,?, 'fixture','account',lpad(i::text,64,'0'),
                    'v1.'||lpad(i::text,24,'0')||repeat('a',34),
                    CASE WHEN i=1 THEN NULL ELSE 'v1.'||lpad((30+i)::text,24,'0')||
                         repeat('b',CASE WHEN i=2 THEN 32 ELSE 34 END) END,
                    i%2, NULL, CASE WHEN i>15 THEN 1 ELSE 0 END
                FROM generate_series(1,29) AS i
                """, owner, owner);
        var snapshot = service.archive(owner);
        assertEquals(29, snapshot.getRows().size());
        assertEquals("9007199254740994", snapshot.getRows().getFirst().getId());
        assertEquals(true, snapshot.getRows().getFirst().getFavorite());
        assertEquals(59, snapshot.getRows().get(1).getRemark().length());
        var request = json.readValue(json.writeValueAsBytes(snapshot), VaultArchiveReq.class);
        assertThrows(ApiException.class, () -> service.restore(6, request));
        assertThrows(ApiException.class, () -> service.restore(owner, request));
        jdbc.update("DELETE FROM password_vault WHERE user_id=?", owner);
        assertThrows(ApiException.class, () -> service.restore(owner, request));
        jdbc.update("DELETE FROM password_vault_key WHERE user_id=?", owner);
        var last = request.getRows().getLast();
        var password = last.getPassword();
        var remark = last.getRemark();
        last.setPassword("v1." + "a".repeat(56));
        assertThrows(ApiException.class, () -> service.restore(owner, request));
        last.setPassword(password);
        last.setRemark("v1." + "b".repeat(54));
        assertThrows(ApiException.class, () -> service.restore(owner, request));
        last.setRemark(remark);
        last.setPassword("invalid");
        assertThrows(ApiException.class, () -> service.restore(owner, request));
        last.setPassword(password);
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM password_vault WHERE user_id=?", Integer.class, owner));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM password_vault_key WHERE user_id=?", Integer.class, owner));
        service.restore(owner, request);
        assertEquals(json.writeValueAsString(snapshot), json.writeValueAsString(service.archive(owner)));
        assertEquals(15, jdbc.queryForObject(
                "SELECT count(*) FROM password_vault WHERE user_id=? AND is_deleted=0", Integer.class, owner));
        assertThrows(ApiException.class, () -> service.restore(owner, request));
    }
}
