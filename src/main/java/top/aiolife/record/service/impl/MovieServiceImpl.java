package top.aiolife.record.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.capture.service.DoubanSourceGuard;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.pojo.entity.BaseEntity;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.mapper.IMovieMapper;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.query.MovieQuery;
import top.aiolife.record.pojo.req.MovieReq;
import top.aiolife.record.pojo.vo.MovieVO;
import top.aiolife.record.service.CreativeWorkService;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.record.service.IMovieService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.util.DoubanSubjectUrl;

@Slf4j
@Service
@RequiredArgsConstructor
public class MovieServiceImpl extends ServiceImpl<IMovieMapper, MovieEntity> implements IMovieService {
    private static final JsonMapper MOVIE_JSON =
            JsonMapper.builderWithJackson2Defaults().build();

    private final IAttachmentService fileService;
    private final RecordImageService images;
    private final TransactionOperations transactions;

    @Autowired
    private CreativeWorkService works;

    @Autowired
    private DoubanSourceGuard doubanSources;

    @Override
    public Page<MovieVO> pageList(MovieQuery query) {
        Long userId = StpUtil.getLoginIdAsLong();
        LambdaQueryWrapper<MovieEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(MovieEntity::getUserId, userId);

        if (query.getType() != null) {
            wrapper.eq(MovieEntity::getType, query.getType());
        }
        if (query.getStatuses() != null && !query.getStatuses().isEmpty()) {
            wrapper.in(MovieEntity::getStatus, query.getStatuses());
        }
        if (StrUtil.isNotBlank(query.getTitle())) {
            wrapper.and(condition ->
                    IlikeQuery.anyOf(condition, query.getTitle(), MovieEntity::getTitle, MovieEntity::getDirector));
        }
        if (StrUtil.isNotBlank(query.getDirector())) {
            IlikeQuery.anyOf(wrapper, query.getDirector(), MovieEntity::getDirector);
        }
        IMovieMapper.filterRanking(wrapper, query.getRankingListId());
        IMovieMapper.applyPageOrder(wrapper, Boolean.TRUE.equals(query.getInProgressFirst()));

        query.validatePagination();
        Page<MovieEntity> page = new Page<>(query.getPage(), query.getPageSize());
        Page<MovieEntity> entityPage = this.page(page, wrapper);

        images.fill(
                userId, AttachmentBizType.MOVIE, entityPage.getRecords(), MovieEntity::getId, MovieEntity::setFileId);

        Page<MovieVO> voPage = new Page<>(entityPage.getCurrent(), entityPage.getSize(), entityPage.getTotal());

        List<MovieVO> voList = entityPage.getRecords().stream()
                .map(entity -> {
                    MovieVO vo = new MovieVO();
                    BeanUtil.copyProperties(entity, vo);
                    vo.setId(String.valueOf(entity.getId()));
                    return vo;
                })
                .collect(Collectors.toList());
        works.fill(DoubanSubjectUrl.MediaType.MOVIE, voList);
        voPage.setRecords(voList);

        return voPage;
    }

    @Override
    public Long saveRecord(MovieReq req) {
        Long userId = StpUtil.getLoginIdAsLong();
        var source = DoubanSourceGuard.optionalSubject(req.getUrl(), DoubanSubjectUrl.MediaType.MOVIE);
        if (source == null) {
            validateRating(req.getRating());
        }
        // 下载复用共享来源，个人附件与本条记录一起提交或回滚。
        Runnable cover = source == null ? prepareCover(req, true) : null;
        return transactions.execute(tx -> insertRecord(req, userId, source, cover));
    }

    private Long insertRecord(MovieReq req, Long userId, DoubanSubjectUrl.Subject source, Runnable cover) {
        if (source != null) {
            BaseEntity existing = doubanSources.lockExisting(userId, source);
            if (existing != null) {
                return existing.getId();
            }
            req.setUrl(source.canonicalUrl());
            validateRating(req.getRating());
        }
        if (cover != null) {
            cover.run();
        }
        MovieEntity entity = new MovieEntity();
        BeanUtil.copyProperties(req, entity);
        entity.setUserId(userId);
        entity.fillCreateCommonField(userId);

        if (entity.getStatus() == ProgressStatusEnum.IN_PROGRESS && entity.getStartDate() == null) {
            entity.setStartDate(LocalDate.now());
        }
        if (entity.getStatus() == ProgressStatusEnum.COMPLETED && entity.getFinishDate() == null) {
            entity.setFinishDate(LocalDate.now());
        }

        this.save(entity);
        images.replace(userId, AttachmentBizType.MOVIE, entity.getId(), req.getFileId());
        return entity.getId();
    }

    @Override
    public void updateRecord(MovieReq req) {
        Long userId = StpUtil.getLoginIdAsLong();
        Runnable cover = prepareUpdateCover(req, userId);
        transactions.executeWithoutResult(tx -> writeRecord(req, userId, cover));
    }

    private Runnable prepareUpdateCover(MovieReq req, Long userId) {
        if (req.hasFileId() || StrUtil.isBlank(req.getCoverImgUrl())) {
            return null;
        }
        // 下载前检查归属，下载完成后在写入事务中重新读取最新状态。
        var existing = owned(userId, req.getId());
        String url = req.hasField("url") ? req.getUrl() : existing.getUrl();
        if (DoubanSourceGuard.optionalSubject(url, DoubanSubjectUrl.MediaType.MOVIE) != null) {
            return null;
        }
        validateRating(req.getRating());
        return prepareCover(req, true);
    }

    private MovieEntity owned(Long userId, Long id) {
        MovieEntity existing = this.getById(id);
        if (existing == null || !existing.getUserId().equals(userId)) {
            throw new IllegalArgumentException("记录不存在或无权限");
        }
        return existing;
    }

    private void writeRecord(MovieReq req, Long userId, Runnable cover) {
        var existing = owned(userId, req.getId());
        String url = req.hasField("url") ? req.getUrl() : existing.getUrl();
        var source = DoubanSourceGuard.optionalSubject(url, DoubanSubjectUrl.MediaType.MOVIE);
        if (req.hasField("url") && source != null) {
            BaseEntity duplicate = doubanSources.lockExisting(userId, source);
            if (duplicate != null && !duplicate.getId().equals(req.getId())) {
                throw new IllegalArgumentException("该豆瓣条目已存在，不能重复关联");
            }
            req.setUrl(source.canonicalUrl());
        }
        validateRating(req.getRating());
        if (source == null && cover != null) {
            cover.run();
        }

        var entity = new MovieEntity();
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

        var wrapper = new LambdaUpdateWrapper<MovieEntity>()
                .eq(MovieEntity::getId, req.getId())
                .eq(MovieEntity::getUserId, userId)
                .set(req.hasField("director") && req.getDirector() == null, MovieEntity::getDirector, null)
                .set(req.hasField("url") && req.getUrl() == null, MovieEntity::getUrl, null)
                .set(req.hasField("startDate") && req.getStartDate() == null, MovieEntity::getStartDate, null)
                .set(req.hasField("finishDate") && req.getFinishDate() == null, MovieEntity::getFinishDate, null)
                .set(req.hasField("remark") && req.getRemark() == null, MovieEntity::getRemark, null);
        if (req.isRatingProvided()) {
            entity.setRating(null);
            wrapper.set(MovieEntity::getRating, req.getRating());
        }
        if (!this.update(entity, wrapper)) {
            throw new IllegalArgumentException("记录不存在或无权限");
        }
        if (req.hasFileId()) {
            images.replace(userId, AttachmentBizType.MOVIE, entity.getId(), req.getFileId());
        }
    }

    private void validateRating(Integer rating) {
        if (rating != null && (rating < 1 || rating > 5)) {
            throw new IllegalArgumentException("个人评分必须为 1-5 的整数");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRecord(Long id) {
        Long userId = StpUtil.getLoginIdAsLong();
        MovieEntity entity = this.getById(id);
        if (entity != null && entity.getUserId().equals(userId)) {
            images.delete(userId, AttachmentBizType.MOVIE, id);
            this.removeById(id);
        }
    }

    @Override
    public MovieReq parseDouban(String url) {
        return parseDouban(url, true);
    }

    @Override
    public MovieReq parseDoubanMetadata(String url) {
        return parseDouban(url, false);
    }

    private MovieReq parseDouban(String url, boolean includeCoverPreview) {
        var subject = DoubanSubjectUrl.parse(url);
        if (subject.mediaType() != DoubanSubjectUrl.MediaType.MOVIE) {
            throw new IllegalArgumentException("该地址不是豆瓣电影条目地址");
        }
        var work = works.resolve(
                subject,
                DoubanSubjectUrl.MediaType.MOVIE,
                StpUtil.getLoginIdAsLong(),
                () -> fetchDetails(subject),
                (target, details) -> {
                    target.setTitle(details.getTitle().strip());
                    target.setDirector(details.getDirector());
                    target.setCastNames(details.getCastNamesJson());
                    if (details.getCoverImgUrl() != null) {
                        target.setCoverUrl(details.getCoverImgUrl());
                    }
                    Integer total = details.getTotalProgress();
                    if (total != null && total <= 0) {
                        total = null;
                    }
                    boolean series = Integer.valueOf(2).equals(details.getType());
                    target.setKind(series ? "series" : "film");
                    target.setEpisodeCount(series ? total : null);
                    target.setDurationMinutes(series ? null : total);
                });
        var result = new MovieReq();
        result.setTitle(work.getTitle());
        result.setUrl(subject.canonicalUrl());
        result.setDirector(work.getDirector());
        result.setCoverImgUrl(includeCoverPreview ? works.cachedCoverPath(work) : null);
        if (includeCoverPreview && result.getCoverImgUrl() == null && work.getCoverUrl() != null) {
            result.setRetryCoverWorkId(work.getId());
        }
        boolean series = "series".equals(work.getKind());
        result.setType(series ? 2 : 1);
        result.setTotalProgress(series ? work.getEpisodeCount() : work.getDurationMinutes());
        return result;
    }

    @Override
    public void ensureDoubanCover(String url, long owner) {
        var subject = DoubanSubjectUrl.parse(url);
        var work = works.movieCoverSource(subject, () -> fetchDetails(subject).getCoverImgUrl());
        if (works.cachedCoverPath(work) == null) {
            works.retryCover(work.getId(), owner);
        }
    }

    private enum RexxarResult {
        SUCCESS,
        PERMISSION_REQUIRED,
        UNAVAILABLE
    }

    MovieReq fetchDetails(DoubanSubjectUrl.Subject subject) {
        String url = subject.canonicalUrl();
        boolean permissionRequired = false;
        for (String type : List.of("movie", "tv")) {
            MovieReq details = new MovieReq();
            details.setUrl(url);
            details.setType("tv".equals(type) ? 2 : 1);
            RexxarResult result = parseFromRexxarApi(subject.subjectId(), type, details);
            if (result == RexxarResult.SUCCESS) {
                log.info("Douban Rexxar API parse success: {}", details.getTitle());
                return details;
            }
            if (result == RexxarResult.PERMISSION_REQUIRED) {
                permissionRequired = true;
            }
        }

        MovieReq res = new MovieReq();
        res.setUrl(url);
        res.setType(1);
        try {
            String bid = RandomUtil.randomString(11);
            String mobileUrl = url.replace("movie.douban.com", "m.douban.com/movie");

            Document doc = Jsoup.connect(mobileUrl)
                    .userAgent(
                            "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1")
                    .header(
                            "Accept",
                            "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,image/apng,*/*;q=0.8")
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .header("Cache-Control", "no-cache")
                    .header("Referer", "https://m.douban.com/")
                    .header("Cookie", "bid=" + bid + ";")
                    .timeout(10000)
                    .get();

            if (doc.selectFirst("#info, .sub-meta, meta[property=og:type], script[type=application/ld+json]") == null) {
                throw new IllegalArgumentException("未取得豆瓣影视详情页");
            }

            parseFromJsonLd(doc, res);
            parseFromHtml(doc, res);
            if (StrUtil.isBlank(res.getTitle())) {
                throw new IllegalArgumentException("未取得豆瓣影视标题");
            }
            return res;
        } catch (Exception e) {
            log.warn("解析豆瓣影视详情页失败: {}", url, e);
            String message = permissionRequired ? "豆瓣限制了该条目的访问权限，可能需要登录后查看。请仅保存链接或手动填写信息。" : "解析豆瓣链接失败，请稍后再试或手动填写信息。";
            throw new IllegalArgumentException(message, e);
        }
    }

    @Override
    public MovieEntity findByDoubanSubjectId(String subjectId) {
        if (StrUtil.isBlank(subjectId) || !subjectId.chars().allMatch(Character::isDigit)) {
            throw new IllegalArgumentException("豆瓣 subjectId 格式不正确");
        }
        Long userId = StpUtil.getLoginIdAsLong();
        MovieEntity entity = (MovieEntity) doubanSources.find(
                userId, DoubanSubjectUrl.parse("https://movie.douban.com/subject/" + subjectId + "/"), false);
        if (entity != null) {
            entity.setFileId(images.find(userId, AttachmentBizType.MOVIE, entity.getId()));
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
                .eq(MovieEntity::getId, id)
                .eq(MovieEntity::getUserId, userId)
                .set(MovieEntity::getUpdateUser, userId)
                .set(MovieEntity::getUpdateTime, LocalDateTime.now())
                .update();
        if (!updated) {
            throw new IllegalArgumentException("观影记录不存在或无权限");
        }
        images.replace(userId, AttachmentBizType.MOVIE, id, fileId);
    }

    /**
     * 尝试从豆瓣 Rexxar API 获取结构化数据
     */
    private RexxarResult parseFromRexxarApi(String id, String type, MovieReq res) {
        try {
            String apiUrl = "https://m.douban.com/rexxar/api/v2/" + type + "/" + id;
            String jsonStr = Jsoup.connect(apiUrl)
                    .ignoreContentType(true)
                    .ignoreHttpErrors(true)
                    .userAgent(
                            "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1")
                    .header("Referer", "https://m.douban.com/movie/subject/" + id + "/")
                    .timeout(5000)
                    .execute()
                    .body();

            JsonNode root = MOVIE_JSON.readTree(jsonStr);
            if ("need_permission".equals(root.path("msg").asString(""))) {
                return RexxarResult.PERMISSION_REQUIRED;
            }
            if (root.path("code").asInt(0) == 404
                    || !root.hasNonNull("title")
                    || root.path("title").asString("").isBlank()) {
                return RexxarResult.UNAVAILABLE;
            }
            applyRexxarData(root, res);
            return RexxarResult.SUCCESS;
        } catch (Exception e) {
            log.warn("Douban Rexxar API parse failed for {}/{}: {}", type, id, e.getMessage());
            return RexxarResult.UNAVAILABLE;
        }
    }

    /**
     * 兼容豆瓣 Rexxar 不同版本的影视字段结构。
     */
    void applyRexxarData(JsonNode root, MovieReq res) {
        if (root.hasNonNull("title")) {
            res.setTitle(root.get("title").asString(""));
        }

        JsonNode pic = root.path("pic");
        JsonNode cover = root.path("cover");
        String coverUrl = firstText(
                pic.path("large"),
                pic.path("normal"),
                cover.path("image").path("large").path("url"),
                cover.path("image").path("normal").path("url"),
                root.path("cover_url"),
                cover.path("url"));
        if (StrUtil.isNotBlank(coverUrl)) {
            res.setCoverImgUrl(coverUrl);
        }

        if (root.has("directors")
                && root.get("directors").isArray()
                && root.get("directors").size() > 0) {
            res.setDirector(root.get("directors").get(0).get("name").asString(""));
        }

        readCast(root.path("actors"), res);
        // 时长或集数
        if (root.has("episodes_count") && root.get("episodes_count").asInt(0) > 0) {
            res.setTotalProgress(root.get("episodes_count").asInt(0));
            res.setType(2); // 电视剧
        } else if (!Integer.valueOf(2).equals(res.getType())
                && root.has("durations")
                && root.get("durations").isArray()
                && root.get("durations").size() > 0) {
            String durationStr = root.get("durations").get(0).asString("");
            Matcher m = Pattern.compile("(\\d+)").matcher(durationStr);
            if (m.find()) {
                res.setTotalProgress(Integer.parseInt(m.group(1)));
            }
        }
    }

    private void readCast(JsonNode people, MovieReq result) {
        if (!people.isArray()) {
            return;
        }
        var names = MOVIE_JSON.createArrayNode();
        for (var person : people) {
            String name = person.path("name").asString("").trim();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        if (!names.isEmpty()) {
            result.setCastNamesJson(names.toString());
        }
    }

    private String firstText(JsonNode... nodes) {
        for (JsonNode node : nodes) {
            if (node != null && node.isString() && StrUtil.isNotBlank(node.asString(""))) {
                return node.asString("");
            }
        }
        return null;
    }

    Runnable prepareCover(MovieReq res, boolean required) {
        if (StrUtil.isBlank(res.getCoverImgUrl()) || StrUtil.isNotBlank(res.getFileId())) {
            return null;
        }
        try {
            var upload = fileService.prepareCover(res.getCoverImgUrl(), AttachmentBizType.MOVIE);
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

    /**
     * 从 JSON-LD 数据中解析影视信息
     */
    private void parseFromJsonLd(Document doc, MovieReq res) {
        Element jsonLd = doc.selectFirst("script[type=application/ld+json]");
        if (jsonLd == null) {
            return;
        }
        try {
            JsonNode rootNode = MOVIE_JSON.readTree(jsonLd.data());

            readCast(rootNode.path("actor"), res);
            if ("TVSeries".equals(rootNode.path("@type").asString(""))) {
                res.setType(2);
            }
            if (rootNode.has("name") && StrUtil.isBlank(res.getTitle())) {
                res.setTitle(rootNode.get("name").asString(""));
            }
            if (rootNode.has("image") && StrUtil.isBlank(res.getCoverImgUrl())) {
                String imgUrl = rootNode.get("image").asString("");
                res.setCoverImgUrl(imgUrl.replace("s/public", "l/public").replace("s/pic", "l/pic"));
            }
            if (rootNode.has("director")) {
                JsonNode directors = rootNode.get("director");
                if (directors.isArray() && !directors.isEmpty() && StrUtil.isBlank(res.getDirector())) {
                    res.setDirector(directors.get(0).get("name").asString(""));
                }
            }
        } catch (Exception ex) {
            log.warn("解析 JSON-LD 失败", ex);
        }
    }

    /**
     * 从 HTML 标签中解析影视信息
     */
    private void parseFromHtml(Document doc, MovieReq res) {
        // 获取标题
        if (StrUtil.isBlank(res.getTitle())) {
            Element titleElement = doc.selectFirst("meta[property=og:title]");
            if (titleElement != null) {
                res.setTitle(titleElement.attr("content"));
            } else {
                Element h1 = doc.selectFirst("h1 span");
                if (h1 != null) {
                    res.setTitle(h1.text());
                } else {
                    // 兜底获取 title 标签
                    Element titleFallback = doc.selectFirst("title");
                    if (titleFallback != null) {
                        String titleText =
                                titleFallback.text().replace("(豆瓣)", "").trim();
                        if (!titleText.contains("302 Found") && !titleText.contains("豆瓣") && !titleText.isEmpty()) {
                            res.setTitle(titleText);
                        }
                    }
                }
            }
        }

        // 获取封面
        if (StrUtil.isBlank(res.getCoverImgUrl())) {
            Element imageElement = doc.selectFirst("meta[property=og:image]");
            String coverUrl = imageElement != null ? imageElement.attr("content") : null;
            if (StrUtil.isBlank(coverUrl)) {
                Element img = doc.selectFirst("#mainpic a img");
                coverUrl = img != null ? img.attr("src") : null;
            }
            if (StrUtil.isNotBlank(coverUrl)) {
                res.setCoverImgUrl(coverUrl.replace("s/public", "l/public").replace("s/pic", "l/pic"));
            }
        }

        // 获取导演
        if (StrUtil.isBlank(res.getDirector())) {
            Element directorElement = doc.selectFirst("meta[property=video:director]");
            if (directorElement != null) {
                res.setDirector(directorElement.attr("content"));
            } else {
                Element directorSpan = doc.selectFirst("#info span.attrs a");
                if (directorSpan != null) {
                    res.setDirector(directorSpan.text());
                }
            }
        }

        // 获取总集数/时长
        if (res.getTotalProgress() == null || res.getTotalProgress() == 0) {
            Element episodes = doc.selectFirst("#info span.pl:contains(集数)");
            Element meta = doc.selectFirst(".sub-meta");
            String summary = meta == null ? "" : meta.text();
            Matcher count = Pattern.compile("(\\d+)集").matcher(summary);
            if (episodes != null || count.find()) {
                res.setType(2);
                String value = episodes == null
                        ? count.group(1)
                        : episodes.nextSibling() == null
                                ? ""
                                : episodes.nextSibling().toString().trim();
                if (value.matches("[0-9]{1,8}")) {
                    res.setTotalProgress(Integer.parseInt(value));
                }
            } else if (!Integer.valueOf(2).equals(res.getType())) {
                Element runtime = doc.selectFirst("span[property=v:runtime]");
                Matcher minutes = Pattern.compile("片长(\\d+)分钟").matcher(summary);
                String value = runtime == null ? (minutes.find() ? minutes.group(1) : "") : runtime.attr("content");
                if (value.matches("[0-9]{1,8}")) {
                    res.setTotalProgress(Integer.parseInt(value));
                }
            }
        }
    }

    @Override
    public List<MovieVO> listActive() {
        Long userId = StpUtil.getLoginIdAsLong();
        LambdaQueryWrapper<MovieEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(MovieEntity::getUserId, userId);
        wrapper.in(MovieEntity::getStatus, ProgressStatusEnum.NOT_STARTED, ProgressStatusEnum.IN_PROGRESS); // 想看, 在看
        wrapper.orderByDesc(MovieEntity::getUpdateTime);

        List<MovieEntity> entities = this.list(wrapper);
        images.fill(userId, AttachmentBizType.MOVIE, entities, MovieEntity::getId, MovieEntity::setFileId);
        List<MovieVO> result = entities.stream()
                .map(entity -> {
                    MovieVO vo = new MovieVO();
                    BeanUtil.copyProperties(entity, vo);
                    vo.setId(String.valueOf(entity.getId()));
                    return vo;
                })
                .collect(Collectors.toList());
        works.fill(DoubanSubjectUrl.MediaType.MOVIE, result);
        return result;
    }

    @Override
    public MovieVO getVOById(Long id) {
        Long userId = StpUtil.getLoginIdAsLong();
        MovieEntity entity = this.lambdaQuery()
                .eq(MovieEntity::getId, id)
                .eq(MovieEntity::getUserId, userId)
                .one();
        if (entity == null) {
            return null;
        }
        entity.setFileId(images.find(userId, AttachmentBizType.MOVIE, id));
        MovieVO vo = new MovieVO();
        BeanUtil.copyProperties(entity, vo);
        vo.setId(String.valueOf(entity.getId()));
        works.fill(DoubanSubjectUrl.MediaType.MOVIE, List.of(vo));
        return vo;
    }
}
