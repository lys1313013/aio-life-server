package top.aiolife.core.web;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.HashSet;
import java.util.Set;
import lombok.EqualsAndHashCode;

/** 局部更新需要区分 JSON 省略的字段和调用方显式传入的 null。仅由各字段的 setter 登记。 */
@EqualsAndHashCode
public abstract class UpdateFields {
    @JsonIgnore
    private final Set<String> providedFields = new HashSet<>();

    protected final <T> T provided(String field, T value) {
        providedFields.add(field);
        return value;
    }

    public final boolean hasField(String field) {
        return providedFields.contains(field);
    }

    /** 仅用于同名字段的 DTO 转换。转换器会调用全部 setter，转换后恢复原始请求的字段集合。 */
    public final void copyProvidedFieldsFrom(UpdateFields source) {
        if (source == this) {
            return;
        }
        providedFields.clear();
        providedFields.addAll(source.providedFields);
    }
}
