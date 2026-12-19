package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 每个用户仅保存一份当前身体档案，不保留历史快照。 */
@Getter
@Setter
@TableName("user_body_profile")
public class BodyProfileEntity extends BaseEntity {
    private Long userId;
    private Integer version;
    private BigDecimal heightCm;
    private BigDecimal weightKg;
    private BigDecimal bodyFatPercent;
    private BigDecimal shoulderWidthCm;
    private BigDecimal chestCm;
    private BigDecimal upperArmCm;
    private BigDecimal forearmCm;
    private BigDecimal waistCm;
    private BigDecimal hipCm;
    private BigDecimal thighCm;
    private BigDecimal calfCm;
    private BigDecimal inseamCm;
    private String gender;
    private String measurementSide;
    private String armState;
    private String shoeSystem;
    private String topSize;
    private String trousersSize;
    private String shoeSize;
}
