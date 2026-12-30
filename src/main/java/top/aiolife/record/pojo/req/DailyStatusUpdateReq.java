package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import top.aiolife.core.web.UpdateFields;

@Getter
public class DailyStatusUpdateReq extends UpdateFields {
    @JsonSetter(nulls = Nulls.FAIL)
    @Size(max = 100)
    private String statusText;

    @Size(max = 64)
    private String stickerKey;

    public void setStatusText(String value) {
        statusText = provided("statusText", value);
    }

    public void setStickerKey(String value) {
        stickerKey = provided("stickerKey", value);
    }
}
