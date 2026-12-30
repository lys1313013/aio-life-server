package top.aiolife.core;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.core.pojo.entity.IdentityEntity;
import top.aiolife.core.query.CommonQuery;

/** 将旧持久化测试数据转换为接口请求；系统字段不进入请求模型。 */
public final class ApiRequestFixtures {
    private static final JsonMapper MAPPER = JsonMapper.builderWithJackson2Defaults()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    // 旧实体夹具仅赋值的字段代表请求输入。用 Map 或 JSON 构造的显式 null 则必须保留。
    private static final JsonMapper ENTITY_MAPPER = MAPPER.rebuild()
            .changeDefaultPropertyInclusion(inclusion -> inclusion
                    .withValueInclusion(JsonInclude.Include.NON_NULL)
                    .withContentInclusion(JsonInclude.Include.NON_NULL))
            .build();

    private ApiRequestFixtures() {}

    public static <T> T request(Object source, Class<T> type) {
        return (source instanceof IdentityEntity ? ENTITY_MAPPER : MAPPER).convertValue(source, type);
    }

    public static <T> List<T> requests(List<?> source, Class<T> type) {
        return source.stream().map(value -> request(value, type)).toList();
    }

    public static <T> CommonQuery<T> query(CommonQuery<?> source, Class<T> type) {
        return source.map(value -> request(value, type));
    }
}
