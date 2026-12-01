package top.aiolife.record.service;

import java.util.List;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.pojo.query.ReadRecordQuery;
import top.aiolife.record.pojo.req.ReadRecordReq;
import top.aiolife.record.pojo.vo.ReadRecordVO;
import top.aiolife.record.util.DoubanSubjectUrl.Subject;

public interface IReadRecordService extends IService<ReadRecordEntity> {
    Page<ReadRecordVO> pageList(ReadRecordQuery query);

    Long saveRecord(ReadRecordReq req);

    void updateRecord(ReadRecordReq req);

    void deleteRecord(Long id);

    ReadRecordReq parseDouban(String url);

    ReadRecordEntity findByDoubanSubjectId(String subjectId);

    void updateCoverFileId(Long id, String fileId);

    List<ReadRecordVO> listActive();

    ReadRecordVO getVOById(Long id);
    /** 仅解析元数据，不上传封面或创建业务记录。 */
    ReadRecordReq parseDoubanMetadata(String url);

    String resolveDoubanTitle(Subject subject);
}
