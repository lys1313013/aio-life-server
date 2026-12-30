package top.aiolife.record.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.core.exception.ApiException;
import top.aiolife.record.mapper.IPasswordVaultMapper;
import top.aiolife.record.pojo.entity.PasswordVaultEntity;
import top.aiolife.record.pojo.req.PasswordVaultCreateReq;
import top.aiolife.record.pojo.req.VaultKeyReq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * PasswordVaultController 集成测试
 * 用于验证 SQL 脚本执行是否正确
 *
 * @author Lys
 * @date 2026/05/23
 */
class PasswordVaultControllerIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private PasswordVaultController passwordVaultController;

    @Autowired
    private IPasswordVaultMapper passwordVaultMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void 修改主密码只更新密钥封装_已有密文不变且旧封装不能重复提交() {
        String owner = "9007199254740993";
        jdbc.update(
                "INSERT INTO sys_user(id,username,nickname) VALUES (?, 'vault-fixture', '模拟')", Long.parseLong(owner));
        assertNull(assertSuccessWithData(passwordVaultController.key(owner)).getWrappedKey());
        var key = new VaultKeyReq();
        key.setWrappedKey("k1." + "a".repeat(64) + "." + "b".repeat(120));
        assertSuccess(passwordVaultController.saveKey(owner, key));

        var input = new PasswordVaultCreateReq();
        input.setTitle("模拟记录");
        input.setSalt("c".repeat(64));
        input.setPassword("v1." + "d".repeat(58));
        input.setRemark("v1." + "e".repeat(56));
        assertSuccess(passwordVaultController.save(owner, input));
        assertSuccess(passwordVaultController.save(owner, input));
        assertEquals(
                1, assertSuccessWithData(passwordVaultController.list(owner)).size());
        input.setTitle("同标识不同内容");
        assertThrows(ApiException.class, () -> passwordVaultController.save(owner, input));
        input.setTitle("模拟记录");
        var before = assertSuccessWithData(passwordVaultController.list(owner)).getFirst();

        key.setPreviousKey(key.getWrappedKey());
        key.setWrappedKey("k1." + "f".repeat(64) + "." + "1".repeat(120));
        assertSuccess(passwordVaultController.saveKey(owner, key));
        assertThrows(ApiException.class, () -> passwordVaultController.saveKey(owner, key));
        var current = assertSuccessWithData(passwordVaultController.key(owner));
        assertEquals(owner, current.getOwnerId());
        assertEquals(key.getWrappedKey(), current.getWrappedKey());
        assertEquals(
                before,
                assertSuccessWithData(passwordVaultController.list(owner)).getFirst());
        assertSuccess(passwordVaultController.delete(owner, before.getId().toString()));
        assertThrows(ApiException.class, () -> passwordVaultController.save(owner, input));
        assertEquals(
                0, assertSuccessWithData(passwordVaultController.list(owner)).size());
    }

    @Test
    void testList_查询密码列表() {
        Long passwordId = System.currentTimeMillis() % 1000000 + 900000L;
        passwordVaultMapper.insert(createPassword(passwordId));

        var response = passwordVaultController.list(String.valueOf(TEST_USER_ID));
        assertSuccess(response);
        assertNotNull(response.getData());
    }

    @Test
    void testCategories_获取分类列表() {
        var response = passwordVaultController.categories(String.valueOf(TEST_USER_ID));
        assertSuccess(response);
        assertNotNull(response.getData());
    }

    private PasswordVaultEntity createPassword(Long passwordId) {
        PasswordVaultEntity entity = new PasswordVaultEntity();
        entity.setId(passwordId);
        entity.setUserId(TEST_USER_ID);
        entity.setTitle("测试密码");
        entity.setUsername("test@example.com");
        entity.setCategory("测试");
        entity.setSalt("a".repeat(64));
        entity.setPassword("v1." + "b".repeat(58));
        entity.fillCreateCommonField(TEST_USER_ID);
        return entity;
    }
}
