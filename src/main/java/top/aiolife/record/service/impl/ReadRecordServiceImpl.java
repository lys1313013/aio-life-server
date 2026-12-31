package top.aiolife.record.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import top.aiolife.capture.service.DoubanSourceGuard;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.pojo.entity.BaseEntity;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.mapper.ReadRecordMapper;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.query.ReadRecordQuery;
import top.aiolife.record.pojo.req.ReadRecordReq;
import top.aiolife.record.pojo.vo.ReadRecordVO;
import top.aiolife.record.service.CreativeWorkService;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.record.service.IReadRecordService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.util.DoubanSubjectUrl;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReadRecordServiceImpl extends ServiceImpl<ReadRecordMapper, ReadRecordEntity>
        implements IReadRecordService {

    private final IAttachmentService fileService;
    private final RecordImageService images;
    private final TransactionOperations transactions;

    @Autowired
    private CreativeWorkService works;

    @Autowired
    private DoubanSourceGuard doubanSources;

    @Override
    public Page<ReadRecordVO> pageList(ReadRecordQuery query) {
        Long userId = StpUtil.getLoginIdAsLong();
        LambdaQueryWrapper<ReadRecordEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ReadRecordEntity::getUserId, userId);

        if (query.getType() != null) {
            wrapper.eq(ReadRecordEntity::getType, query.getType());
        }
        if (query.getStatuses() != null && !query.getStatuses().isEmpty()) {
            wrapper.in(ReadRecordEntity::getStatus, query.getStatuses());
        }
        if (StrUtil.isNotBlank(query.getTitle())) {
            wrapper.and(condition -> IlikeQuery.anyOf(
                    condition, query.getTitle(), ReadRecordEntity::getTitle, ReadRecordEntity::getAuthor));
        }
        ReadRecordMapper.filterRanking(wrapper, query.getRankingListId());
        if (Boolean.TRUE.equals(query.getHomeOrder())) {
            ReadRecordMapper.applyHomeOrder(wrapper);
        } else {
            ReadRecordMapper.applyPageOrder(wrapper, Boolean.TRUE.equals(query.getInProgressFirst()));
        }

        query.validatePagination();
        Page<ReadRecordEntity> page = new Page<>(query.getPage(), query.getPageSize());
        Page<ReadRecordEntity> entityPage = this.page(page, wrapper);

        images.fill(
                userId,
                AttachmentBizType.READ_RECORD,
                entityPage.getRecords(),
                ReadRecordEntity::getId,
                ReadRecordEntity::setFileId);

        Page<ReadRecordVO> voPage = new Page<>(entityPage.getCurrent(), entityPage.getSize(), entityPage.getTotal());

        List<ReadRecordVO> voList = entityPage.getRecords().stream()
                .map(entity -> {
                    ReadRecordVO vo = new ReadRecordVO();
                    BeanUtil.copyProperties(entity, vo);
                    vo.setId(String.valueOf(entity.getId()));
                    return vo;
                })
                .collect(Collectors.toList());
        works.fill(DoubanSubjectUrl.MediaType.BOOK, voList);
        voPage.setRecords(voList);

        return voPage;
    }

    @Override
    public Long saveRecord(ReadRecordReq req) {
        Long userId = StpUtil.getLoginIdAsLong();
        var source = DoubanSourceGuard.optionalSubject(req.getUrl(), DoubanSubjectUrl.MediaType.BOOK);
        // 下载复用共享来源，个人附件与本条记录一起提交或回滚。
        Runnable cover = source == null ? prepareCover(req, true) : null;
        return transactions.execute(tx -> insertRecord(req, userId, source, cover));
    }

    private Long insertRecord(ReadRecordReq req, Long userId, DoubanSubjectUrl.Subject source, Runnable cover) {
        if (source != null) {
            BaseEntity existing = doubanSources.lockExisting(userId, source);
            if (existing != null) {
                return existing.getId();
            }
            req.setUrl(source.canonicalUrl());
        }
        if (cover != null) {
            cover.run();
        }
        ReadRecordEntity entity = new ReadRecordEntity();
        BeanUtil.copyProperties(req, entity);
        if (entity.getType() == null) {
            entity.setType(1);
        }
        entity.setUserId(userId);
        entity.fillCreateCommonField(userId);

        if (entity.getStatus() == ProgressStatusEnum.IN_PROGRESS && entity.getStartDate() == null) {
            entity.setStartDate(LocalDate.now());
        }
        if (entity.getStatus() == ProgressStatusEnum.COMPLETED && entity.getFinishDate() == null) {
            entity.setFinishDate(LocalDate.now());
        }

        this.save(entity);
        images.replace(userId, AttachmentBizType.READ_RECORD, entity.getId(), req.getFileId());
        return entity.getId();
    }

    @Override
    public void updateRecord(ReadRecordReq req) {
        Long userId = StpUtil.getLoginIdAsLong();
        Runnable cover = prepareUpdateCover(req, userId);
        transactions.executeWithoutResult(tx -> writeRecord(req, userId, cover));
    }

    private Runnable prepareUpdateCover(ReadRecordReq req, Long userId) {
        if (req.hasFileId() || StrUtil.isBlank(req.getCoverImgUrl())) {
            return null;
        }
        // 下载前检查归属，下载完成后在写入事务中重新读取最新状态。
        var existing = owned(userId, req.getId());
        String url = req.hasField("url") ? req.getUrl() : existing.getUrl();
        if (DoubanSourceGuard.optionalSubject(url, DoubanSubjectUrl.MediaType.BOOK) != null) {
            return null;
        }
        return prepareCover(req, true);
    }

    private ReadRecordEntity owned(Long userId, Long id) {
        ReadRecordEntity existing = this.getById(id);
        if (existing == null || !existing.getUserId().equals(userId)) {
            throw new IllegalArgumentException("记录不存在或无权限");
        }
        return existing;
    }

    private void writeRecord(ReadRecordReq req, Long userId, Runnable cover) {
        var existing = owned(userId, req.getId());
        String url = req.hasField("url") ? req.getUrl() : existing.getUrl();
        var source = DoubanSourceGuard.optionalSubject(url, DoubanSubjectUrl.MediaType.BOOK);
        if (req.hasField("url") && source != null) {
            BaseEntity duplicate = doubanSources.lockExisting(userId, source);
            if (duplicate != null && !duplicate.getId().equals(req.getId())) {
                throw new IllegalArgumentException("该豆瓣条目已存在，不能重复关联");
            }
            req.setUrl(source.canonicalUrl());
        }
        if (source == null && cover != null) {
            cover.run();
        }

        var entity = new ReadRecordEntity();
        BeanUtil.copyProperties(req, entity);
        entity.fillUpdateCommonField(userId);
        if (req.getStatus() != existing.getStatus()) {
            if (req.getStatus() == ProgressStatusEnum.IN_PROGRESS
                    && !req.hasField("startDate")
                    && existing.getStartDate() == null) {
                entity.setStartDate(LocalDate.now());
            }
            if (req.getStatus() == ProgressStatusEnum.COMPLETED
                    && !req.hasField("finishDate")
                    && existing.getFinishDate() == null) {
                entity.setFinishDate(LocalDate.now());
            }
        }

        var wrapper = new LambdaUpdateWrapper<ReadRecordEntity>()
                .eq(ReadRecordEntity::getId, req.getId())
                .eq(ReadRecordEntity::getUserId, userId)
                .set(req.hasField("author") && req.getAuthor() == null, ReadRecordEntity::getAuthor, null)
                .set(req.hasField("url") && req.getUrl() == null, ReadRecordEntity::getUrl, null)
                .set(req.hasField("startDate") && req.getStartDate() == null, ReadRecordEntity::getStartDate, null)
                .set(req.hasField("finishDate") && req.getFinishDate() == null, ReadRecordEntity::getFinishDate, null)
                .set(req.hasField("remark") && req.getRemark() == null, ReadRecordEntity::getRemark, null);
        if (!this.update(entity, wrapper)) {
            throw new IllegalArgumentException("记录不存在或无权限");
        }
        if (req.hasFileId()) {
            images.replace(userId, AttachmentBizType.READ_RECORD, entity.getId(), req.getFileId());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRecord(Long id) {
        Long userId = StpUtil.getLoginIdAsLong();
        ReadRecordEntity entity = this.getById(id);
        if (entity != null && entity.getUserId().equals(userId)) {
            images.delete(userId, AttachmentBizType.READ_RECORD, id);
            this.removeById(id);
        }
    }

    @Override
    public ReadRecordReq parseDouban(String url) {
        return parseDouban(url, true);
    }

    @Override
    public ReadRecordReq parseDoubanMetadata(String url) {
        return parseDouban(url, false);
    }

    private ReadRecordReq parseDouban(String url, boolean includeCoverPreview) {
        var subject = DoubanSubjectUrl.parse(url);
        if (subject.mediaType() != DoubanSubjectUrl.MediaType.BOOK) {
            throw new IllegalArgumentException("该地址不是豆瓣书籍条目地址");
        }
        var work = works.resolve(
                subject,
                DoubanSubjectUrl.MediaType.BOOK,
                StpUtil.getLoginIdAsLong(),
                () -> fetchDetails(subject.canonicalUrl()),
                (target, details) -> {
                    target.setTitle(details.getTitle().strip());
                    target.setAuthor(details.getAuthor());
                    if (details.getCoverImgUrl() != null) {
                        target.setCoverUrl(details.getCoverImgUrl());
                    }
                    Integer total = details.getTotalProgress();
                    if (total != null && total <= 0) {
                        total = null;
                    }
                    target.setPageCount(total);
                });
        var result = new ReadRecordReq();
        result.setTitle(work.getTitle());
        result.setUrl(subject.canonicalUrl());
        result.setAuthor(work.getAuthor());
        result.setCoverImgUrl(includeCoverPreview ? works.cachedCoverPath(work) : null);
        if (includeCoverPreview && result.getCoverImgUrl() == null && work.getCoverUrl() != null) {
            result.setRetryCoverWorkId(work.getId());
        }
        result.setType(1);
        result.setTotalProgress(work.getPageCount());
        return result;
    }

    private ReadRecordReq fetchDetails(String url) {
        ReadRecordReq res = new ReadRecordReq();
        res.setUrl(url);
        res.setType(1); // 默认为书籍
        try {
            Document doc = Jsoup.connect(url)
                    .userAgent(
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36")
                    .timeout(5000)
                    .get();

            if (doc.selectFirst("#info, meta[property=book:author], meta[property=book:isbn]") == null) {
                throw new IllegalArgumentException("未取得豆瓣图书详情页");
            }
            // 获取标题
            Element titleElement = doc.selectFirst("meta[property=og:title]");
            if (titleElement != null) {
                res.setTitle(titleElement.attr("content"));
            } else {
                Element h1 = doc.selectFirst("h1 span");
                if (h1 != null) {
                    res.setTitle(h1.text());
                }
            }

            // 尝试多种方式获取封面
            String coverUrl = null;

            // 方式1: og:image meta标签
            Element imageElement = doc.selectFirst("meta[property=og:image]");
            if (imageElement != null) {
                coverUrl = imageElement.attr("content");
            }

            // 方式2: mainpic区域图片
            if (StrUtil.isBlank(coverUrl)) {
                Element img = doc.selectFirst("#mainpic a img");
                if (img != null) {
                    coverUrl = img.attr("src");
                }
            }

            // 方式3: article-profile区域图片(网文)
            if (StrUtil.isBlank(coverUrl)) {
                Element articleImg = doc.selectFirst(".article-profile img");
                if (articleImg != null) {
                    coverUrl = articleImg.attr("src");
                }
            }

            if (StrUtil.isNotBlank(coverUrl)) {
                // 如果是豆瓣图片，尝试替换为更高清的版本
                coverUrl = coverUrl.replace("s/public", "l/public").replace("s/pic", "l/pic");
                res.setCoverImgUrl(coverUrl);
            }

            if (StrUtil.isBlank(res.getTitle())) {
                throw new IllegalArgumentException("豆瓣反爬限制或页面结构改变，解析失败，请手动填写");
            }

            // 获取作者
            Element authorElement = doc.selectFirst("meta[property=book:author]");
            if (authorElement != null) {
                res.setAuthor(authorElement.attr("content"));
            } else {
                Element authorSpan = doc.selectFirst("#info span:contains(作者)");
                if (authorSpan != null && authorSpan.nextElementSibling() != null) {
                    res.setAuthor(authorSpan.nextElementSibling().text());
                }
            }

            // 获取页数
            Element pageSpan = doc.selectFirst("#info span.pl:contains(页数)");
            if (pageSpan != null && pageSpan.nextSibling() != null) {
                String pageText = pageSpan.nextSibling().toString().trim();
                try {
                    res.setTotalProgress(Integer.parseInt(pageText));
                } catch (NumberFormatException e) {
                    log.warn("解析豆瓣页数失败: {}", pageText);
                }
            }

        } catch (Exception e) {
            log.error("解析豆瓣链接失败: {}", url, e);
            throw new IllegalArgumentException("解析豆瓣链接失败，请检查链接是否正确或稍后重试");
        }
        return res;
    }

    @Override
    public ReadRecordEntity findByDoubanSubjectId(String subjectId) {
        if (StrUtil.isBlank(subjectId) || !subjectId.chars().allMatch(Character::isDigit)) {
            throw new IllegalArgumentException("豆瓣 subjectId 格式不正确");
        }
        Long userId = StpUtil.getLoginIdAsLong();
        ReadRecordEntity entity = (ReadRecordEntity) doubanSources.find(
                userId, DoubanSubjectUrl.parse("https://book.douban.com/subject/" + subjectId + "/"), false);
        if (entity != null) {
            entity.setFileId(images.find(userId, AttachmentBizType.READ_RECORD, entity.getId()));
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateCoverFileId(Long id, String fileId) {
        if (id == null || StrUtil.isBlank(fileId)) {
            throw new IllegalArgumentException("记录ID和封面文件ID不能为空");
        }
        Long userId = StpUtil.getLoginIdAsLong();
        boolean updated = this.lambdaUpdate()
                .eq(ReadRecordEntity::getId, id)
                .eq(ReadRecordEntity::getUserId, userId)
                .set(ReadRecordEntity::getUpdateUser, userId)
                .set(ReadRecordEntity::getUpdateTime, LocalDateTime.now())
                .update();
        if (!updated) {
            throw new IllegalArgumentException("阅读记录不存在或无权限");
        }
        images.replace(userId, AttachmentBizType.READ_RECORD, id, fileId);
    }

    private Runnable prepareCover(ReadRecordReq res, boolean required) {
        if (StrUtil.isBlank(res.getCoverImgUrl()) || StrUtil.isNotBlank(res.getFileId())) {
            return null;
        }
        try {
            var upload = fileService.prepareCover(res.getCoverImgUrl(), AttachmentBizType.READ_RECORD);
            return () -> res.setFileId(upload.get().getId());
        } catch (IllegalArgumentException e) {
            if (required) {
                throw e;
            }
            // 解析可保留书影信息，但不能把被拒绝的封面地址回填给客户端。
            res.setCoverImgUrl(null);
            log.warn("豆瓣封面来源被拒绝: {}", e.getMessage());
        } catch (Exception e) {
            if (required) {
                throw new IllegalStateException("封面图上传失败，请确认 MinIO 服务可用后重试", e);
            }
            log.warn("封面图上传 MinIO 失败，解析结果暂时保留原始 URL: {}", res.getCoverImgUrl(), e);
        }
        return null;
    }

    @Override
    public List<ReadRecordVO> listActive() {
        Long userId = StpUtil.getLoginIdAsLong();
        LambdaQueryWrapper<ReadRecordEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ReadRecordEntity::getUserId, userId);
        wrapper.in(
                ReadRecordEntity::getStatus, ProgressStatusEnum.NOT_STARTED, ProgressStatusEnum.IN_PROGRESS); // 想看, 在看
        wrapper.orderByDesc(ReadRecordEntity::getUpdateTime);

        List<ReadRecordEntity> entities = this.list(wrapper);
        images.fill(
                userId, AttachmentBizType.READ_RECORD, entities, ReadRecordEntity::getId, ReadRecordEntity::setFileId);
        List<ReadRecordVO> result = entities.stream()
                .map(entity -> {
                    ReadRecordVO vo = new ReadRecordVO();
                    BeanUtil.copyProperties(entity, vo);
                    vo.setId(String.valueOf(entity.getId()));
                    return vo;
                })
                .collect(Collectors.toList());
        works.fill(DoubanSubjectUrl.MediaType.BOOK, result);
        return result;
    }

    @Override
    public ReadRecordVO getVOById(Long id) {
        Long userId = StpUtil.getLoginIdAsLong();
        ReadRecordEntity entity = this.lambdaQuery()
                .eq(ReadRecordEntity::getId, id)
                .eq(ReadRecordEntity::getUserId, userId)
                .one();
        if (entity == null) {
            return null;
        }
        entity.setFileId(images.find(userId, AttachmentBizType.READ_RECORD, id));
        ReadRecordVO vo = new ReadRecordVO();
        BeanUtil.copyProperties(entity, vo);
        vo.setId(String.valueOf(entity.getId()));
        works.fill(DoubanSubjectUrl.MediaType.BOOK, List.of(vo));
        return vo;
    }
}
