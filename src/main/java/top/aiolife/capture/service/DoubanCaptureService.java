package top.aiolife.capture.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.core.pojo.entity.BaseEntity;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.mapper.IMovieMapper;
import top.aiolife.record.mapper.ReadRecordMapper;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.service.CreativeWorkService;
import top.aiolife.record.service.IMovieService;
import top.aiolife.record.service.IReadRecordService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.util.DoubanSubjectUrl;

import static top.aiolife.capture.service.CaptureValues.bad;
import static top.aiolife.capture.service.CaptureValues.choice;
import static top.aiolife.capture.service.CaptureValues.conflict;
import static top.aiolife.capture.service.CaptureValues.fields;
import static top.aiolife.capture.service.CaptureValues.id;
import static top.aiolife.capture.service.CaptureValues.integer;
import static top.aiolife.capture.service.CaptureValues.missing;
import static top.aiolife.capture.service.CaptureValues.object;
import static top.aiolife.capture.service.CaptureValues.text;

@Service
@RequiredArgsConstructor
public class DoubanCaptureService {
    private final IReadRecordService reads;
    private final IMovieService movies;
    private final ReadRecordMapper readMapper;
    private final IMovieMapper movieMapper;
    private final CaptureSecurity access;
    private final DoubanSourceGuard sources;
    private final CaptureRequests requests;
    private final ObjectMapper json;
    private final DoubanSyncCoverService syncCovers;
    private final RecordImageService images;
    private final CreativeWorkService works;
    private final DistributedLockExecutor locks;
    private final TransactionOperations transactions;
    private static final String[] EDITABLE = {
        "title",
        "author",
        "director",
        "type",
        "totalProgress",
        "currentProgress",
        "status",
        "remark",
        "rating",
        "fileId"
    };

    public JsonNode preview(long user, ObjectNode request) {
        fields(request, "url", "metadata");
        var subject = subject(request);
        ObjectNode draft = json.createObjectNode();
        draft.put("url", subject.canonicalUrl());
        draft.put("subjectId", subject.subjectId());
        draft.put("mediaType", kind(subject));
        ObjectNode metadata =
                request.hasNonNull("metadata") ? object(request.get("metadata"), "metadata") : json.createObjectNode();
        fields(metadata, "title", "author", "director", "type", "totalProgress", "coverImgUrl");
        var warnings = json.createArrayNode();
        if (!metadata.hasNonNull("title") || metadata.path("title").asString("").isBlank()) {
            try {
                Object parsed = book(subject)
                        ? reads.parseDoubanMetadata(subject.canonicalUrl())
                        : movies.parseDoubanMetadata(subject.canonicalUrl());
                JsonNode data = json.valueToTree(parsed);
                for (String k : new String[] {"title", "author", "director", "type", "totalProgress", "coverImgUrl"}) {
                    if (data.hasNonNull(k)) {
                        draft.set(k, data.get(k));
                    }
                }
            } catch (RuntimeException e) {
                warnings.add("豆瓣元数据补充失败，请手动补齐标题等字段");
            }
        }
        metadata.properties().forEach(e -> {
            if (!e.getValue().isNull()) {
                draft.set(e.getKey(), e.getValue());
            }
        });
        if (!draft.has("type")) {
            draft.put("type", 1);
        }
        draft.put("status", "not_started");
        draft.put("currentProgress", 0);
        var result = json.createObjectNode();
        result.set("draft", draft);
        result.set("warnings", warnings);
        BaseEntity found = sources.find(user, subject, false);
        result.set("existing", found == null ? json.nullNode() : existingView(found));
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public JsonNode commit(long user, ObjectNode request) {
        fields(request, "url", "idempotencyKey", "action", "existingId", "version", "fields");
        var subject = subject(request);
        String action = choice(request, "action", Set.of("create", "update"));
        ObjectNode patch = object(request.path("fields"), "fields");
        fields(patch, EDITABLE);
        for (String key : Set.of("title", "type", "status", "currentProgress", "totalProgress")) {
            if (patch.path(key).isNull()) {
                throw bad(key + "不可为 null");
            }
        }
        var key = requests.begin(user, "douban", request);
        JsonNode replay = requests.replay(key);
        if (replay != null) {
            return replay;
        }
        BaseEntity found = sources.lockExisting(user, subject);
        if (found != null) {
            found = book(subject)
                    ? readMapper.captureLockOwned(user, found.getId())
                    : movieMapper.captureLockOwned(user, found.getId());
        }
        if (found != null && "create".equals(action)) {
            return requests.finish(key, result(subject, found, "existing"));
        }
        if ("update".equals(action)) {
            if (found == null || !found.getId().equals(id(request, "existingId", true))) {
                throw missing();
            }
            if (!version(found).equals(text(request, "version", true, 64))) {
                throw conflict("记录已变化，请重新预览");
            }
        }
        ObjectNode merged = found == null ? json.createObjectNode() : recordFields(found);
        patch.properties().forEach(e -> merged.set(e.getKey(), e.getValue()));
        String title = text(merged, "title", true, 255);
        int type = integer(merged, "type", 1, book(subject) ? 1 : 5);
        String status = merged.hasNonNull("status")
                ? choice(merged, "status", Set.of("not_started", "in_progress", "completed", "on_hold"))
                : "not_started";
        int current = merged.hasNonNull("currentProgress") ? integer(merged, "currentProgress", 0, 1000000) : 0;
        int total = merged.hasNonNull("totalProgress") ? integer(merged, "totalProgress", 0, 1000000) : 0;
        if (total > 0 && current > total) {
            throw bad("当前进度不能超过总进度");
        }
        text(merged, "remark", false, 1000);
        text(merged, book(subject) ? "author" : "director", false, 100);
        if (book(subject) && patch.has("rating")) {
            throw bad("书籍不支持个人影视评分");
        }
        if (merged.hasNonNull("rating")) {
            integer(merged, "rating", 1, 5);
        }
        boolean updateCover = patch.has("fileId");
        String file = updateCover
                ? access.fileId(user, patch, book(subject) ? AttachmentBizType.READ_RECORD : AttachmentBizType.MOVIE)
                : null;
        boolean updateStatus = found == null || patch.has("status");
        if (book(subject)) {
            ReadRecordEntity entity = found == null ? new ReadRecordEntity() : (ReadRecordEntity) found;
            if (patch.has("title")) {
                entity.setTitle(title);
            }
            entity.setType(type);
            if (found == null) {
                entity.setUrl(subject.canonicalUrl());
            }
            entity.setStatus(ProgressStatusEnum.fromCode(status));
            entity.setCurrentProgress(current);
            entity.setTotalProgress(total);
            if (patch.has("author")) {
                entity.setAuthor(text(patch, "author", false, 100));
            }
            if (patch.has("remark")) {
                entity.setRemark(text(patch, "remark", false, 1000));
            }
            entity.setUserId(user);
            if (updateStatus && entity.getStatus() == ProgressStatusEnum.IN_PROGRESS && entity.getStartDate() == null) {
                entity.setStartDate(LocalDate.now());
            }
            if (updateStatus && entity.getStatus() == ProgressStatusEnum.COMPLETED && entity.getFinishDate() == null) {
                entity.setFinishDate(LocalDate.now());
            }
            if (found == null) {
                entity.fillCreateCommonField(user);
                readMapper.insert(entity);
            } else {
                entity.fillUpdateCommonField(user);
                var w = new LambdaUpdateWrapper<ReadRecordEntity>()
                        .eq(ReadRecordEntity::getId, entity.getId())
                        .eq(ReadRecordEntity::getUserId, user)
                        .set(patch.path("remark").isNull(), ReadRecordEntity::getRemark, null)
                        .set(patch.path("author").isNull(), ReadRecordEntity::getAuthor, null);
                readMapper.update(entity, w);
            }
            if (updateCover) {
                images.replace(user, AttachmentBizType.READ_RECORD, entity.getId(), file);
            }
            return requests.finish(key, result(subject, entity, found == null ? "created" : "updated"));
        }
        MovieEntity entity = found == null ? new MovieEntity() : (MovieEntity) found;
        if (patch.has("title")) {
            entity.setTitle(title);
        }
        entity.setType(type);
        if (found == null) {
            entity.setUrl(subject.canonicalUrl());
        }
        entity.setStatus(ProgressStatusEnum.fromCode(status));
        entity.setCurrentProgress(current);
        entity.setTotalProgress(total);
        if (patch.has("director")) {
            entity.setDirector(text(patch, "director", false, 100));
        }
        if (patch.has("remark")) {
            entity.setRemark(text(patch, "remark", false, 1000));
        }
        if (patch.has("rating")) {
            entity.setRating(patch.hasNonNull("rating") ? patch.get("rating").intValue() : null);
        }
        entity.setUserId(user);
        if (updateStatus && entity.getStatus() == ProgressStatusEnum.IN_PROGRESS && entity.getStartDate() == null) {
            entity.setStartDate(LocalDate.now());
        }
        if (updateStatus && entity.getStatus() == ProgressStatusEnum.COMPLETED && entity.getFinishDate() == null) {
            entity.setFinishDate(LocalDate.now());
        }
        if (found == null) {
            entity.fillCreateCommonField(user);
            movieMapper.insert(entity);
        } else {
            entity.fillUpdateCommonField(user);
            var w = new LambdaUpdateWrapper<MovieEntity>()
                    .eq(MovieEntity::getId, entity.getId())
                    .eq(MovieEntity::getUserId, user)
                    .set(patch.path("rating").isNull(), MovieEntity::getRating, null)
                    .set(patch.path("remark").isNull(), MovieEntity::getRemark, null)
                    .set(patch.path("director").isNull(), MovieEntity::getDirector, null);
            movieMapper.update(entity, w);
        }
        if (updateCover) {
            images.replace(user, AttachmentBizType.MOVIE, entity.getId(), file);
        }
        return requests.finish(key, result(subject, entity, found == null ? "created" : "updated"));
    }

    /** 豆瓣原生标记确认成功后的原子状态同步；绝不以页面元数据覆盖已有个人记录。 */
    public JsonNode sync(long user, ObjectNode request) {
        fields(request, "url", "idempotencyKey", "status", "metadata");
        var subject = DoubanSubjectUrl.parse(text(request, "url", true, 2048));
        if (book(subject)) {
            throw bad("原生标记同步仅支持豆瓣影视条目");
        }
        String status = choice(request, "status", Set.of("not_started", "completed", "removed"));
        ObjectNode metadata =
                request.hasNonNull("metadata") ? object(request.get("metadata"), "metadata") : json.createObjectNode();
        fields(metadata, "title", "director", "type", "totalProgress", "coverImgUrl");
        var attempt = requests.reserve(user, "douban-native-sync", request);
        JsonNode replay = requests.replay(attempt);
        if (replay != null) {
            return replay;
        }

        try {
            String key = "capture:douban:sync:" + user + ":" + subject.subjectId();
            return locks.inOrder(key, () -> {
                var warnings = json.createArrayNode();
                MovieEntity prepared = !"removed".equals(status) && sources.previewExisting(user, subject) == null
                        ? prepareMovie(user, subject, status, metadata, warnings)
                        : null;
                return transactions.execute(tx -> {
                    requests.bind(attempt);
                    return writeSync(user, subject, status, prepared, warnings, attempt);
                });
            });
        } finally {
            requests.releaseUnbound(attempt);
        }
    }

    private JsonNode writeSync(
            long user,
            DoubanSubjectUrl.Subject subject,
            String status,
            MovieEntity prepared,
            ArrayNode warnings,
            CaptureRequests.Attempt attempt) {
        MovieEntity movie = (MovieEntity) sources.lockExisting(user, subject);
        if ("removed".equals(status)) {
            if (movie != null) {
                // 使用既有逻辑删除语义，保留原行和个人数据，不删除其他用户或封面文件。
                int removed = movieMapper.delete(new LambdaQueryWrapper<MovieEntity>()
                        .eq(MovieEntity::getId, movie.getId())
                        .eq(MovieEntity::getUserId, user));
                if (removed != 1) {
                    throw conflict("观影记录已变化，请重新同步");
                }
            }
            ObjectNode result = json.createObjectNode();
            if (movie == null) {
                result.putNull("id");
            } else {
                result.put("id", movie.getId().toString());
            }
            result.put("mediaType", "movie");
            result.put("operation", movie == null ? "absent" : "deleted");
            result.put("status", status);
            return requests.finish(attempt, result);
        }
        ProgressStatusEnum target = ProgressStatusEnum.fromCode(status);
        String operation;
        if (movie != null && prepared != null) {
            // 其他录入入口抢先建档时只更新状态，保留个人封面。
            if (prepared.getFileId() != null) {
                images.discardUnbound(user, AttachmentBizType.MOVIE, prepared.getFileId());
            }
            warnings.removeAll();
        }
        if (movie != null && movie.getStatus() == target) {
            // 相同标记不重写进度或时间，也不重新解析页面、下载封面。
            operation = "unchanged";
        } else if (movie != null) {
            Integer progress = target == ProgressStatusEnum.NOT_STARTED ? 0 : movie.getCurrentProgress();
            if (target == ProgressStatusEnum.COMPLETED
                    && movie.getTotalProgress() != null
                    && movie.getTotalProgress() > 0) {
                progress = movie.getTotalProgress();
            }
            LocalDate finished = target == ProgressStatusEnum.COMPLETED ? LocalDate.now() : null;
            var update = new LambdaUpdateWrapper<MovieEntity>()
                    .eq(MovieEntity::getId, movie.getId())
                    .eq(MovieEntity::getUserId, user)
                    .set(MovieEntity::getStatus, target)
                    .set(MovieEntity::getCurrentProgress, progress)
                    .set(MovieEntity::getFinishDate, finished)
                    .set(MovieEntity::getUpdateUser, user)
                    .set(MovieEntity::getUpdateTime, LocalDateTime.now());
            if (movieMapper.update(null, update) != 1) {
                throw conflict("观影记录已变化，请重新同步");
            }
            // startDate保留历史开始日期；标题、类型、总进度、封面、评分及备注不参与更新。
            operation = "updated";
        } else {
            // 预查有记录但写入时已移除，不能用旧请求重新创建。
            if (prepared == null) {
                throw conflict("观影记录已变化，请重新同步");
            }
            movie = prepared;
            movie.fillCreateCommonField(user);
            movieMapper.insert(movie);
            images.replace(user, AttachmentBizType.MOVIE, movie.getId(), movie.getFileId());
            operation = "created";
        }
        ObjectNode result = json.createObjectNode();
        result.put("id", movie.getId().toString());
        result.put("mediaType", "movie");
        result.put("operation", operation);
        result.put("status", status);
        if (!warnings.isEmpty()) {
            result.set("warnings", warnings);
        }
        return requests.finish(attempt, result);
    }

    private MovieEntity prepareMovie(
            long user, DoubanSubjectUrl.Subject subject, String status, ObjectNode metadata, ArrayNode warnings) {
        var target = ProgressStatusEnum.fromCode(status);
        ObjectNode draft = metadata.deepCopy();
        if (!draft.hasNonNull("title") || draft.path("title").asString("").isBlank()) {
            try {
                JsonNode parsed = json.valueToTree(movies.parseDoubanMetadata(subject.canonicalUrl()));
                for (String field : new String[] {"title", "director", "type", "totalProgress", "coverImgUrl"}) {
                    if ((!draft.hasNonNull(field)
                                    || draft.path(field).asString("").isBlank())
                            && parsed.hasNonNull(field)) {
                        draft.set(field, parsed.get(field));
                    }
                }
            } catch (RuntimeException error) {
                warnings.add("影片元数据补充失败，请检查页面提取的信息");
            }
        }
        var movie = new MovieEntity();
        movie.setUserId(user);
        movie.setUrl(subject.canonicalUrl());
        movie.setTitle(text(draft, "title", true, 255));
        movie.setDirector(text(draft, "director", false, 100));
        movie.setType(draft.hasNonNull("type") ? integer(draft, "type", 1, 5) : 1);
        int total = draft.hasNonNull("totalProgress") ? integer(draft, "totalProgress", 0, 1000000) : 0;
        movie.setTotalProgress(total);
        movie.setStatus(target);
        movie.setCurrentProgress(target == ProgressStatusEnum.COMPLETED && total > 0 ? total : 0);
        if (target == ProgressStatusEnum.COMPLETED) {
            movie.setFinishDate(LocalDate.now());
        }
        String cover = text(draft, "coverImgUrl", false, 2048);
        if (cover != null && !cover.isBlank() && !works.detailsReady(subject)) {
            try {
                movie.setFileId(syncCovers.upload(user, cover));
            } catch (RuntimeException error) {
                warnings.add("状态已同步，封面暂不可用，可稍后在观影记录中补充");
            }
        } else {
            warnings.add("状态已同步，页面未提供可用封面");
        }
        return movie;
    }

    private DoubanSubjectUrl.Subject subject(JsonNode req) {
        return DoubanSubjectUrl.parse(text(req, "url", true, 2048));
    }

    private boolean book(DoubanSubjectUrl.Subject s) {
        return s.mediaType() == DoubanSubjectUrl.MediaType.BOOK;
    }

    private String kind(DoubanSubjectUrl.Subject s) {
        return book(s) ? "book" : "movie";
    }

    private ObjectNode recordFields(BaseEntity e) {
        fillImage(e);
        JsonNode n = json.valueToTree(e);
        ObjectNode out = json.createObjectNode();
        for (String k : EDITABLE) {
            if (n.has(k)) {
                out.set(k, n.get(k));
            }
        }
        out.set("url", n.path("url"));
        return out;
    }

    private String version(BaseEntity e) {
        fillImage(e);
        return requests.hash(json.valueToTree(e));
    }

    private void fillImage(BaseEntity entity) {
        if (entity instanceof MovieEntity movie) {
            movie.setFileId(images.find(movie.getUserId(), AttachmentBizType.MOVIE, movie.getId()));
        } else if (entity instanceof ReadRecordEntity read) {
            read.setFileId(images.find(read.getUserId(), AttachmentBizType.READ_RECORD, read.getId()));
        }
    }

    private ObjectNode existingView(BaseEntity e) {
        var out = json.createObjectNode();
        out.put("id", e.getId().toString());
        out.put("version", version(e));
        out.set("fields", recordFields(e));
        return out;
    }

    private ObjectNode result(DoubanSubjectUrl.Subject s, BaseEntity e, String operation) {
        // 数据库默认值（如未知总进度0）与秒级审计时间必须参与最终版本，避免刚创建的版本立即过期。
        e = book(s) ? readMapper.selectById(e.getId()) : movieMapper.selectById(e.getId());
        var out = json.createObjectNode();
        out.put("id", e.getId().toString());
        out.put("mediaType", kind(s));
        out.put("operation", operation);
        out.put("version", version(e));
        return out;
    }
}
