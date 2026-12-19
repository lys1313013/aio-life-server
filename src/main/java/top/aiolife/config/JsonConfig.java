package top.aiolife.config;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.ToStringSerializer;

@Configuration(proxyBeanMethods = false)
public class JsonConfig {

    /** 先设置 API 默认值，再由 Spring Boot 应用日期格式、模块和显式配置。 */
    @Bean
    @Order(-1)
    JsonMapperBuilderCustomizer apiJsonCustomizer() {
        return JsonConfig::configure;
    }

    /** 不启动 Spring 的契约测试使用同一组业务规则。 */
    public static JsonMapper apiMapper() {
        var builder = JsonMapper.builder();
        configure(builder);
        return builder.build();
    }

    private static void configure(JsonMapper.Builder builder) {
        var numbers = new SimpleModule("aio-life-api-numbers");
        numbers.addSerializer(Long.class, ToStringSerializer.instance);
        numbers.addSerializer(Long.TYPE, ToStringSerializer.instance);
        // 保留既有枚举名、属性顺序、日期和输入容错规则。分页 total 由 CountSerializer 单独写整数。
        builder.configureForJackson2()
                // 旧版 Spring 注册了 ParameterNamesModule，保留不可变对象的构造参数绑定。
                .enable(MapperFeature.DETECT_PARAMETER_NAMES)
                .disable(MapperFeature.DEFAULT_VIEW_INCLUSION)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS, DateTimeFeature.WRITE_DURATIONS_AS_TIMESTAMPS)
                .addModule(numbers);
    }
}
