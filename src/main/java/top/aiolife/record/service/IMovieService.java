package top.aiolife.record.service;

import java.util.List;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.query.MovieQuery;
import top.aiolife.record.pojo.req.MovieReq;
import top.aiolife.record.pojo.vo.MovieVO;
import top.aiolife.record.util.DoubanSubjectUrl.Subject;

public interface IMovieService extends IService<MovieEntity> {

    Page<MovieVO> pageList(MovieQuery query);

    Long saveRecord(MovieReq req);

    void updateRecord(MovieReq req);

    void deleteRecord(Long id);

    MovieReq parseDouban(String url);

    void ensureDoubanCover(String url, long owner);

    MovieEntity findByDoubanSubjectId(String subjectId);

    void updateCoverFileId(Long id, String fileId);

    List<MovieVO> listActive();

    MovieVO getVOById(Long id);
    /** 仅解析元数据，不上传封面或创建业务记录。 */
    MovieReq parseDoubanMetadata(String url);

    String resolveDoubanTitle(Subject subject);
}
