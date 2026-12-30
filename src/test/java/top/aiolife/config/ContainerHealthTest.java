package top.aiolife.config;

import jakarta.mail.MessagingException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** 使用实际管理端口和邮件健康检查，隔离 SMTP、数据库和 Redis。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = ContainerHealthTest.App.class)
class ContainerHealthTest {
    @Configuration(proxyBeanMethods = false)
    @Import(MailHealthConfig.class)
    @EnableAutoConfiguration(
            exclude = {DataSourceAutoConfiguration.class, DataSourceTransactionManagerAutoConfiguration.class})
    static class App {
        volatile Health database = Health.up().build();
        volatile Health cache = Health.up().build();

        @Bean
        HealthIndicator dbHealthIndicator() {
            return () -> database;
        }

        @Bean
        HealthIndicator redisHealthIndicator() {
            return () -> cache;
        }
    }

    @LocalManagementPort
    int port;

    @MockitoBean
    JavaMailSenderImpl mailSender;

    @Autowired
    App app;

    private static void assertStatus(int port, String path, int expected) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + "/actuator/health" + path);
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(3)).build();
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(expected, response.statusCode());
            assertFalse(response.body().contains("\"components\""));
        }
    }

    @Test
    void 容器探针跳过邮件但完整健康检查仍报告故障() throws Exception {
        doThrow(new MessagingException("测试邮件服务不可用")).when(mailSender).testConnection();
        assertStatus(port, "/container", 200);
        verify(mailSender, never()).testConnection();
        assertStatus(port, "", 503);
        verify(mailSender).testConnection();
        assertStatus(port, "/smtp", 503);
        verify(mailSender, times(2)).testConnection();
    }

    @Test
    void 数据库或缓存不可用时容器探针仍失败() throws Exception {
        try {
            app.database = Health.down().build();
            assertStatus(port, "/container", 503);
            app.database = Health.up().build();
            app.cache = Health.down().build();
            assertStatus(port, "/container", 503);
            assertStatus(port, "/smtp", 200);
        } finally {
            app.database = Health.up().build();
            app.cache = Health.up().build();
        }
    }

    @Nested
    @TestPropertySource(properties = "management.health.mail.enabled=false")
    class MailDisabled {
        @LocalManagementPort
        int managementPort;

        @Test
        void 关闭邮件检查时容器仍可启动且不注册邮件分组() throws Exception {
            assertStatus(managementPort, "/container", 200);
            assertStatus(managementPort, "/smtp", 404);
        }
    }
}
