package top.aiolife.record.pojo.vo;

import java.math.BigDecimal;
import java.util.List;
import lombok.Value;

/** 已到达的有效日及其各项实绩。 */
@Value
public class GoalDayVO {
    String date;
    List<BigDecimal> values;
    boolean achieved;
}
