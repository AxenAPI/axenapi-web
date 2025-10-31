package pro.axenix_innovation.axenapi.web.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pro.axenix_innovation.axenapi.web.entity.DocPageIndex;
import pro.axenix_innovation.axenapi.web.mapper.DocPageIndexRowMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class DocPageIndexRepository {

    private final JdbcTemplate jdbcTemplate;
    private final DocPageIndexRowMapper mapper;

    public void upsert(UUID pageUuid, String filePath) {
        int updated = jdbcTemplate.update(
                "UPDATE doc_page_index SET file_path=?, updated_at=CURRENT_TIMESTAMP WHERE page_uuid=?",
                filePath, pageUuid.toString()
        );
        if (updated == 0) {
            jdbcTemplate.update(
                    "INSERT INTO doc_page_index(page_uuid, file_path, updated_at) VALUES (?, ?, CURRENT_TIMESTAMP)",
                    pageUuid.toString(), filePath
            );
        }
    }

    public Optional<DocPageIndex> findByUuid(UUID pageUuid) {
        try {
            DocPageIndex r = jdbcTemplate.queryForObject(
                    "SELECT page_uuid, file_path, updated_at FROM doc_page_index WHERE page_uuid=?",
                    mapper,
                    pageUuid.toString()
            );
            return Optional.ofNullable(r);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    public Optional<DocPageIndex> findByFilePath(String filePath) {
        try {
            DocPageIndex r = jdbcTemplate.queryForObject(
                    "SELECT page_uuid, file_path, updated_at FROM doc_page_index WHERE file_path=?",
                    mapper,
                    filePath
            );
            return Optional.ofNullable(r);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    public int deleteByUuid(UUID pageUuid) {
        return jdbcTemplate.update("DELETE FROM doc_page_index WHERE page_uuid=?", pageUuid.toString());
    }

    public List<DocPageIndex> findAll() {
        return jdbcTemplate.query("SELECT page_uuid, file_path, updated_at FROM doc_page_index", mapper);
    }
}
