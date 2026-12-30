package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;

/** 按版本更新当前档案，省略保留，传 null 清空。无用户、ID 或审计入参。 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
public class BodyProfileSaveReq extends UpdateFields {
    @NotNull(message = "请先读取当前档案")
    @Min(0)
    private Integer version;

    @DecimalMin(value = "0.1", message = "身高须大于0")
    @DecimalMax(value = "999.9", message = "身高超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "身高最多保留一位小数")
    private BigDecimal heightCm;

    @DecimalMin(value = "0.1", message = "体重须大于0")
    @DecimalMax(value = "999.9", message = "体重超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "体重最多保留一位小数")
    private BigDecimal weightKg;

    @DecimalMin(value = "0.1", message = "体脂率须大于0")
    @DecimalMax(value = "99.9", message = "体脂率超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "体脂率最多保留一位小数")
    private BigDecimal bodyFatPercent;

    @DecimalMin(value = "0.1", message = "肩宽须大于0")
    @DecimalMax(value = "999.9", message = "肩宽超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "肩宽最多保留一位小数")
    private BigDecimal shoulderWidthCm;

    @DecimalMin(value = "0.1", message = "胸围须大于0")
    @DecimalMax(value = "999.9", message = "胸围超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "胸围最多保留一位小数")
    private BigDecimal chestCm;

    @DecimalMin(value = "0.1", message = "上臂围须大于0")
    @DecimalMax(value = "999.9", message = "上臂围超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "上臂围最多保留一位小数")
    private BigDecimal upperArmCm;

    @DecimalMin(value = "0.1", message = "前臂围须大于0")
    @DecimalMax(value = "999.9", message = "前臂围超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "前臂围最多保留一位小数")
    private BigDecimal forearmCm;

    @DecimalMin(value = "0.1", message = "腰围须大于0")
    @DecimalMax(value = "999.9", message = "腰围超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "腰围最多保留一位小数")
    private BigDecimal waistCm;

    @DecimalMin(value = "0.1", message = "臀围须大于0")
    @DecimalMax(value = "999.9", message = "臀围超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "臀围最多保留一位小数")
    private BigDecimal hipCm;

    @DecimalMin(value = "0.1", message = "大腿围须大于0")
    @DecimalMax(value = "999.9", message = "大腿围超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "大腿围最多保留一位小数")
    private BigDecimal thighCm;

    @DecimalMin(value = "0.1", message = "小腿围须大于0")
    @DecimalMax(value = "999.9", message = "小腿围超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "小腿围最多保留一位小数")
    private BigDecimal calfCm;

    @DecimalMin(value = "0.1", message = "腿内侧长须大于0")
    @DecimalMax(value = "999.9", message = "腿内侧长超出可填写范围")
    @Digits(integer = 3, fraction = 1, message = "腿内侧长最多保留一位小数")
    private BigDecimal inseamCm;

    @Size(max = 32, message = "尺码或选项长度不能超过32个字符")
    @Pattern(regexp = "male|female", message = "选项或鞋码格式不正确")
    private String gender;

    @Size(max = 32, message = "尺码或选项长度不能超过32个字符")
    @Pattern(regexp = "left|right", message = "选项或鞋码格式不正确")
    private String measurementSide;

    @Size(max = 32, message = "尺码或选项长度不能超过32个字符")
    @Pattern(regexp = "relaxed|flexed", message = "选项或鞋码格式不正确")
    private String armState;

    @Size(max = 32, message = "尺码或选项长度不能超过32个字符")
    @Pattern(regexp = "EU|CN|US|UK", message = "选项或鞋码格式不正确")
    private String shoeSystem;

    @Size(max = 32, message = "尺码或选项长度不能超过32个字符")
    private String topSize;

    @Size(max = 32, message = "尺码或选项长度不能超过32个字符")
    private String trousersSize;

    @Size(max = 32, message = "尺码或选项长度不能超过32个字符")
    @Pattern(regexp = "[0-9]{1,3}(\\.[0-9])?", message = "选项或鞋码格式不正确")
    @DecimalMin(value = "0.1", message = "请填写有效鞋码")
    private String shoeSize;

    public void setHeightCm(BigDecimal value) {
        this.heightCm = provided("heightCm", value);
    }

    public void setWeightKg(BigDecimal value) {
        this.weightKg = provided("weightKg", value);
    }

    public void setBodyFatPercent(BigDecimal value) {
        this.bodyFatPercent = provided("bodyFatPercent", value);
    }

    public void setShoulderWidthCm(BigDecimal value) {
        this.shoulderWidthCm = provided("shoulderWidthCm", value);
    }

    public void setChestCm(BigDecimal value) {
        this.chestCm = provided("chestCm", value);
    }

    public void setUpperArmCm(BigDecimal value) {
        this.upperArmCm = provided("upperArmCm", value);
    }

    public void setForearmCm(BigDecimal value) {
        this.forearmCm = provided("forearmCm", value);
    }

    public void setWaistCm(BigDecimal value) {
        this.waistCm = provided("waistCm", value);
    }

    public void setHipCm(BigDecimal value) {
        this.hipCm = provided("hipCm", value);
    }

    public void setThighCm(BigDecimal value) {
        this.thighCm = provided("thighCm", value);
    }

    public void setCalfCm(BigDecimal value) {
        this.calfCm = provided("calfCm", value);
    }

    public void setInseamCm(BigDecimal value) {
        this.inseamCm = provided("inseamCm", value);
    }

    public void setGender(String value) {
        this.gender = provided("gender", value);
    }

    public void setMeasurementSide(String value) {
        this.measurementSide = provided("measurementSide", value);
    }

    public void setArmState(String value) {
        this.armState = provided("armState", value);
    }

    public void setShoeSystem(String value) {
        this.shoeSystem = provided("shoeSystem", value);
    }

    public void setTopSize(String value) {
        this.topSize = provided("topSize", value);
    }

    public void setTrousersSize(String value) {
        this.trousersSize = provided("trousersSize", value);
    }

    public void setShoeSize(String value) {
        this.shoeSize = provided("shoeSize", value);
    }
}
