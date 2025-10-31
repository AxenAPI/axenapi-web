package pro.axenix_innovation.axenapi.web.mapper;

import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.DocPageGraphLink;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

@Component
public class DocPageGraphLinkRowMapper implements RowMapper<DocPageGraphLink> {

    @Override
    public @NotNull DocPageGraphLink mapRow(ResultSet rs, int rowNum) throws SQLException {
        return DocPageGraphLink.builder()
                .pageUuid(UUID.fromString(rs.getString("page_uuid")))
                .objectUuid(UUID.fromString(rs.getString("object_uuid")))
                .objectType(rs.getString("object_type"))
                .build();
    }
}
