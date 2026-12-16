package top.aiolife.record.pojo.query;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;

/** 设备分页与分类统计共用的筛选条件，各边界均可单独使用。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DeviceFilterQuery {

    /** 按名称、配置或备注搜索。 */
    private String keyword;

    @Schema(description = "购买日期下限，yyyy-MM-dd，含当天")
    private LocalDate startDate;

    @Schema(description = "购买日期上限，yyyy-MM-dd，含当天")
    private LocalDate endDate;

    @Schema(description = "最低购买价格（元），含边界")
    private BigDecimal minPrice;

    @Schema(description = "最高购买价格（元），含边界")
    private BigDecimal maxPrice;
}
