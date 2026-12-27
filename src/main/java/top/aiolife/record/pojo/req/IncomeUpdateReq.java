package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Digits;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;

/** IncomeUpdateReq：仅包含接口允许写入的字段。 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class IncomeUpdateReq extends UpdateFields {

    /**
     * 收入金额，未减税额
     */
    @JsonSetter(nulls = Nulls.FAIL)
    @Digits(integer = 8, fraction = 2, message = "收入金额最多8位整数、两位小数")
    private BigDecimal grossAmount;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @JsonSetter(nulls = Nulls.FAIL)
    private LocalDate incomeDate;

    private String remark;

    /**
     * 收入类型ID
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Long incomeTypeId;

    /**
     * 收入税额；NULL表示未记录，0表示零税额
     */
    @Digits(integer = 8, fraction = 2, message = "税额最多8位整数、两位小数")
    private BigDecimal taxAmount;

    public void setRemark(String remark) {
        this.remark = provided("remark", remark);
    }

    public void setTaxAmount(BigDecimal taxAmount) {
        this.taxAmount = provided("taxAmount", taxAmount);
    }
}
