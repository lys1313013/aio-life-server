package top.aiolife.system.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.feedback.service.FeedbackRecipients;
import top.aiolife.record.notification.NotificationCryptoService;
import top.aiolife.system.mapper.ISystemConfigMapper;
import top.aiolife.system.pojo.entity.SystemConfigEntity;
import top.aiolife.system.pojo.req.SystemConfigUpdateReq;
import top.aiolife.system.service.impl.SystemConfigServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IntegrationSystemConfigServiceTest {
    private final ObjectMapper json = JsonConfig.apiMapper();
    private final ISystemConfigMapper mapper = mock(ISystemConfigMapper.class);
    private final DistributedLockExecutor locks = mock(DistributedLockExecutor.class);
    private final NotificationCryptoService crypto = new NotificationCryptoService("synthetic-test-master-key");
    private final IntegrationConfigProperties defaults = new IntegrationConfigProperties();
    private final IntegrationSystemConfigService service =
            new IntegrationSystemConfigService(mapper, crypto, json, locks, defaults);
    private final Map<String, SystemConfigEntity> rows = new HashMap<>();

    @BeforeEach
    void setup() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), "test"), SystemConfigEntity.class);
        when(mapper.selectOne(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<SystemConfigEntity> query = invocation.getArgument(0);
            query.getSqlSegment();
            return rows.get(query.getParamNameValuePairs().values().iterator().next());
        });
        when(mapper.insert(any(SystemConfigEntity.class))).thenAnswer(invocation -> {
            SystemConfigEntity row = invocation.getArgument(0);
            row.setId((long) rows.size() + 1);
            rows.put(row.getConfigKey(), row);
            return 1;
        });
        when(mapper.selectList(any())).thenAnswer(invocation -> List.copyOf(rows.values()));
        when(locks.tryRun(anyString(), any())).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return true;
        });
    }

    @Test
    void testConfig_首次保存后以数据库为准且所有管理读取脱敏() throws Exception {
        defaults.getMbti().setApiKey("environment-secret");
        defaults.getMbti().setBaseUrl("https://old.example.com");
        var registry = new SystemConfigServiceImpl(
                mapper,
                mock(WechatSystemConfigService.class),
                service,
                mock(FootprintMapConfigService.class),
                mock(FootprintTencentConfigService.class),
                mock(FeedbackRecipients.class));
        assertEquals(1, registry.list("mbti.").size());
        assertEquals("environment-secret", service.mbti().apiKey());
        SystemConfigUpdateReq update = new SystemConfigUpdateReq();
        update.setConfigValue("""
                {"baseUrl":"https://new.example.com","apiKey":"new-secret"}
                """);
        registry.update(IntegrationSystemConfigService.MBTI_KEY, update, 9L);
        var row = rows.get(IntegrationSystemConfigService.MBTI_KEY);
        assertEquals(9L, row.getCreateUser());
        assertFalse(row.getConfigValue().contains("new-secret"));
        assertFalse(json.readTree(row.getConfigValue()).has("apiKey"));
        assertEquals(
                "new-secret",
                crypto.decrypt(json.readTree(row.getConfigValue())
                        .get("apiKeyCiphertext")
                        .asString()));
        defaults.getMbti().setApiKey("changed-environment");
        defaults.getMbti().setBaseUrl("https://changed.example.com");
        var snapshot = service.mbti();
        assertEquals("new-secret", snapshot.apiKey());
        assertEquals("https://new.example.com", snapshot.baseUrl());
        for (String value : List.of(
                registry.getValueByKey(IntegrationSystemConfigService.MBTI_KEY),
                registry.getByKey(IntegrationSystemConfigService.MBTI_KEY).getConfigValue(),
                registry.list("mbti.").getFirst().getConfigValue())) {
            assertFalse(value.contains("secret"));
            assertFalse(value.contains("Ciphertext"));
            assertTrue(json.readTree(value).get("apiKeyConfigured").asBoolean());
        }
    }

    @Test
    void testSecret_替换留空和明确清除立即生效且不回退环境变量() {
        for (String key : IntegrationSystemConfigService.KEYS) {
            service.save(key, "{\"apiKey\":\"first-secret\"}", 9L);
            service.save(key, "{\"apiKey\":\"\"}", 10L);
            assertEquals("first-secret", service.mbti().apiKey());
            service.save(key, "{\"apiKey\":\"replacement-secret\"}", 10L);
            assertEquals("replacement-secret", service.mbti().apiKey());
            service.save(key, "{\"clearApiKey\":true}", 10L);
            assertEquals("", service.mbti().apiKey());
            assertEquals(10L, rows.get(key).getUpdateUser());
            assertFalse(rows.get(key).getConfigValue().contains("clearApiKey"));
            assertFalse(rows.get(key).getConfigValue().contains("Ciphertext"));
        }
    }

    @Test
    void testSave_拒绝非法参数与密文注入() {
        for (String input : List.of(
                "null",
                "[]",
                "not-json",
                "{\"apiKeyCiphertext\":null}",
                "{\"apiKey\":\"a b\"}",
                "{\"apiKey\":\"secret\",\"clearApiKey\":true}")) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.save(IntegrationSystemConfigService.MBTI_KEY, input, 9L),
                    input);
        }
        for (String url : List.of(
                "http://example.com",
                "https://user:pass@example.com",
                "https://example.com?a=b",
                "https://example.com/#x",
                "file:///tmp/key")) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.save(IntegrationSystemConfigService.MBTI_KEY, "{\"baseUrl\":\"" + url + "\"}", 9L));
        }
        verify(mapper, never()).insert(any(SystemConfigEntity.class));
    }

    @Test
    void testSave_更换地址需确认密钥且锁失败保留配置() {
        service.save(IntegrationSystemConfigService.MBTI_KEY, "{\"apiKey\":\"old-secret\"}", 9L);
        assertThrows(
                IllegalArgumentException.class,
                () -> service.save(
                        IntegrationSystemConfigService.MBTI_KEY, "{\"baseUrl\":\"https://new.example.com\"}", 9L));
        assertEquals("https://api.devil.ai", service.mbti().baseUrl());
        service.save(
                IntegrationSystemConfigService.MBTI_KEY,
                "{\"baseUrl\":\"https://new.example.com/\",\"apiKey\":\"new-secret\"}",
                9L);
        assertEquals("https://new.example.com", service.mbti().baseUrl());
        assertEquals("new-secret", service.mbti().apiKey());
        doReturn(false).when(locks).tryRun(anyString(), any());
        assertThrows(
                IllegalStateException.class,
                () -> service.save(IntegrationSystemConfigService.MBTI_KEY, "{\"clearApiKey\":true}", 9L));
        assertEquals("new-secret", service.mbti().apiKey());
    }

    @Test
    void testSave_缺少加密主密钥拒绝写入() {
        var invalid =
                new IntegrationSystemConfigService(mapper, new NotificationCryptoService(""), json, locks, defaults);
        assertThrows(
                IllegalStateException.class,
                () -> invalid.save(IntegrationSystemConfigService.MBTI_KEY, "{\"apiKey\":\"secret\"}", 9L));
        verify(mapper, never()).insert(any(SystemConfigEntity.class));
    }
}
