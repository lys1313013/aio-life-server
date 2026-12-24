package top.aiolife.capture.service;

import static top.aiolife.capture.service.CaptureValues.bad;
import static top.aiolife.capture.service.CaptureValues.text;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import tools.jackson.databind.JsonNode;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import top.aiolife.core.id.AttachmentKey;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.enums.DictTypeEnum;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.wardrobe.mapper.WardrobeCategoryMapper;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CaptureSecurity {
    private final IAttachmentMapper files;
    private final UserDictDataService dicts;
    private final WardrobeCategoryMapper categories;

    public String fileId(long user, JsonNode fields, AttachmentBizType type) {
        String id = text(fields, "fileId", false, 36);
        file(user, id, type);
        return id;
    }

    public void file(long user, String id, AttachmentBizType type) {
        if (id == null || id.isBlank()) return;
        AttachmentKey.require(id);
        AttachmentEntity f =
                files.selectOne(
                        new LambdaQueryWrapper<AttachmentEntity>()
                                .eq(AttachmentEntity::getFileKey, id)
                                .eq(AttachmentEntity::getUserId, user));
        if (f == null || !type.getBizType().equals(f.getBizType())) throw bad("图片不存在、业务类型不匹配或无权使用");
    }

    public List<UserDictDataEntity> dictionaries(long user, String type) {
        return dicts.listUserVisibleDictData(user, type);
    }

    public void dictionary(long user, String type, Long id) {
        if (id != null && dictionaries(user, type).stream().noneMatch(d -> id.equals(d.getId())))
            throw bad("分类或支付方式不存在或无权使用");
    }

    public void category(long user, Long id) {
        if (id != null && !id.equals(categories.lockVisibleCategory(id, user)))
            throw bad("衣橱分类不存在或无权使用");
    }

    public List<Map<String, String>> options(long user, String type, boolean useValue) {
        return dictionaries(user, type).stream()
                .map(
                        d ->
                                Map.of(
                                        "id",
                                        useValue ? d.getDictValue() : d.getId().toString(),
                                        "name",
                                        d.getDictLabel()))
                .toList();
    }

    /** 只返回本人可用的分类 ID 和名称，保留字典排序和两级结构。 */
    private List<Map<String, Object>> householdTypes(long user) {
        var rows = dictionaries(user, DictTypeEnum.HOUSEHOLD_TYPE.getValue());
        var children = rows.stream().filter(row -> row.getParentId() != null)
                .collect(Collectors.groupingBy(UserDictDataEntity::getParentId));
        return rows.stream().filter(row -> row.getParentId() == null)
                .map(row -> Map.<String, Object>of("id", row.getId().toString(), "name", row.getDictLabel(),
                        "children", children.getOrDefault(row.getId(), List.of()).stream()
                                .map(child -> Map.of("id", child.getId().toString(), "name", child.getDictLabel()))
                                .toList()))
                .toList();
    }

    /** 衣物分类通过衣橱分类树接口单独读取。 */
    public Map<String, Object> options(long user) {
        return Map.of(
                "taobaoProductCapture", true,
                "householdCapture", true,
                "householdTypes", householdTypes(user),
                "deviceTypes", options(user, "device_type", false),
                "deviceStatuses", List.of(
                        Map.of("id", "1", "name", "使用中"),
                        Map.of("id", "2", "name", "已损坏"),
                        Map.of("id", "3", "name", "已送人"),
                        Map.of("id", "4", "name", "吃灰中")));
    }
}
