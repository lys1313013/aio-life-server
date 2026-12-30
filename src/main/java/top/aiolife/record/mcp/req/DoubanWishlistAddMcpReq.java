package top.aiolife.record.mcp.req;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import top.aiolife.mcp.annotation.McpDescription;

@Data
public class DoubanWishlistAddMcpReq {

    @McpDescription("豆瓣电影或书籍条目地址，例如 https://movie.douban.com/subject/36354085/")
    @NotBlank
    private String url;
}
