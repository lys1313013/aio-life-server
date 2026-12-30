package top.aiolife.record.service;

import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.aiolife.record.mapper.IThoughtMapper;
import top.aiolife.record.pojo.entity.ThoughtEntity;
import top.aiolife.record.pojo.req.ThoughtSaveReq;

/** HTTP 与 MCP 共用的闪念创建与校验。 */
@Service
@RequiredArgsConstructor
public class ThoughtCreationService {
    private final IThoughtMapper thoughts;
    private final Validator validator;

    public void create(long userId, ThoughtSaveReq request) {
        if (request == null) {
            throw new IllegalArgumentException("闪念内容不能为空");
        }
        var violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.iterator().next().getMessage());
        }
        var thought = new ThoughtEntity();
        thought.setContent(request.getContent());
        thought.setRemark(request.getRemark());
        thought.setUserId(userId);
        thought.setIsPinned(request.getIsPinned() == null ? 0 : request.getIsPinned());
        thought.fillCreateCommonField(userId);
        if (thoughts.insert(thought) != 1) {
            throw new IllegalStateException("闪念保存失败");
        }
    }
}
