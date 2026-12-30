package top.aiolife.record.mcp.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.OptBoolean;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import lombok.Data;
import org.hibernate.validator.constraints.CodePointLength;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;
import top.aiolife.mcp.annotation.McpDescription;

/** MCP 时迹部分更新请求。 */
@Data
public class TimeRecordUpdateMcpReq {

    @McpDescription("必填，时迹 ID 字符串，通过 time_record_queryByDateRange 获取")
    @NotBlank
    @Pattern(regexp = "^[1-9][0-9]*$")
    private String id;

    @McpDescription("分类 ID 字符串，通过 time_tracker_category_list 获取")
    @Pattern(regexp = "^[1-9][0-9]*$")
    @JsonSetter(nulls = Nulls.FAIL)
    private String categoryId;

    @McpDescription("新日期，格式 yyyy-MM-dd。已有运动明细随日期迁移")
    @JsonFormat(pattern = "uuuu-MM-dd", lenient = OptBoolean.FALSE)
    @JsonSetter(nulls = Nulls.FAIL)
    private LocalDate date;

    @McpDescription("开始分钟（0–1439，包含该分钟）。省略则使用原开始分钟")
    @JsonDeserialize(using = MinuteDeserializer.class)
    @Min(0)
    @Max(1439)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer startMinute;

    @McpDescription("结束分钟（0–1439，包含该分钟）。省略则使用原结束分钟，合并后不得早于开始分钟")
    @JsonDeserialize(using = MinuteDeserializer.class)
    @Min(0)
    @Max(1439)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer endMinute;

    @McpDescription("标题，最多 100 字符。空字符串清空标题")
    @CodePointLength(max = 100)
    @JsonSetter(nulls = Nulls.FAIL)
    private String title;

    @McpDescription("描述。空字符串清空描述")
    @JsonSetter(nulls = Nulls.FAIL)
    private String description;

    static class MinuteDeserializer extends ValueDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Integer.class, "分钟必须使用 JSON 整数");
            }
            return parser.getIntValue();
        }
    }
}
