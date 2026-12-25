package top.aiolife.config;

import org.springframework.boot.health.autoconfigure.contributor.ConditionalOnEnabledHealthIndicator;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

/** 邮件探针关闭时不注册引用 mail 的分组，保留 Actuator 对其他分组成员的启动校验。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnEnabledHealthIndicator("mail")
@PropertySource("classpath:mail-health.properties")
public class MailHealthConfig {
}
