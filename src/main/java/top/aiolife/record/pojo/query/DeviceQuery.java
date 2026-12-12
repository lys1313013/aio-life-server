package top.aiolife.record.pojo.query;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/** DeviceQuery：仅包含接口支持筛选的字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DeviceQuery {

    /**
     * 设备类型
     */
    private String type;

    /** 按设备名称搜索。 */
    private String name;

    /** 按名称、配置或备注搜索。 */
    private String keyword;
}
