package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

/** MemoUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MemoUpdateReq extends UpdateFields {

    /**
     * 标题
     */
    private String title;

    /**
     * 内容
     */
    private String content;

    /**
     * 是否隐藏内容
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Boolean hiddenContent;

    /**
     * 是否收藏
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Boolean favorite;

    public void setTitle(String title) {
        this.title = provided("title", title);
    }

    public void setContent(String content) {
        this.content = provided("content", content);
    }
}
