package top.aiolife.tag.pojo.req;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import lombok.Data;

@Data
public class UserTagOrderReq {
    @NotEmpty
    private List<String> tagIds;
}
