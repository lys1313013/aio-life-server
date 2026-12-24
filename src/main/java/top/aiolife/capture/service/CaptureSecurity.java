package top.aiolife.capture.service;

import static top.aiolife.capture.service.CaptureValues.bad;
import static top.aiolife.capture.service.CaptureValues.text;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import tools.jackson.databind.JsonNode;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import top.aiolife.core.id.AttachmentKey;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.wardrobe.mapper.WardrobeCategoryMapper;
import top.aiolife.wardrobe.pojo.entity.WardrobeCategoryEntity;

import java.util.List;
import java.util.Map;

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

    public List<WardrobeCategoryEntity> categories(long user) {
        return categories.selectList(
                new LambdaQueryWrapper<WardrobeCategoryEntity>()
                        .and(w -> w.isNull(WardrobeCategoryEntity::getUserId)
                                .or().eq(WardrobeCategoryEntity::getUserId, user)));
    }

    public void category(long user, Long id) {
        if (id != null && !id.equals(categories.lockVisibleCategory(id, user)))
            throw bad("衣柜分类不存在或无权使用");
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

    /** 返回当前账号可使用的采集分类及状态。 */
    public Map<String, Object> options(long user) {
        return Map.of(
                "taobaoProductCapture", true,
                "deviceTypes", options(user, "device_type", false),
                "deviceStatuses", List.of(
                        Map.of("id", "1", "name", "使用中"),
                        Map.of("id", "2", "name", "已损坏"),
                        Map.of("id", "3", "name", "已送人"),
                        Map.of("id", "4", "name", "吃灰中")),
                "wardrobeCategories", categories(user).stream()
                        .map(c -> Map.of("id", c.getId().toString(), "name", c.getName()))
                        .toList());
    }
}
