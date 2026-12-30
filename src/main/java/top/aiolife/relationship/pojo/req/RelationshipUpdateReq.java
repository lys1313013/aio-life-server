package top.aiolife.relationship.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

/** 接口专用字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RelationshipUpdateReq extends UpdateFields {
    @JsonSetter(nulls = Nulls.FAIL)
    private String relationType;

    @JsonSetter(nulls = Nulls.FAIL)
    private String direction;

    private String description;
    private String tags;

    public void setDescription(String value) {
        this.description = provided("description", value);
    }

    public void setTags(String value) {
        this.tags = provided("tags", value);
    }
}
