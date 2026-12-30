package top.aiolife.config;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.sso.pojo.vo.BrowserExtensionSessionVO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonConfigTest {

    @Test
    void 统一响应使用整数业务码和新字段且不改变长ID() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
                .withUserConfiguration(JsonConfig.class)
                .run(context -> {
                    ObjectMapper mapper = context.getBean(ObjectMapper.class);
                    var success = mapper.readTree(
                            mapper.writeValueAsString(ApiResponse.success(Map.of("id", 9007199254740993L))));
                    assertEquals(
                            Set.of("code", "message", "data"),
                            mapper.convertValue(success, Map.class).keySet());
                    assertTrue(success.path("code").isIntegralNumber());
                    assertEquals(0, success.path("code").intValue());
                    assertTrue(success.path("message").isNull());
                    assertEquals("9007199254740993", success.at("/data/id").stringValue());

                    var empty = mapper.readTree(mapper.writeValueAsString(ApiResponse.success()));
                    assertTrue(empty.path("data").isNull());

                    var failure = mapper.readTree(mapper.writeValueAsString(ApiResponse.error("工具不存在")));
                    assertTrue(failure.path("code").isIntegralNumber());
                    assertEquals(
                            ResponseCodeConst.COMMON_FAIL, failure.path("code").intValue());
                    assertEquals("工具不存在", failure.path("message").stringValue());
                    assertTrue(failure.path("data").isNull());

                    var lock = mapper.readTree(mapper.writeValueAsString(ApiResponse.error(
                            ResponseCodeConst.SECONDARY_LOCK_REQUIRED, "需要二级密码验证", Map.of("menuPath", "/finance"))));
                    assertEquals(2001, lock.path("code").intValue());
                    assertEquals("/finance", lock.at("/data/menuPath").stringValue());
                });
    }

    @Test
    void jackson自动配置_保留大整数ID和日期响应契约() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
                .withUserConfiguration(JsonConfig.class)
                .withPropertyValues("spring.jackson.date-format=yyyy-MM-dd HH:mm:ss")
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    ObjectMapper mapper = context.getBean(ObjectMapper.class);
                    var payload = new Payload(
                            9007199254740993L,
                            9007199254740995L,
                            LocalDate.of(2026, 9, 22),
                            LocalDateTime.of(2026, 9, 22, 10, 30));
                    var json = mapper.readTree(mapper.writeValueAsString(payload));

                    assertTrue(json.get("id").isString());
                    assertEquals("9007199254740993", json.get("id").stringValue());
                    assertTrue(json.get("parentId").isString());
                    assertEquals("9007199254740995", json.get("parentId").stringValue());
                    assertEquals("2026-09-22", json.get("date").stringValue());
                    assertEquals("2026-09-22T10:30:00", json.get("createTime").stringValue());
                    assertEquals(payload, mapper.treeToValue(json, Payload.class));
                });
    }

    @Test
    void 业务枚举使用名称且金额精度和日期格式保持不变() {
        var mapper = JsonConfig.apiMapper();
        var value = new ContractSample(
                Status.ACTIVE, new BigDecimal("9007199254740993.200"), LocalDateTime.of(2026, 9, 22, 10, 30));
        var json = """
                {"status":"ACTIVE","amount":9007199254740993.200,"time":"2026-09-22 10:30:00"}""";
        assertEquals(json, mapper.writeValueAsString(value));
        assertEquals(value, mapper.readValue(json, ContractSample.class));
    }

    @Test
    void 不可变对象按构造参数名绑定且保持长ID类型() {
        var mapper = JsonConfig.apiMapper();
        var session = mapper.readValue("""
                {"userId":"9007199254740993","displayName":"A","accessToken":"a","refreshToken":"b","expiresIn":60}
                """, BrowserExtensionSessionVO.class);
        assertEquals(9007199254740993L, session.getUserId());
        assertEquals(60, session.getExpiresIn());
        assertEquals(
                "9007199254740993", mapper.valueToTree(session).get("userId").stringValue());
    }

    private enum Status {
        ACTIVE;

        @Override
        public String toString() {
            return "active";
        }
    }

    private record ContractSample(
            Status status,
            BigDecimal amount,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime time) {}

    private record Payload(Long id, long parentId, LocalDate date, LocalDateTime createTime) {}
}
