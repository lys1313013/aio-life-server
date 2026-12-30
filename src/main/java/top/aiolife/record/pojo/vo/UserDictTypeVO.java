package top.aiolife.record.pojo.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/** UserDictTypeVO：接口专用字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UserDictTypeVO {
    private String dictName;
    private String dictType;
}
