package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.record.pojo.vo.AttachmentVO;
import top.aiolife.record.service.FileAccessService;

/**
 * 文件上传、预览与下载控制器。
 *
 * @author Lys
 */
@Tag(name = "文件")
@RestController
@RequiredArgsConstructor
@RequestMapping("/file")
public class SysFileController {

    private final FileAccessService fileAccessService;

    /**
     * 统一文件上传入口。
     */
    @Operation(summary = "上传文件")
    @PostMapping("/upload")
    public ApiResponse<AttachmentVO> upload(
            @RequestParam("file") MultipartFile file,
            @Parameter(
                            description = "文件用途，必须传对应的英文值："
                                    + "wardrobe_item_cover（衣物图片）、household_item_cover（生活用品图片）、"
                                    + "device_cover（设备图片）、movie_cover（影视封面）、read_cover（阅读封面）、"
                                    + "avatar（头像）、bank_card_face（银行卡卡面）、"
                                    + "bank_card_template_face（银行卡模板卡面，仅管理员）、"
                                    + "feedback（反馈附件）、feedback_comment（反馈评论附件）、"
                                    + "honor_record（荣誉附件）、event_record（事件附件）。"
                                    + "CBTI 人格图片须使用 CBTI 管理上传接口。上传返回的文件 ID 需通过对应业务接口绑定。",
                            schema =
                                    @Schema(
                                            allowableValues = {
                                                "wardrobe_item_cover",
                                                "household_item_cover",
                                                "device_cover",
                                                "movie_cover",
                                                "read_cover",
                                                "avatar",
                                                "bank_card_face",
                                                "bank_card_template_face",
                                                "feedback",
                                                "feedback_comment",
                                                "honor_record",
                                                "event_record"
                                            }))
                    @RequestParam("bizType")
                    String bizType) {
        return ApiResponse.success(fileAccessService.upload(file, bizType));
    }

    @GetMapping("/preview/{id:[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}}")
    @Operation(summary = "预览文件")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "文件内容，Content-Type 取决于文件类型；不是 ApiResponse JSON",
            content = @Content(mediaType = "*/*", schema = @Schema(type = "string", format = "binary")))
    public void preview(
            @Parameter(
                            description = "上传响应中的文件 ID",
                            schema =
                                    @Schema(
                                            pattern =
                                                    "^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$"))
                    @PathVariable("id")
                    String id,
            HttpServletResponse response) {
        fileAccessService.write(id, false, response);
    }

    @GetMapping("/download/{id:[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}}")
    @Operation(summary = "下载文件")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "文件内容，Content-Disposition 为 attachment；不是 ApiResponse JSON",
            content = @Content(mediaType = "*/*", schema = @Schema(type = "string", format = "binary")))
    public void download(
            @Parameter(
                            description = "上传响应中的文件 ID",
                            schema =
                                    @Schema(
                                            pattern =
                                                    "^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$"))
                    @PathVariable("id")
                    String id,
            HttpServletResponse response) {
        fileAccessService.write(id, true, response);
    }
}
