package top.aiolife.export.dataset;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import top.aiolife.export.mapper.ExportDatasetMapper;
import top.aiolife.export.mapper.SqlDatasetDefinition;

/** 简单表和经父表约束的数据集共享分页代码，不共享不明确的所有权规则。 */
public final class SqlExportDataset implements ExportDataset {
    private final SqlDatasetDefinition definition;
    private final ExportDatasetMapper mapper;
    private final List<ExportColumn> columns;

    public SqlExportDataset(SqlDatasetDefinition definition, ExportDatasetMapper mapper) {
        this.definition = definition;
        this.mapper = mapper;
        this.columns = Stream.concat(definition.columns().stream(), definition.relatedColumns().stream())
                .toList();
    }

    public String key() {
        return definition.key();
    }

    public String title() {
        return definition.title();
    }

    public List<String> menus() {
        return definition.menus();
    }

    public List<ExportColumn> columns() {
        return columns;
    }

    public List<Map<String, Object>> readBatch(long ownerId, String cursor, int limit) {
        if (limit < 1 || limit > 1000) {
            throw new IllegalArgumentException("Invalid export batch size");
        }
        return mapper.read(definition, ownerId, cursor, limit);
    }
}
