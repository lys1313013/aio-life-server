package top.aiolife.record.service;

import com.baomidou.mybatisplus.extension.service.IService;
import java.util.List;
import top.aiolife.record.pojo.entity.GoalEntity;
import top.aiolife.record.pojo.req.GoalUpdateReq;

/**
 * 目标服务接口
 *
 * @author Lys
 * @date 2026-04-05
 */
public interface IGoalService extends IService<GoalEntity> {
    List<GoalEntity> listForUser(long userId, Integer type, String status, String keyword, Integer isPinned);

    GoalEntity createForUser(long userId, GoalEntity entity);

    GoalEntity owned(long userId, Long id);

    GoalEntity updateForUser(long userId, GoalUpdateReq request);

    GoalEntity setPinned(long userId, long id, int isPinned);

    void reorderPinned(long userId, List<Long> ids);

    void deleteForUser(long userId, List<String> ids);
}
