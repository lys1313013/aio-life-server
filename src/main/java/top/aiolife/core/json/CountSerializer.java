package top.aiolife.core.json;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

/** 将显式标注的计数字段输出为 JSON 数字，覆盖全局 Long 字符串配置。 */
public class CountSerializer extends ValueSerializer<Long> {

    @Override
    public void serialize(Long value, JsonGenerator generator, SerializationContext context) {
        generator.writeNumber(value);
    }
}
