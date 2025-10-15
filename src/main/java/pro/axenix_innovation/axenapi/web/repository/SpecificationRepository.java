package pro.axenix_innovation.axenapi.web.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pro.axenix_innovation.axenapi.web.entity.Specification;
import pro.axenix_innovation.axenapi.web.mapper.SpecificationMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class SpecificationRepository {

    private final JdbcTemplate jdbcTemplate;
    private final SpecificationMapper specificationMapper;

    public Specification save(Specification entity) {
        String newId = UUID.randomUUID().toString();
        jdbcTemplate.update(
                "insert into specifications(id, graph_name, spec_file, format) values (?,?,?,?)",
                newId, entity.getGraphName(), entity.getSpecFile(), entity.getFormat()
        );
        entity.setId(newId);
        return entity;
    }

    public Optional<Specification> findById(String id) {
        try {
            Specification spec = jdbcTemplate.queryForObject(
                    "select id, graph_name, spec_file, format, created_at from specifications where id = ?",
                    specificationMapper,
                    id
            );
            return Optional.ofNullable(spec);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    public void deleteAllCreatedBefore(Instant time) {
        jdbcTemplate.update("delete from specifications where created_at < ?", Timestamp.from(time));
    }
}
