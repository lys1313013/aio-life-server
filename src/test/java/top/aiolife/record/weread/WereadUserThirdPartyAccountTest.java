package top.aiolife.record.weread;

import cn.dev33.satoken.stp.StpUtil;
import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.core.web.CurrentUserIdArgumentResolver;
import top.aiolife.record.api.UserThirdPartyAccountController;
import top.aiolife.record.client.ThirdPartyAccountVerificationClient;
import top.aiolife.record.mapper.UserThirdPartyAccountMapper;
import top.aiolife.record.notification.NotificationCryptoService;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.req.UserThirdPartyAccountUpdateReq;
import top.aiolife.record.pojo.req.UserThirdPartyAccountVerifyReq;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.record.service.IWereadService;
import top.aiolife.record.service.impl.UserThirdPartyAccountServiceImpl;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WereadUserThirdPartyAccountTest {

    private UserThirdPartyAccountServiceImpl service;
    private UserThirdPartyAccountMapper mapper;
    private IWereadService weread;
    private ThirdPartyAccountVerificationClient verificationClient;
    private NotificationCryptoService crypto;

    @BeforeEach
    void setup() {
        mapper = mock(UserThirdPartyAccountMapper.class);
        weread = mock(IWereadService.class);
        verificationClient = mock(ThirdPartyAccountVerificationClient.class);
        crypto = new NotificationCryptoService("synthetic-test-master-key");
        service = new UserThirdPartyAccountServiceImpl(weread, mock(RedisUtil.class), verificationClient, crypto);
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
    }

    private UserThirdPartyAccountEntity binding() {
        var item = new UserThirdPartyAccountEntity();
        item.setId(11L);
        item.setUserId(42L);
        item.setEnabled(true);
        item.setPlatform("weread");
        item.setAccessToken("wrk-test");
        return item;
    }

    @Test
    void list_仅返回绑定信息且不解密平台凭证() throws Exception {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), UserThirdPartyAccountEntity.class);
        var wereadBinding = binding();
        wereadBinding.setAccessTokenCiphertext("unreadable-fixture-ciphertext");
        var githubBinding = binding();
        githubBinding.setId(12L);
        githubBinding.setPlatform("github");
        githubBinding.setPlatformUsername("fixture-user");
        githubBinding.setAccessToken("fixture-github-credential");
        githubBinding.setAccessTokenCiphertext("unreadable-fixture-ciphertext");
        when(mapper.selectList(any())).thenReturn(List.of(githubBinding, wereadBinding));

        var mvc = MockMvcBuilders.standaloneSetup(new UserThirdPartyAccountController(service))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .build();
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("42");
            mvc.perform(get("/userbinds/list"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data[0].platformUsername").value("fixture-user"))
                    .andExpect(jsonPath("$.data[1].enabled").value(true))
                    .andExpect(jsonPath("$.data[1].platform").value("weread"))
                    .andExpect(jsonPath("$.data[*].accessToken").doesNotExist())
                    .andExpect(jsonPath("$.data[*].accessTokenCiphertext").doesNotExist());
        }
    }

    @Test
    void 停用通过本人绑定ID提交且必须显式指定状态() throws Exception {
        var accounts = mock(IUserThirdPartyAccountService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new UserThirdPartyAccountController(accounts))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .build();
        when(accounts.setEnabledForUser(42L, Long.MAX_VALUE, false)).thenReturn(true);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("42");
            String path = "/userbinds/" + Long.MAX_VALUE + "/enabled";
            mvc.perform(put(path).contentType("application/json").content("{\"enabled\":false}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").value(true));
            mvc.perform(put(path).contentType("application/json").content("{}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/userbinds/list").param("includeDisabled", "true"))
                    .andExpect(status().isOk());
            verify(accounts).listForUser(42L, true);
            verify(accounts).setEnabledForUser(42L, Long.MAX_VALUE, false);
            verifyNoMoreInteractions(accounts);
        }
    }

    @Test
    void request_绑定请求日志不含Key() {
        assertFalse(JSON.toJSONString(new Object[] {binding()}).contains("wrk-test"));
        assertFalse(binding().toString().contains("wrk-test"));
    }

    @Test
    void verify_留空使用本人原密钥且新密钥仅用于本次验证() {
        var row = binding();
        row.setAccessTokenCiphertext(crypto.encrypt("user-bind", "wrk-saved", "user_bind:42"));
        when(mapper.selectById(11L)).thenReturn(row);
        var request = new UserThirdPartyAccountVerifyReq();
        request.setId(11L);
        request.setPlatform("weread");
        assertNull(service.verifyForUser(42L, request).accountName());
        verify(verificationClient).verify("weread", null, "wrk-saved");

        request.setAccessToken(" wrk-replacement ");
        service.verifyForUser(42L, request);
        verify(verificationClient).verify("weread", null, "wrk-replacement");
        verify(mapper, times(2)).selectById(11L);
        verifyNoMoreInteractions(mapper);
        verifyNoInteractions(weread);
    }

    @Test
    void verify_拒绝跨用户借用凭证且切换平台不用原凭证() {
        var row = binding();
        row.setAccessTokenCiphertext(crypto.encrypt("user-bind", "wrk-saved", "user_bind:42"));
        when(mapper.selectById(11L)).thenReturn(row);
        var request = new UserThirdPartyAccountVerifyReq();
        request.setId(11L);
        request.setPlatform("github");
        request.setPlatformUsername(" demo-user ");
        assertThrows(IllegalArgumentException.class, () -> service.verifyForUser(43L, request));
        verifyNoInteractions(verificationClient);

        service.verifyForUser(42L, request);
        verify(verificationClient).verify("github", "demo-user", null);
    }

    @Test
    void add_绑定入口复用微信读书连接服务() {
        service.createForUser(42L, binding());
        verify(weread).connect(42L, "wrk-test");
        verify(mapper, never()).insert(any(UserThirdPartyAccountEntity.class));
    }

    @Test
    void update_留空保留原Key且不回写元数据() {
        when(mapper.selectById(11L)).thenReturn(binding());
        var request = binding();
        request.setAccessToken("");
        request.setMetaFields("{}");
        service.updateForUser(42L, request, new UserThirdPartyAccountUpdateReq());
        verifyNoInteractions(weread);
        verify(mapper, never()).updateById(any(UserThirdPartyAccountEntity.class));
    }

    @Test
    void update_更换Key复用验证和保存流程() {
        when(mapper.selectById(11L)).thenReturn(binding());
        service.updateForUser(42L, binding(), new UserThirdPartyAccountUpdateReq());
        verify(weread).connect(42L, "wrk-test");
        verify(mapper, never()).updateById(any(UserThirdPartyAccountEntity.class));
    }

    @Test
    void update_不可通过改平台绕过验证() {
        when(mapper.selectById(11L)).thenReturn(binding());
        var request = binding();
        request.setPlatform("github");
        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateForUser(42L, request, new UserThirdPartyAccountUpdateReq()));
        verifyNoInteractions(weread);
        verify(mapper, never()).updateById(any(UserThirdPartyAccountEntity.class));
    }

    @Test
    void delete_绑定入口复用断开连接且验证归属() {
        when(mapper.selectById(11L)).thenReturn(binding());
        assertThrows(IllegalArgumentException.class, () -> service.deleteForUser(43L, 11L));
        verifyNoInteractions(weread);

        service.deleteForUser(42L, 11L);
        verify(weread).disconnect(42L);
        verify(mapper, never()).deleteById(11L);
    }

    @Test
    void add_平台大小写不能绕过验证() {
        var request = binding();
        request.setPlatform("WeRead");
        service.createForUser(42L, request);
        verify(weread).connect(42L, "wrk-test");
        verify(mapper, never()).insert(any(UserThirdPartyAccountEntity.class));
    }

    @Test
    void 修改绑定不允许显式删除必需的Key() {
        var request = new UserThirdPartyAccountUpdateReq();
        request.setAccessToken(null);
        when(mapper.selectById(11L)).thenReturn(binding());
        assertThrows(IllegalArgumentException.class, () -> service.updateForUser(42L, binding(), request));
        verifyNoInteractions(weread);
    }
}
