package top.aiolife.feedback.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.feedback.pojo.entity.FeedbackCommentEntity;

/**
 * 反馈评论 Mapper
 *
 * @author Ethan
 * @date 2026/07/19
 */
public interface FeedbackCommentMapper extends BaseMapper<FeedbackCommentEntity> {
    record CommentCount(Long feedbackId, long amount) {}

    @Select("""
            <script>
            SELECT feedback_id, COUNT(*) AS amount FROM feedback_comment
            WHERE is_deleted = 0 AND feedback_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            GROUP BY feedback_id
            </script>
            """)
    List<CommentCount> countByFeedbackIds(@Param("ids") Collection<Long> ids);
}
