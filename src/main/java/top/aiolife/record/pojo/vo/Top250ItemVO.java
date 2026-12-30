package top.aiolife.record.pojo.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.LocalDate;
import lombok.Data;

@Data
public class Top250ItemVO {
    private String workId;
    private Integer rank;
    private String title;
    private String subjectId;
    private String coverPath;

    @JsonIgnore
    private String coverHash;

    @JsonIgnore
    private String coverContentType;

    private boolean completed;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate finishDate;
}
