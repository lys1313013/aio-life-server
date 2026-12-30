package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.util.SysUtil;
import top.aiolife.record.mapper.IThoughtMapper;
import top.aiolife.record.pojo.entity.ThoughtEntity;
import top.aiolife.record.service.IThoughtService;

/**
 * 闪念查询与写入服务。
 */
@Service
@RequiredArgsConstructor
public class ThoughtServiceImpl extends ServiceImpl<IThoughtMapper, ThoughtEntity> implements IThoughtService {

    private final IThoughtMapper thoughtMapper;

    @Override
    public PageResp<ThoughtEntity> pageForUser(long userId, ThoughtEntity condition, int page, int pageSize) {
        LambdaQueryWrapper<ThoughtEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ThoughtEntity::getUserId, userId);
        if (condition != null) {
            wrapper.eq(condition.getId() != null, ThoughtEntity::getId, condition.getId());
            wrapper.eq(condition.getIsPinned() != null, ThoughtEntity::getIsPinned, condition.getIsPinned());
            wrapper.eq(
                    condition.getHiddenContent() != null,
                    ThoughtEntity::getHiddenContent,
                    condition.getHiddenContent());
            IlikeQuery.anyOf(
                    wrapper,
                    SysUtil.isNotEmpty(condition.getContent()),
                    condition.getContent(),
                    ThoughtEntity::getContent);
        }
        wrapper.orderByDesc(ThoughtEntity::getIsPinned);
        QueryOrder.descNullsLast(wrapper, ThoughtEntity::getUpdateTime, ThoughtEntity::getId);
        Page<ThoughtEntity> result = thoughtMapper.selectPage(new Page<>(page, pageSize), wrapper);
        return PageResp.of(result.getRecords(), result.getTotal());
    }

    @Override
    public void updateForUser(long userId, long id, ThoughtEntity entity) {
        entity.setId(id);
        entity.setUserId(userId);
        if (entity.getContent() != null || entity.getRemark() != null) {
            entity.setUpdateTime(LocalDateTime.now());
        }
        LambdaQueryWrapper<ThoughtEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ThoughtEntity::getId, id);
        wrapper.eq(ThoughtEntity::getUserId, userId);
        if (thoughtMapper.update(entity, wrapper) == 0) {
            throw new IllegalArgumentException("无权操作或记录不存在");
        }
    }

    @Override
    public void deleteForUser(long userId, List<String> ids) {
        LambdaUpdateWrapper<ThoughtEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(ThoughtEntity::getUserId, userId);
        wrapper.in(ThoughtEntity::getId, ids);
        thoughtMapper.delete(wrapper);
    }

    @Override
    public List<ThoughtEntity> listPinnedForUser(long userId) {
        LambdaQueryWrapper<ThoughtEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ThoughtEntity::getUserId, userId);
        wrapper.eq(ThoughtEntity::getIsPinned, 1);
        QueryOrder.descNullsLast(wrapper, ThoughtEntity::getUpdateTime, ThoughtEntity::getId);
        return thoughtMapper.selectList(wrapper);
    }
}
