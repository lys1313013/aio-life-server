package top.aiolife.membership.pojo.req;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;

/**
 * 会员请求对象
 *
 * @author Lys
 * @date 2026/08/06
 */
@Data
public class MembershipCreateReq {


    @NotBlank
    private String name;

    private String category;

    private String provider;

    private Long providerId;

    private String icon;

    private String color;

    private LocalDate startDate;

    @NotNull
    private LocalDate expiryDate;

    private BigDecimal price;

    private String billingCycle;

    private BigDecimal monthlyAmount;

    private Integer autoRenew;

    /** 是否固定到首页：0=否，1=是。 */
    @Min(0)
    @Max(1)
    private Integer isPinned;

    private String remark;
}
