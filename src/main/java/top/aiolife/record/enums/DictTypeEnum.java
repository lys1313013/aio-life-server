package top.aiolife.record.enums;

import java.util.Arrays;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import top.aiolife.record.pojo.vo.DictTypeOptionVO;

/**
 * 字典类型枚举
 *
 * @author Lys
 */
@Getter
@AllArgsConstructor
public enum DictTypeEnum {
    EXERCISE_TYPE("exercise_type", "运动类型", 2),
    DEVICE_TYPE("device_type", "设备类型", 1),
    EXP_TYPE("exp_type", "支出类型", 1),
    INCOME_TYPE("income_type", "收入类型", 1),
    PAY_TYPE("pay_type", "支付类型", 1),
    HOUSEHOLD_TYPE("household_type", "生活用品类型", 2);

    private final String value;
    private final String label;
    private final int maxLevel;

    public static boolean supportsChildren(String value) {
        return Arrays.stream(values()).anyMatch(type -> type.value.equals(value) && type.maxLevel > 1);
    }

    public static List<DictTypeOptionVO> toList() {
        return Arrays.stream(values())
                .map(type -> new DictTypeOptionVO(type.value, type.label, type.maxLevel))
                .toList();
    }
}
