package top.aiolife.record.pojo.vo;

import java.math.BigDecimal;
import lombok.Data;

@Data
public class IncStaByYearVO {

    private Integer year;

    private Integer month;

    private BigDecimal grossAmount;

    private Long typeId;

    private String typeName;
}
