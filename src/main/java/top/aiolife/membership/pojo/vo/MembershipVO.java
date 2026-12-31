package top.aiolife.membership.pojo.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;

/**
 * 会员视图对象
 *
 * @author Lys
 * @date 2026/08/06
 */
@Data
public class MembershipVO {

    private Long id;

    private String name;

    private String category;

    private String provider;

    private Long providerId;

    private String providerName;

    private String providerIconKey;

    /** 只读平台图标主色，未绑定图标时为空。 */
    private String providerIconColor;

    private String icon;

    /** 用户保存的订阅卡片配色。 */
    private String color;

    private LocalDate startDate;

    /** 终生订阅无到期日。 */
    private LocalDate expiryDate;

    private BigDecimal price;

    private String billingCycle;

    private BigDecimal monthlyAmount;

    private Integer autoRenew;

    /** 是否固定到首页：0=否，1=是。 */
    private Integer isPinned;

    private String remark;

    /**
     * active-生效中 expiring-即将到期 renewing-即将续费 expired-已过期
     */
    private String status;

    /**
     * 剩余天数，已过期为负数，终生订阅为空
     */
    private Long remainingDays;
}
