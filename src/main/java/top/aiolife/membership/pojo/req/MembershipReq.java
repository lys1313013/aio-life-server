package top.aiolife.membership.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;

/** 订阅局部更新。未提交的可选字段保留原值。 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
public class MembershipReq extends UpdateFields {
    @NotNull
    private Long id;

    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = "(?s).*\\S.*", message = "会员名称不能为空")
    private String name;

    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = "(?s).*\\S.*", message = "会员分类不能为空")
    private String category;

    private String provider;
    private Long providerId;
    private String icon;
    private String color;
    private LocalDate startDate;
    /** 切换为终生时清空，切回普通周期时必填。 */
    private LocalDate expiryDate;

    private BigDecimal price;

    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = "(?s).*\\S.*", message = "计费周期不能为空")
    private String billingCycle;

    @JsonSetter(nulls = Nulls.FAIL)
    private BigDecimal monthlyAmount;

    @JsonSetter(nulls = Nulls.FAIL)
    @Min(0)
    @Max(1)
    private Integer autoRenew;

    @JsonSetter(nulls = Nulls.FAIL)
    @Min(0)
    @Max(1)
    private Integer isPinned;

    private String remark;

    public void setProviderId(Long value) {
        providerId = provided("providerId", value);
    }

    public boolean hasProviderId() {
        return hasField("providerId");
    }

    public void setProvider(String value) {
        provider = provided("provider", value);
    }

    public void setIcon(String value) {
        icon = provided("icon", value);
    }

    public void setColor(String value) {
        color = provided("color", value);
    }

    public void setStartDate(LocalDate value) {
        startDate = provided("startDate", value);
    }

    public void setExpiryDate(LocalDate value) {
        expiryDate = provided("expiryDate", value);
    }

    public void setPrice(BigDecimal value) {
        price = provided("price", value);
    }

    public void setRemark(String value) {
        remark = provided("remark", value);
    }
}
