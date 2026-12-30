package top.aiolife.record.mcp;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import top.aiolife.mcp.annotation.McpTool;
import top.aiolife.mcp.annotation.McpToolProvider;
import top.aiolife.record.mcp.req.DoubanWishlistAddMcpReq;
import top.aiolife.record.mcp.vo.DoubanWishlistAddMcpVO;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.req.MovieReq;
import top.aiolife.record.pojo.req.ReadRecordReq;
import top.aiolife.record.service.IMovieService;
import top.aiolife.record.service.IReadRecordService;
import top.aiolife.record.util.DoubanSubjectUrl;
import top.aiolife.sso.service.SecondaryLockGuard;

/**
 * 豆瓣想看/想读 MCP 工具。
 */
@McpToolProvider
@RequiredArgsConstructor
public class DoubanWishlistMcpTools {

    private final SecondaryLockGuard secondaryLockGuard;
    private final IMovieService movieService;
    private final IReadRecordService readRecordService;

    @McpTool("根据豆瓣电影或书籍条目地址录入想看/想读记录，同一用户重复录入同一 subjectId 时返回已有记录。使用作品共享封面时，个人附件 fileId 可以为空。")
    public DoubanWishlistAddMcpVO douban_wishlist_add(DoubanWishlistAddMcpReq req) {
        if (req == null) {
            throw new IllegalArgumentException("请求参数不能为空");
        }
        DoubanSubjectUrl.Subject subject = DoubanSubjectUrl.parse(req.getUrl());
        secondaryLockGuard.checkMenus(
                StpUtil.getLoginIdAsLong(),
                subject.mediaType() == DoubanSubjectUrl.MediaType.MOVIE ? "/record/movie" : "/record/read");
        return switch (subject.mediaType()) {
            case MOVIE -> addMovie(subject);
            case BOOK -> addBook(subject);
        };
    }

    private DoubanWishlistAddMcpVO addMovie(DoubanSubjectUrl.Subject subject) {
        MovieEntity existing = movieService.findByDoubanSubjectId(subject.subjectId());
        if (existing != null && StrUtil.isNotBlank(existing.getFileId())) {
            return movieResult(existing, false, subject.canonicalUrl());
        }
        MovieReq parsed = movieService.parseDouban(subject.canonicalUrl());
        requireCover(parsed.getFileId(), parsed.getCoverImgUrl(), "电影");
        if (existing != null) {
            if (StrUtil.isNotBlank(parsed.getFileId())) {
                movieService.updateCoverFileId(existing.getId(), parsed.getFileId());
                existing.setFileId(parsed.getFileId());
            }
            return movieResult(existing, false, subject.canonicalUrl());
        }

        parsed.setUrl(subject.canonicalUrl());
        parsed.setStatus(ProgressStatusEnum.NOT_STARTED);
        if (parsed.getCurrentProgress() == null) {
            parsed.setCurrentProgress(0);
        }
        Long id = movieService.saveRecord(parsed);
        return DoubanWishlistAddMcpVO.builder()
                .created(true)
                .mediaType("movie")
                .id(id)
                .title(parsed.getTitle())
                .status("想看")
                .fileId(parsed.getFileId())
                .url(subject.canonicalUrl())
                .build();
    }

    private DoubanWishlistAddMcpVO addBook(DoubanSubjectUrl.Subject subject) {
        ReadRecordEntity existing = readRecordService.findByDoubanSubjectId(subject.subjectId());
        if (existing != null && StrUtil.isNotBlank(existing.getFileId())) {
            return bookResult(existing, false, subject.canonicalUrl());
        }
        ReadRecordReq parsed = readRecordService.parseDouban(subject.canonicalUrl());
        requireCover(parsed.getFileId(), parsed.getCoverImgUrl(), "书籍");
        if (existing != null) {
            if (StrUtil.isNotBlank(parsed.getFileId())) {
                readRecordService.updateCoverFileId(existing.getId(), parsed.getFileId());
                existing.setFileId(parsed.getFileId());
            }
            return bookResult(existing, false, subject.canonicalUrl());
        }

        parsed.setUrl(subject.canonicalUrl());
        parsed.setStatus(ProgressStatusEnum.NOT_STARTED);
        if (parsed.getCurrentProgress() == null) {
            parsed.setCurrentProgress(0);
        }
        Long id = readRecordService.saveRecord(parsed);
        return DoubanWishlistAddMcpVO.builder()
                .created(true)
                .mediaType("book")
                .id(id)
                .title(parsed.getTitle())
                .status("想读")
                .fileId(parsed.getFileId())
                .url(subject.canonicalUrl())
                .build();
    }

    private DoubanWishlistAddMcpVO movieResult(MovieEntity entity, boolean created, String canonicalUrl) {
        return DoubanWishlistAddMcpVO.builder()
                .created(created)
                .mediaType("movie")
                .id(entity.getId())
                .title(entity.getTitle())
                .status(movieStatus(entity.getStatus()))
                .fileId(entity.getFileId())
                .url(canonicalUrl)
                .build();
    }

    private DoubanWishlistAddMcpVO bookResult(ReadRecordEntity entity, boolean created, String canonicalUrl) {
        return DoubanWishlistAddMcpVO.builder()
                .created(created)
                .mediaType("book")
                .id(entity.getId())
                .title(entity.getTitle())
                .status(bookStatus(entity.getStatus()))
                .fileId(entity.getFileId())
                .url(canonicalUrl)
                .build();
    }

    /** 豆瓣解析仅在共享封面已缓存时返回预览路径。 */
    private void requireCover(String fileId, String cachedCoverPath, String mediaLabel) {
        if (StrUtil.isBlank(fileId) && StrUtil.isBlank(cachedCoverPath)) {
            throw new IllegalStateException(mediaLabel + "封面尚未就绪，请补齐封面后重试");
        }
    }

    private String movieStatus(ProgressStatusEnum status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case NOT_STARTED -> "想看";
            case IN_PROGRESS -> "在看";
            case COMPLETED -> "看过";
            case ON_HOLD -> "搁置";
        };
    }

    private String bookStatus(ProgressStatusEnum status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case NOT_STARTED -> "想读";
            case IN_PROGRESS -> "阅读中";
            case COMPLETED -> "已读完";
            case ON_HOLD -> "搁置";
        };
    }
}
