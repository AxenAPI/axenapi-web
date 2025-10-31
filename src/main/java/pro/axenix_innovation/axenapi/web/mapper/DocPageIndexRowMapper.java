package pro.axenix_innovation.axenapi.web.mapper;

import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.DocPageIndex;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

@Component
public class DocPageIndexRowMapper implements RowMapper<DocPageIndex> {

    @Override
    public @NotNull DocPageIndex mapRow(ResultSet rs, int rowNum) throws SQLException {
        return DocPageIndex.builder()
                .pageUuid(UUID.fromString(rs.getString("page_uuid")))
                .filePath(rs.getString("file_path"))
                .updatedAt(rs.getTimestamp("updated_at") == null ? null : rs.getTimestamp("updated_at").toInstant())
                .build();
    }
}
