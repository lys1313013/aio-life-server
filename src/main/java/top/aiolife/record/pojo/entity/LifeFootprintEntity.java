package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 长期生活地点；起止日期精确到日。 */
@Getter
@Setter
@TableName("life_footprint")
public class LifeFootprintEntity extends BaseEntity {
    private Long userId;
    private LocalDate startDate;
    private LocalDate endDate;
    private String placeName;
    private String address;
    private String city;
    private String regionCode;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private String coordinateSystem;
    private String providerUid;
    private String remark;
}
