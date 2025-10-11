package pro.axenix_innovation.axenapi.web.mapper;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.MarkdownSpecification;

import java.sql.ResultSet;
import java.sql.SQLException;

@Component
public class MarkdownSpecificationMapper implements RowMapper<MarkdownSpecification> {

    @Override
    public MarkdownSpecification mapRow(ResultSet resultSet, int rowNum) throws SQLException {
        return MarkdownSpecification.builder()
                .id(resultSet.getString("id"))
                .graphName(resultSet.getString("graph_name"))
                .markdownFile(resultSet.getClob("markdown_file"))
                .createdAt(resultSet.getTimestamp("created_at").toInstant())
                .build();
    }
}
