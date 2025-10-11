package pro.axenix_innovation.axenapi.web.mapper;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.PdfSpecification;

import java.sql.ResultSet;
import java.sql.SQLException;

@Component
public class PdfSpecificationMapper implements RowMapper<PdfSpecification> {

    @Override
    public PdfSpecification mapRow(ResultSet resultSet, int rowNum) throws SQLException {
        return PdfSpecification.builder()
                .id(resultSet.getString("id"))
                .graphName(resultSet.getString("graph_name"))
                .pdfFile(resultSet.getBlob("pdf_file"))
                .createdAt(resultSet.getTimestamp("created_at").toInstant())
                .build();
    }
}
