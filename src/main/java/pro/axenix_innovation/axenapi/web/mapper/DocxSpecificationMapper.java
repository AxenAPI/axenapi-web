package pro.axenix_innovation.axenapi.web.mapper;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.DocxSpecification;

import java.sql.ResultSet;
import java.sql.SQLException;

@Component
public class DocxSpecificationMapper implements RowMapper<DocxSpecification> {

    @Override
    public DocxSpecification mapRow(final ResultSet resultSet, final int rowNum) throws SQLException {
        return DocxSpecification.builder()
                .id(resultSet.getString("id"))
                .graphName(resultSet.getString("graph_name"))
                .docxFile(resultSet.getBlob("docx_file"))
                .createdAt(resultSet.getTimestamp("created_at").toInstant())
                .build();
    }
}
