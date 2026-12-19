package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import top.aiolife.record.pojo.entity.TaskStepEntity;

/** 步骤写入均由所属任务的行锁串行化。 */
public interface ITaskStepMapper extends BaseMapper<TaskStepEntity> {
}
