package top.aiolife.record.pojo.query;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.record.enums.DeviceSort;

/** DeviceQuery：仅包含接口支持筛选的字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
@EqualsAndHashCode(callSuper = true)
public class DeviceQuery extends DeviceFilterQuery {

    /**
     * 设备类型
     */
    private String type;

    /** 按设备名称搜索。 */
    private String name;

    /** 仅对分页列表排序，统计不受影响。 */
    private DeviceSort sort;
}
