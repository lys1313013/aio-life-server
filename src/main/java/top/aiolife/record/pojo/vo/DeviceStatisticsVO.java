package top.aiolife.record.pojo.vo;

import java.math.BigDecimal;
import lombok.Data;

/** 一组设备的统计。全部设备使用空字符串作为类型。 */
@Data
public class DeviceStatisticsVO {

    private String type;

    private int count;

    private BigDecimal amount;

    private BigDecimal dailyCost;

    private int usingCount;

    private int idleCount;

    private int damagedCount;

    private int givenCount;
}
