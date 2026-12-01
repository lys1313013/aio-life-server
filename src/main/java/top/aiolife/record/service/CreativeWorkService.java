package top.aiolife.record.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.jspecify.annotations.Nullable;
import top.aiolife.core.util.FileContentPolicy;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.mapper.CreativeWorkMapper;
import top.aiolife.record.mapper.CreativeWorkMapper.Source;
import top.aiolife.record.mapper.ExternalResourceMapper;
import top.aiolife.record.mapper.RankingListItemMapper;
import top.aiolife.record.mapper.RankingListMapper;
import top.aiolife.record.pojo.entity.CreativeWorkEntity;
import top.aiolife.record.pojo.entity.ExternalResourceEntity;
import top.aiolife.record.pojo.vo.RankedWorkView;
import top.aiolife.record.pojo.vo.RankingBadgeVO;
import top.aiolife.record.pojo.vo.RankingOptionVO;
import top.aiolife.record.pojo.vo.Top250ItemVO;
import top.aiolife.record.util.DoubanSubjectUrl.MediaType;
import top.aiolife.record.util.DoubanSubjectUrl.Subject;
import top.aiolife.system.mapper.StorageObjectMapper;

@Service
@Slf4j
@RequiredArgsConstructor
public class CreativeWorkService {
    private final CreativeWorkMapper works;
    private final RankingListMapper lists;
    private final RankingListItemMapper items;
    private final ExternalResourceService images;
    private final ExternalResourceMapper sources;
    private final StorageObjectMapper objects;
    private final MinioUtil minio;

    public List<RankingOptionVO> rankings(String media) {
        if (!List.of("movie", "book").contains(media)) throw new IllegalArgumentException("榜单类型无效");
        return lists.options(media);
    }

    public List<Top250ItemVO> top250(String media, long listId, long owner) {
        var rows = items.top250(media, listId, owner);
        for (var row : rows) {
            if (row.getCoverHash() != null) {
                row.setCoverPath(minio.getPublicImageUrl(row.getCoverHash(), row.getCoverContentType()));
            }
        }
        return rows;
    }

    private Long ensureSubject(Subject subject, MediaType expected) {
        if (subject.mediaType() != expected) throw new IllegalArgumentException("条目与记录类型不一致");
        if (subject.subjectId().length() > 255) throw new IllegalArgumentException("外部条目ID过长");
        boolean book = expected == MediaType.BOOK;
        String type = expected.resourceType();
        var work = works.findSubject(type, subject.subjectId());
        if (work == null) {
            works.register(IdWorker.getId(), type, subject.subjectId(), book ? "book" : "film");
            work = works.findSubject(type, subject.subjectId());
        }
        return work.getId();
    }

    /** 首次解析按作品行锁串行化。个人记录、导入表格及采集草稿均不能写入共享详情。 */
    @Transactional
    public CreativeWorkEntity resolve(Subject subject, MediaType expected, @Nullable Long owner, Consumer<CreativeWorkEntity> fetch) {
        long id = ensureSubject(subject, expected);
        var work = works.selectById(id);
        if (work.getMetadataReadyTime() != null) return work;
        work = works.lock(id);
        if (work.getMetadataReadyTime() != null) return work;
        fetch.accept(work);
        var type = imageType(work);
        if (work.getCoverUrl() != null) {
            try {
                images.identity(work.getCoverUrl(), type);
            } catch (IllegalArgumentException unsupported) {
                work.setCoverUrl(null);
            }
        }
        work.setMetadataReadyTime(LocalDateTime.now());
        work.setUpdateTime(work.getMetadataReadyTime());
        works.updateById(work);
        if (owner != null && work.getCoverUrl() != null) {
            try {
                images.image(work.getCoverUrl(), type, owner);
            } catch (RuntimeException failure) {
                log.warn("作品 {} 封面暂不可用", id);
            }
        }
        return work;
    }

    /** 作品仅由豆瓣详情、公开榜单或预登记写入。预登记以条目 ID 占位。 */
    public Map<String, String> doubanTitles(MediaType media, List<String> subjectIds) {
        if (subjectIds.isEmpty()) return Map.of();
        var subjects = subjectIds.stream().map(id -> new Source("douban", id)).toList();
        return works.findSources(media.resourceType(), subjects).stream()
                .filter(work -> work.getMetadataReadyTime() != null || !work.getExternalKey().equals(work.getTitle()))
                .collect(Collectors.toMap(CreativeWorkEntity::getExternalKey, CreativeWorkEntity::getTitle));
    }

    /** 补图只写共享封面来源，保留已经解析的作品资料和个人观影字段。 */
    @Transactional
    public CreativeWorkEntity movieCoverSource(Subject subject, Supplier<String> fetchCover) {
        long id = ensureSubject(subject, MediaType.MOVIE);
        var work = works.lock(id);
        if (work.getCoverUrl() == null) {
            String url = fetchCover.get();
            images.identity(url, AttachmentBizType.MOVIE);
            work.setCoverUrl(url);
            work.setUpdateTime(LocalDateTime.now());
            works.updateById(work);
        }
        return work;
    }

    public boolean detailsReady(Subject subject) {
        var work = works.findSubject(subject.mediaType().resourceType(), subject.subjectId());
        return work != null && work.getMetadataReadyTime() != null;
    }

    private static String coverPath(CreativeWorkEntity work) {
        return work.getCoverUrl() == null ? null : "/creative-works/" + work.getId() + "/cover";
    }

    private static AttachmentBizType imageType(CreativeWorkEntity work) {
        return "book".equals(work.getKind()) ? AttachmentBizType.READ_RECORD : AttachmentBizType.MOVIE;
    }

    private ExternalResourceEntity coverKey(CreativeWorkEntity work) {
        if (work == null || work.getCoverUrl() == null) return null;
        try {
            return images.identity(work.getCoverUrl(), imageType(work));
        } catch (IllegalArgumentException unsupported) {
            return null;
        }
    }

    private Long cachedObject(CreativeWorkEntity work) {
        var key = coverKey(work);
        if (key == null) return null;
        var source = sources.identity(key);
        return source == null ? null : source.getStorageObjectId();
    }

    public String cachedCoverPath(CreativeWorkEntity work) {
        return cachedObject(work) == null ? null : coverPath(work);
    }

    public void retryCover(long id, long owner) {
        var work = works.selectById(id);
        if (work == null || work.getCoverUrl() == null) throw new IllegalArgumentException("作品缺少封面来源");
        images.image(work.getCoverUrl(), imageType(work), owner);
    }

    public void writeCover(long id, HttpServletResponse response) {
        writeCover(id, response, null);
    }

    /** 榜单按可见范围加载封面，首次读取复用已登记来源和共享下载缓存。 */
    public void writeCover(long id, HttpServletResponse response, Long loadForUser) {
        response.setHeader("Cache-Control", "private, no-store");
        var work = works.selectById(id);
        var objectId = cachedObject(work);
        if (objectId == null && loadForUser != null && work != null && work.getCoverUrl() != null) {
            objectId = images.image(work.getCoverUrl(), imageType(work), loadForUser).getStorageObjectId();
        }
        var object = objectId == null ? null : objects.selectById(objectId);
        if (object == null) {
            response.setStatus(404);
            return;
        }
        try (var stream = minio.getFile(object.getBucket(), object.getObjectKey())) {
            response.setContentLengthLong(object.getFileSize());
            FileContentPolicy.writeResponse(stream, response, "cover", false, object.getContentType());
        } catch (Exception unavailable) {
            response.setStatus(404);
        }
    }

    public Set<String> cachedMovieSubjects(List<Source> subjects) {
        var matched = works.findSources(MediaType.MOVIE.resourceType(), subjects);
        var ready = readyCoverIds(coverKeys(matched));
        return matched.stream().filter(work -> ready.contains(work.getId()))
                .map(CreativeWorkEntity::getExternalKey).collect(Collectors.toSet());
    }

    private Map<Long, ExternalResourceEntity> coverKeys(List<CreativeWorkEntity> matched) {
        var keys = new HashMap<Long, ExternalResourceEntity>();
        for (var work : matched) {
            var key = coverKey(work);
            if (key != null) keys.put(work.getId(), key);
        }
        return keys;
    }

    private Set<Long> readyCoverIds(Map<Long, ExternalResourceEntity> keys) {
        return keys.isEmpty() ? Set.of() : Set.copyOf(sources.readyWorks(keys));
    }

    public void fill(MediaType media, List<? extends RankedWorkView> records) {
        var identities = records.stream().filter(record -> record.getExternalKey() != null)
                .map(record -> new Source(record.getPlatform(), record.getExternalKey()))
                .collect(Collectors.toSet());
        if (identities.isEmpty()) return;
        var matched = works.findSources(media.resourceType(), identities);
        if (matched.isEmpty()) return;
        Map<Source, Long> workBySource = matched.stream().collect(Collectors.toMap(
                work -> new Source(work.getPlatform(), work.getExternalKey()), CreativeWorkEntity::getId));
        var ids = workBySource.values();
        var byWork = items.badges(ids).stream().collect(Collectors.groupingBy(RankingBadgeVO::getCreativeWorkId));
        var keys = coverKeys(matched);
        var ready = readyCoverIds(keys);
        for (var record : records) {
            Long id = workBySource.get(new Source(record.getPlatform(), record.getExternalKey()));
            if (id == null) continue;
            record.setCreativeWorkId(id);
            record.setRankings(byWork.getOrDefault(id, List.of()));
            if (keys.containsKey(id)) {
                if (ready.contains(id)) record.setCoverImgUrl("/creative-works/" + id + "/cover");
                else record.setRetryCoverWorkId(id);
            }
        }
    }
}
