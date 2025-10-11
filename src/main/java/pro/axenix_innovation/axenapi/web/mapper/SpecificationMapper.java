package pro.axenix_innovation.axenapi.web.mapper;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.Specification;

import java.sql.ResultSet;
import java.sql.SQLException;

@Component
public class SpecificationMapper implements RowMapper<Specification> {

    @Override
    public Specification mapRow(ResultSet resultSet, int rowNum) throws SQLException {
        return Specification.builder()
                .id(resultSet.getString("id"))
                .graphName(resultSet.getString("graph_name"))
                .specFile(resultSet.getClob("spec_file"))
                .format(resultSet.getString("format"))
                .createdAt(resultSet.getTimestamp("created_at").toInstant())
                .build();
    }
}
