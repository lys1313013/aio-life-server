package top.aiolife.sso.pojo.req;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.id.AttachmentKey;
import top.aiolife.core.web.UpdateFields;

/** 个人资料按提交字段更新，简介和头像允许显式清空。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class UpdateUserReq extends UpdateFields {
    @JsonSetter(nulls = Nulls.FAIL)
    @Size(max = 50)
    @Pattern(regexp = "(?s).*\\S.*", message = "昵称不能为空")
    private String nickname;

    @Size(max = 255)
    private String introduction;

    @Pattern(regexp = AttachmentKey.PATTERN)
    private String avatarFileId;

    public void setIntroduction(String introduction) {
        this.introduction = provided("introduction", introduction);
    }

    public void setAvatarFileId(String avatarFileId) {
        this.avatarFileId = provided("avatarFileId", avatarFileId);
    }

    @JsonIgnore
    public boolean isAvatarFileIdSpecified() {
        return hasField("avatarFileId");
    }
}
