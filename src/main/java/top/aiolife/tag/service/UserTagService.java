package top.aiolife.tag.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.id.IdCodec;
import top.aiolife.tag.mapper.UserTagMapper;
import top.aiolife.tag.pojo.entity.UserTagEntity;
import top.aiolife.tag.pojo.req.UserTagCreateReq;
import top.aiolife.tag.pojo.req.UserTagUpdateReq;
import top.aiolife.tag.pojo.vo.UserTagVO;

@Service
public class UserTagService {
    private final UserTagMapper tags;
    private final Map<String, TagUsage> usages;

    public UserTagService(UserTagMapper tags, List<TagUsage> usages) {
        this.tags = tags;
        this.usages = usages.stream().collect(Collectors.toUnmodifiableMap(TagUsage::business, Function.identity()));
    }

    private void requireBusiness(String biz) {
        if (!usages.containsKey(biz)) {
            throw invalid("业务尚未接入标签");
        }
    }

    public List<UserTagVO> list(long uid, String biz) {
        requireBusiness(biz);
        return tags.scoped(uid, biz, null, false).stream()
                .map(UserTagService::view)
                .toList();
    }

    public Map<Long, UserTagEntity> resolve(long uid, String biz, List<Long> ids, boolean lock) {
        requireBusiness(biz);
        if (ids.isEmpty()) {
            return Map.of();
        }
        var rows = tags.scoped(uid, biz, ids, lock);
        // 读取旧记录时只展示仍可见的标签，所有加锁写入都必须完整匹配。
        if (lock && rows.size() != ids.size()) {
            throw invalid("标签不存在或不适用于当前业务");
        }
        return rows.stream().collect(Collectors.toMap(UserTagEntity::getId, Function.identity()));
    }

    @Transactional
    public UserTagVO create(long uid, String biz, UserTagCreateReq req) {
        var tag = new UserTagEntity();
        tag.setUserId(uid);
        tag.setName(req.getName());
        tag.setColor(req.getColor());
        tag.setIcon(req.getIcon());
        tag.setRemark(req.getRemark());
        tag.setIsEnabled(req.getIsEnabled());
        tag.setScope(req.getScope());
        tag.setBizTypes(req.getBizTypes());
        tags.lockCatalog(uid);
        tag.setSortOrder(tags.nextOrder(uid));
        tag.fillCreateCommonField(uid);
        validate(tag, biz);
        tags.insert(tag);
        return view(tag);
    }

    @Transactional
    public UserTagVO update(long uid, String biz, long id, UserTagUpdateReq patch) {
        tags.lockCatalog(uid);
        var tag = resolve(uid, biz, List.of(id), true).get(id);
        if (patch.getName() != null) {
            tag.setName(patch.getName());
        }
        if (patch.hasField("color")) {
            tag.setColor(patch.getColor());
        }
        if (patch.hasField("icon")) {
            tag.setIcon(patch.getIcon());
        }
        if (patch.hasField("remark")) {
            tag.setRemark(patch.getRemark());
        }
        if (patch.getIsEnabled() != null) {
            tag.setIsEnabled(patch.getIsEnabled());
        }
        if (patch.getScope() != null) {
            tag.setScope(patch.getScope());
        }
        if (patch.getBizTypes() != null) {
            tag.setBizTypes(patch.getBizTypes());
        }
        validate(tag, biz);
        tag.fillUpdateCommonField(uid);
        tags.saveLocked(tag);
        return view(tag);
    }

    private void validate(UserTagEntity tag, String biz) {
        requireBusiness(biz);
        tag.setName(tag.getName().strip());
        if (tag.getName().isEmpty()) {
            throw invalid("请输入标签名称");
        }
        var types = tag.getBizTypes();
        boolean global = "GLOBAL".equals(tag.getScope());
        if (global
                ? !types.isEmpty()
                : !"SELECTED".equals(tag.getScope())
                        || types.isEmpty()
                        || types.stream().anyMatch(type -> type == null || !usages.containsKey(type))
                        || types.stream().distinct().count() != types.size()) {
            throw invalid("请选择有效的标签适用范围");
        }
        if (!global && !types.contains(biz)) {
            throw invalid("标签必须适用于当前业务");
        }
        if (!global
                && tag.getId() != null
                && usages.values().stream()
                        .anyMatch(usage ->
                                !types.contains(usage.business()) && usage.inUse(tag.getUserId(), tag.getId()))) {
            throw invalid("移出范围的业务仍在使用此标签");
        }
        if (tags.selectCount(Wrappers.<UserTagEntity>lambdaQuery()
                        .eq(UserTagEntity::getUserId, tag.getUserId())
                        .eq(UserTagEntity::getName, tag.getName())
                        .ne(tag.getId() != null, UserTagEntity::getId, tag.getId()))
                > 0) {
            throw invalid("标签名称已存在");
        }
    }

    @Transactional
    public void remove(long uid, String biz, long id) {
        tags.lockCatalog(uid);
        resolve(uid, biz, List.of(id), true);
        if (usages.values().stream().anyMatch(usage -> usage.inUse(uid, id))) {
            throw invalid("仍有记录使用此标签，请先移除关联或停用标签");
        }
        tags.removeLocked(uid, id);
    }

    /** 全量替换当前业务的标签顺序，拒绝遗漏、重复和过期的集合。 */
    @Transactional
    public List<UserTagVO> reorder(long uid, String biz, List<String> tagIds) {
        requireBusiness(biz);
        tags.lockCatalog(uid);
        var rows = tags.scoped(uid, biz, null, true);
        var byId = rows.stream().collect(Collectors.toMap(row -> row.getId().toString(), Function.identity()));
        if (rows.size() != tagIds.size()
                || tagIds.stream().distinct().count() != rows.size()
                || !byId.keySet().containsAll(tagIds)) {
            throw invalid("标签已变化，请刷新后重试");
        }
        for (int i = 0; i < tagIds.size(); i++) {
            var row = byId.get(tagIds.get(i));
            if (row.getSortOrder() == i) {
                continue;
            }
            row.setSortOrder(i);
            row.fillUpdateCommonField(uid);
            tags.saveLocked(row);
        }
        return tagIds.stream().map(byId::get).map(UserTagService::view).toList();
    }

    public static List<Long> ids(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        return raw.stream()
                .map(value -> {
                    long id = IdCodec.decode(value);
                    if (id <= 0 || !Long.toString(id).equals(value)) {
                        throw invalid("ID 格式错误");
                    }
                    return id;
                })
                .distinct()
                .toList();
    }

    private static UserTagVO view(UserTagEntity tag) {
        return new UserTagVO(
                tag.getId(),
                tag.getName(),
                tag.getColor(),
                tag.getIcon(),
                tag.getIsEnabled(),
                tag.getScope(),
                tag.getBizTypes(),
                tag.getSortOrder(),
                tag.getRemark());
    }

    private static ApiException invalid(String message) {
        return new ApiException(ResponseCodeConst.PARAM_FAIL, message);
    }
}
