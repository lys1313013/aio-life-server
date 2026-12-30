package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.time.Duration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** 发布后按版本保留的公共首页插画，图片不包含账号资料或日期。 */
@Tag(name = "公共图片")
@RestController
public class HomeSceneController {
    public static final String PATH = "/assets/home-scenes/{version:v[1-9][0-9]*}/{theme:[a-z-]+}/{period:[a-z]+}.webp";
    private static final String WEBP = "image/webp";
    private static final CacheControl IMMUTABLE =
            CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable();

    @Operation(summary = "读取首页插画", description = "匿名读取指定版本、主题和时段的 WebP 图片。")
    @ApiResponse(
            responseCode = "200",
            description = "无字首页插画",
            content = @Content(mediaType = WEBP, schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "304", description = "插画未变化")
    @ApiResponse(responseCode = "404", description = "插画不存在")
    @GetMapping(PATH)
    public ResponseEntity<Resource> image(
            @PathVariable String version,
            @PathVariable String theme,
            @PathVariable String period,
            HttpServletRequest request)
            throws IOException {
        Resource resource = new ClassPathResource("home-scenes/" + version + "/" + theme + "/" + period + ".webp");
        if (!resource.exists()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .cacheControl(CacheControl.noStore())
                    .build();
        }
        // 无 Origin 的首次回源也返回通用跨域头，避免缓存后移动域名无法读取。
        var response = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(WEBP))
                .cacheControl(IMMUTABLE)
                .eTag("\"" + version + "/" + theme + "/" + period + "\"")
                .header(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*")
                .header("X-Content-Type-Options", "nosniff");
        if (HttpMethod.HEAD.matches(request.getMethod())) {
            return response.contentLength(resource.contentLength()).build();
        }
        return response.body(resource);
    }
}
