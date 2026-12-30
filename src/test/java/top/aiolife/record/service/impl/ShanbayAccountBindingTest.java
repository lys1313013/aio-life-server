package top.aiolife.record.service.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.client.ThirdPartyAccountVerificationClient;
import top.aiolife.record.mapper.UserThirdPartyAccountMapper;
import top.aiolife.record.notification.NotificationCryptoService;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.req.UserThirdPartyAccountUpdateReq;
import top.aiolife.record.pojo.req.UserThirdPartyAccountVerifyReq;
import top.aiolife.record.service.IWereadService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShanbayAccountBindingTest {
    private final UserThirdPartyAccountMapper mapper = mock(UserThirdPartyAccountMapper.class);
    private final ThirdPartyAccountVerificationClient verifier = mock(ThirdPartyAccountVerificationClient.class);
    private final NotificationCryptoService crypto = new NotificationCryptoService("synthetic-test-master-key");
    private final UserThirdPartyAccountServiceImpl service =
            new UserThirdPartyAccountServiceImpl(mock(IWereadService.class), mock(RedisUtil.class), verifier, crypto);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
    }

    @Test
    void create_用授权账号替换表单用户名且只持久化密文() {
        var form = binding(null, " fixture-key ");
        when(verifier.verify("shanbay", null, "fixture-key")).thenReturn("verified-learner");
        when(mapper.insert(form)).thenReturn(1);

        assertTrue(service.createForUser(42L, form));
        assertEquals("verified-learner", form.getPlatformUsername());
        assertFalse(form.getAccessTokenCiphertext().contains("fixture-key"));
        assertEquals("fixture-key", crypto.decrypt("user-bind", form.getAccessTokenCiphertext(), "user_bind:42"));
    }

    @Test
    void update_旧绑定要求补填密钥且可原地升级() {
        var oldBinding = binding(11L, null);
        when(mapper.selectById(11L)).thenReturn(oldBinding);
        when(verifier.verify("shanbay", null, null)).thenThrow(new IllegalArgumentException("请填写扇贝 API Key"));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateForUser(42L, binding(11L, null), new UserThirdPartyAccountUpdateReq()));
        verify(mapper, never()).updateById(any(UserThirdPartyAccountEntity.class));

        var form = binding(11L, "fixture-key");
        when(verifier.verify("shanbay", null, "fixture-key")).thenReturn("verified-learner");
        when(mapper.updateById(form)).thenReturn(1);
        assertTrue(service.updateForUser(42L, form, new UserThirdPartyAccountUpdateReq()));
        assertEquals("verified-learner", form.getPlatformUsername());
        assertEquals("fixture-key", crypto.decrypt("user-bind", form.getAccessTokenCiphertext(), "user_bind:42"));
    }

    @Test
    void verify_留空使用本人已保存的密钥且不更新绑定() {
        var saved = binding(11L, null);
        saved.setAccessTokenCiphertext(crypto.encrypt("user-bind", "fixture-key", "user_bind:42"));
        when(mapper.selectById(11L)).thenReturn(saved);
        when(verifier.verify("shanbay", null, "fixture-key")).thenReturn("verified-learner");
        var request = new UserThirdPartyAccountVerifyReq();
        request.setId(11L);
        request.setPlatform("shanbay");

        assertThrows(IllegalArgumentException.class, () -> service.verifyForUser(43L, request));
        assertEquals("verified-learner", service.verifyForUser(42L, request).accountName());
        verify(mapper, never()).updateById(any(UserThirdPartyAccountEntity.class));

        var edit = binding(11L, " ");
        when(mapper.updateById(edit)).thenReturn(1);
        assertTrue(service.updateForUser(42L, edit, new UserThirdPartyAccountUpdateReq()));
        assertNull(edit.getAccessTokenCiphertext());
        assertNull(edit.getPlatformUsername());
    }

    private UserThirdPartyAccountEntity binding(Long id, String key) {
        var binding = new UserThirdPartyAccountEntity();
        binding.setId(id);
        binding.setUserId(42L);
        binding.setPlatform("shanbay");
        binding.setPlatformUsername("fixture-input-username");
        binding.setAccessToken(key);
        return binding;
    }
}
