package top.aiolife.relationship.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.id.IdCodec;
import top.aiolife.relationship.pojo.vo.UniversityDetailVO;
import top.aiolife.relationship.pojo.vo.UniversityOptionVO;
import top.aiolife.relationship.repository.UniversityGraphRepository;
import top.aiolife.system.mapper.UniversityMapper;
import top.aiolife.system.pojo.entity.UniversityEntity;

@Service
@ConditionalOnProperty(name = "aio.life.neo4j.enabled", havingValue = "true")
@RequiredArgsConstructor
public class UniversityService {
    private final UniversityMapper universities;
    private final UniversityGraphRepository universityGraph;

    public List<UniversityOptionVO> search(String keyword) {
        String name = keyword.strip();
        if (name.isEmpty()) {
            return List.of();
        }
        return universities
                .selectPage(
                        new Page<>(1, 20, false),
                        Wrappers.<UniversityEntity>lambdaQuery()
                                .like(UniversityEntity::getName, name)
                                .orderByAsc(UniversityEntity::getName, UniversityEntity::getId))
                .getRecords()
                .stream()
                .map(university -> {
                    var option = new UniversityOptionVO();
                    option.setId(IdCodec.encode(university.getId()));
                    option.setName(university.getName());
                    return option;
                })
                .toList();
    }

    public UniversityDetailVO getDetail(Long userId, String id) {
        UniversityEntity university = universities.selectById(IdCodec.decode(id));
        if (university == null) {
            throw new ApiException(ResponseCodeConst.PARAM_FAIL, "学校不在高校目录中");
        }
        String universityId = IdCodec.encode(university.getId());
        var detail = new UniversityDetailVO();
        detail.setId(universityId);
        detail.setName(university.getName());
        detail.setPeople(universityGraph.findPeople(userId, universityId));
        return detail;
    }

    Map<String, UniversityEntity> findUniqueNames(Collection<String> names) {
        if (names.isEmpty()) {
            return Map.of();
        }
        Map<String, List<UniversityEntity>> byName =
                universities
                        .selectList(Wrappers.<UniversityEntity>lambdaQuery().in(UniversityEntity::getName, names))
                        .stream()
                        .collect(Collectors.groupingBy(UniversityEntity::getName));
        Map<String, UniversityEntity> unique = new HashMap<>();
        byName.forEach((name, entries) -> {
            if (entries.size() == 1) {
                unique.put(name, entries.getFirst());
            }
        });
        return unique;
    }

    Map<String, UniversityEntity> findCatalogEntries(Collection<String> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return universities
                .selectByIds(ids.stream().map(IdCodec::decode).distinct().toList())
                .stream()
                .collect(Collectors.toMap(university -> IdCodec.encode(university.getId()), Function.identity()));
    }
}
