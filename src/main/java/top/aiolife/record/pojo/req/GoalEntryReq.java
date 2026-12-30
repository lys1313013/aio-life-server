package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;

/** 设置一个有效日的手动总量，重复提交同一数值不累加。 */
@Data
public class GoalEntryReq {
    @NotNull
    private LocalDate date;

    @NotNull
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 2)
    private BigDecimal value;
}
