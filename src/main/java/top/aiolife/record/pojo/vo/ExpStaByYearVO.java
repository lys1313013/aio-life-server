package top.aiolife.record.pojo.vo;

import java.math.BigDecimal;
import lombok.Data;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/10/06 00:25
 */
@Data
public class ExpStaByYearVO {

    private Integer year;

    private Integer month;

    private BigDecimal bookkeepingAmount;

    private Long typeId;

    private String typeName;
}
