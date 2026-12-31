package top.aiolife.membership.pojo.vo;

import java.math.BigDecimal;
import lombok.Data;

/**
 * 会员统计视图对象
 *
 * @author Lys
 * @date 2026/08/06
 */
@Data
public class MembershipStatsVO {

    private Integer activeCount;

    private Integer expiringCount;

    private Integer renewingCount;

    private Integer expiredCount;

    private Integer expiringThisMonthCount;

    private Integer renewingThisMonthCount;

    /**
     * 当前未过期会员的月均成本合计
     */
    private BigDecimal monthlyAmount;
}
