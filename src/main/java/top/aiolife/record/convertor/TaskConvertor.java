package top.aiolife.record.convertor;

import org.mapstruct.Builder;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;
import top.aiolife.record.pojo.entity.TaskEntity;
import top.aiolife.record.pojo.entity.TaskProjectEntity;
import top.aiolife.record.pojo.entity.TaskStepEntity;
import top.aiolife.record.pojo.vo.TaskProjectVO;
import top.aiolife.record.pojo.vo.TaskStepVO;
import top.aiolife.record.pojo.vo.TaskVO;

/** 项目名称、进度和步骤由服务批量补全。 */
@Mapper(builder = @Builder(disableBuilder = true))
public interface TaskConvertor {
    TaskConvertor INSTANCE = Mappers.getMapper(TaskConvertor.class);

    @Mapping(target = "steps", ignore = true)
    @Mapping(target = "projectName", ignore = true)
    TaskVO task(TaskEntity entity);

    @Mapping(target = "totalCount", ignore = true)
    @Mapping(target = "completedCount", ignore = true)
    TaskProjectVO project(TaskProjectEntity entity);

    TaskStepVO step(TaskStepEntity entity);
}
