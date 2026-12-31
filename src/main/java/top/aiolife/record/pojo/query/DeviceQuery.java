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

    /** 按设备状态码精确筛选列表，分类统计保留所有状态。 */
    private String status;

    /** 按设备名称搜索。 */
    private String name;

    /** 固定到首页的设备优先，组内排序仅影响分页列表，不影响统计。 */
    private DeviceSort sort;
}
