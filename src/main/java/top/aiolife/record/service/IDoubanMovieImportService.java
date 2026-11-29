package top.aiolife.record.service;

import top.aiolife.record.pojo.req.DoubanMovieImportReq;
import top.aiolife.record.pojo.vo.DoubanImportPreviewVO;
import top.aiolife.record.pojo.vo.DoubanImportResultVO;

public interface IDoubanMovieImportService {

    int enqueueMissingCovers(long userId);

    DoubanImportPreviewVO preview(DoubanMovieImportReq request);

    DoubanImportResultVO importRecords(DoubanMovieImportReq request);
}
