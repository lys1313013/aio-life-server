package top.aiolife.statistics.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.statistics.mapper.StatisticViewMapper;
import top.aiolife.statistics.pojo.entity.StatisticViewEntity;
import top.aiolife.statistics.pojo.req.StatisticDefinitionReq;
import top.aiolife.statistics.pojo.vo.StatisticAdminVO;

/** 管理员保存的草稿与当前发布版隔离。使用修订号防止并发覆盖。 */
@Service
@RequiredArgsConstructor
public class StatisticViewService {
    private final StatisticViewMapper views;
    private final ObjectMapper json;

    private StatisticDefinition decode(String raw) {
        return StatisticDefinition.resolve(json.readValue(raw, StatisticDefinitionReq.class));
    }

    private StatisticAdminVO admin(StatisticViewEntity row) {
        var draft = decode(row.getDraft());
        return new StatisticAdminVO(
                row.getId(),
                row.getRevision(),
                row.getEnabled() == 1,
                row.getPublished() == null
                        || !draft.data().equals(decode(row.getPublished()).data()),
                draft.draft());
    }

    public List<StatisticAdminVO> list() {
        return views
                .selectList(Wrappers.<StatisticViewEntity>lambdaQuery().orderByDesc(StatisticViewEntity::getId))
                .stream()
                .map(this::admin)
                .toList();
    }

    List<StatisticDefinition> published() {
        return views
                .selectList(Wrappers.<StatisticViewEntity>lambdaQuery()
                        .eq(StatisticViewEntity::getEnabled, 1)
                        .orderByAsc(StatisticViewEntity::getId))
                .stream()
                .map(row -> decode(row.getPublished()))
                .toList();
    }

    record PublishedViews(Map<String, StatisticDefinition> definitions, Map<String, String> errors) {
        StatisticDefinition require(String code) {
            var definition = definitions.get(code);
            if (definition == null) {
                throw new IllegalArgumentException(errors.getOrDefault(code, UNAVAILABLE));
            }
            return definition;
        }
    }

    private static final String UNAVAILABLE = "数据源不存在或已下架，请重新选择";

    /** 只读取本批用到的发布版。单个失效定义由引用它的目标报告。 */
    PublishedViews publishedByCode(Set<String> codes) {
        var definitions = new HashMap<String, StatisticDefinition>();
        var errors = new HashMap<String, String>();
        if (!codes.isEmpty()) {
            var rows = views.selectList(Wrappers.<StatisticViewEntity>lambdaQuery()
                    .select(StatisticViewEntity::getCode, StatisticViewEntity::getPublished)
                    .eq(StatisticViewEntity::getEnabled, 1)
                    .in(StatisticViewEntity::getCode, codes));
            for (var row : rows) {
                try {
                    definitions.put(row.getCode(), decode(row.getPublished()));
                } catch (IllegalArgumentException error) {
                    errors.put(row.getCode(), error.getMessage());
                } catch (JacksonException error) {
                    errors.put(row.getCode(), "统计视图格式无效");
                }
            }
        }
        return new PublishedViews(definitions, errors);
    }

    StatisticDefinition published(String code) {
        var row = views.selectOne(Wrappers.<StatisticViewEntity>lambdaQuery()
                .eq(StatisticViewEntity::getCode, code)
                .eq(StatisticViewEntity::getEnabled, 1));
        if (row == null) {
            throw new IllegalArgumentException(UNAVAILABLE);
        }
        return decode(row.getPublished());
    }

    @Transactional
    public StatisticAdminVO create(long user, StatisticDefinitionReq request) {
        StatisticDefinition.resolve(request).validateMeasures();
        var row = new StatisticViewEntity();
        row.fillCreateCommonField(user);
        row.setCode(request.code());
        row.setDraft(json.writeValueAsString(request));
        row.setRevision(1);
        row.setEnabled(0);
        try {
            views.insert(row);
        } catch (DuplicateKeyException error) {
            throw new IllegalArgumentException("标识符已使用，请更换");
        }
        return admin(row);
    }

    @Transactional
    public StatisticAdminVO save(long user, long id, int revision, StatisticDefinitionReq request) {
        var row = require(id);
        if (!row.getCode().equals(request.code())) {
            throw new IllegalArgumentException("已保存的标识符不可更改，请复制为新视图");
        }
        StatisticDefinition.resolve(request).validateMeasures();
        row.setDraft(json.writeValueAsString(request));
        return persist(user, row, revision);
    }

    @Transactional
    public StatisticAdminVO enable(long user, long id, int revision, boolean enabled) {
        var row = require(id);
        if (enabled) {
            var definition = decode(row.getDraft());
            definition.validateMeasures();
            var next = definition.data();
            if (row.getPublished() != null) {
                var live = decode(row.getPublished()).data();
                if (!live.source().equals(next.source())
                        || !live.dateField().equals(next.dateField())
                        || !live.filters().equals(next.filters())) {
                    throw new IllegalArgumentException("主表、日期或固定条件变化会改写历史口径，请复制并使用新标识符");
                }
            }
            row.setPublished(row.getDraft());
        }
        row.setEnabled(enabled ? 1 : 0);
        return persist(user, row, revision);
    }

    private StatisticViewEntity require(long id) {
        var row = views.selectById(id);
        if (row == null) {
            throw new IllegalArgumentException("视图不存在");
        }
        return row;
    }

    private StatisticAdminVO persist(long user, StatisticViewEntity row, int revision) {
        if (revision != row.getRevision()) {
            throw new IllegalArgumentException("配置已更新，请重新加载后再试");
        }
        row.fillUpdateCommonField(user);
        row.setRevision(revision + 1);
        if (views.update(
                        row,
                        Wrappers.<StatisticViewEntity>lambdaUpdate()
                                .eq(StatisticViewEntity::getId, row.getId())
                                .eq(StatisticViewEntity::getRevision, revision))
                != 1) {
            throw new IllegalArgumentException("配置已更新，请重新加载后再试");
        }
        return admin(row);
    }
}
