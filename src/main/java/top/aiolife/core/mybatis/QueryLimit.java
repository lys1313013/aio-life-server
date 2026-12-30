package top.aiolife.core.mybatis;

import com.baomidou.mybatisplus.core.conditions.interfaces.Join;

/** 单次查询和内部批处理的取数上限，调用方只能给出正整数。 */
public final class QueryLimit {
    private QueryLimit() {}

    public static <T> T rows(Join<T> query, int count) {
        if (count < 1) {
            throw new IllegalArgumentException("取数上限必须为正数");
        }
        return query.last("LIMIT " + count);
    }
}
