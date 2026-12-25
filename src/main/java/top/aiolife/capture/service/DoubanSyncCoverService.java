package top.aiolife.capture.service;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.service.IAttachmentService;

/** 在影片写入前准备封面，下载完成后由附件服务独立提交。 */
@Service
@RequiredArgsConstructor
public class DoubanSyncCoverService {
    private final IAttachmentService files;
    private final CaptureSecurity access;

    public String upload(long user, String url) {
        // 复用既有豆瓣CDN白名单、禁止跳转、图片内容和大小校验。
        var uploaded = files.uploadFromUrl(url, AttachmentBizType.MOVIE);
        if (uploaded == null || uploaded.getId() == null || uploaded.getId().isBlank()) {
            throw new IllegalStateException("封面上传未返回文件ID");
        }
        access.file(user, uploaded.getId(), AttachmentBizType.MOVIE);
        return uploaded.getId();
    }
}
