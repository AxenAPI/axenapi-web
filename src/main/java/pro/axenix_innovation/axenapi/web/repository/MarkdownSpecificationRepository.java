package pro.axenix_innovation.axenapi.web.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pro.axenix_innovation.axenapi.web.entity.MarkdownSpecification;
import pro.axenix_innovation.axenapi.web.mapper.MarkdownSpecificationMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class MarkdownSpecificationRepository {

    private final JdbcTemplate jdbcTemplate;
    private final MarkdownSpecificationMapper markdownSpecificationMapper;

    public MarkdownSpecification save(MarkdownSpecification entity) {
        String newId = UUID.randomUUID().toString();
        jdbcTemplate.update(
                "insert into markdown_specifications(id, graph_name, markdown_file) values (?,?,?)",
                newId, entity.getGraphName(), entity.getMarkdownFile()
        );
        entity.setId(newId);
        return entity;
    }

    public Optional<MarkdownSpecification> findById(String id) {
        try {
            MarkdownSpecification markdownSpec = jdbcTemplate.queryForObject(
                    "select id, graph_name, markdown_file, created_at from markdown_specifications where id = ?",
                    markdownSpecificationMapper,
                    id
            );
            return Optional.ofNullable(markdownSpec);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    public void deleteAllCreatedBefore(Instant time) {
        jdbcTemplate.update("delete from markdown_specifications where created_at < ?", Timestamp.from(time));
    }
}
