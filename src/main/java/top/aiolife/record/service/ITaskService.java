package top.aiolife.record.service;

import java.util.List;
import top.aiolife.core.resq.PageResp;
import top.aiolife.record.pojo.query.TaskPageQuery;
import top.aiolife.record.pojo.query.TaskProjectPageQuery;
import top.aiolife.record.pojo.req.TaskCreateReq;
import top.aiolife.record.pojo.req.TaskDeleteReq;
import top.aiolife.record.pojo.req.TaskProjectCreateReq;
import top.aiolife.record.pojo.req.TaskProjectUpdateReq;
import top.aiolife.record.pojo.req.TaskStateReq;
import top.aiolife.record.pojo.req.TaskUpdateReq;
import top.aiolife.record.pojo.vo.TaskProjectVO;
import top.aiolife.record.pojo.vo.TaskVO;

/** 任务及其项目和步骤共享版本和事务边界。 */
public interface ITaskService {

    PageResp<TaskVO> tasks(Long userId, TaskPageQuery query);

    List<TaskVO> watched(Long userId);

    TaskVO get(Long userId, Long id);

    TaskVO create(Long userId, TaskCreateReq req);

    TaskVO update(Long userId, Long id, TaskUpdateReq req);

    TaskVO state(Long userId, Long id, TaskStateReq req);

    void delete(Long userId, Long id, TaskDeleteReq req);

    PageResp<TaskProjectVO> projects(Long userId, TaskProjectPageQuery query);

    TaskProjectVO createProject(Long userId, TaskProjectCreateReq req);

    TaskProjectVO updateProject(Long userId, Long id, TaskProjectUpdateReq req);

    void deleteProject(Long userId, Long id, TaskDeleteReq req);
}
