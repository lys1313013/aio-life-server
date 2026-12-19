package top.aiolife.record.client;

import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** 第三方协议保留数字型 Long（如微信读书的分页游标），与业务 API 的字符串 ID 规则隔离。 */
public final class ThirdPartyJson {
    private static final JsonMapper MAPPER = JsonMapper.builderWithJackson2Defaults()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private ThirdPartyJson() {}

    public static JacksonJsonHttpMessageConverter converter() {
        return new JacksonJsonHttpMessageConverter(MAPPER);
    }
}
