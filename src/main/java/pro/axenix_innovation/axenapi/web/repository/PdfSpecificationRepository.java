package pro.axenix_innovation.axenapi.web.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pro.axenix_innovation.axenapi.web.entity.PdfSpecification;
import pro.axenix_innovation.axenapi.web.mapper.PdfSpecificationMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class PdfSpecificationRepository {

    private final JdbcTemplate jdbcTemplate;
    private final PdfSpecificationMapper pdfSpecificationMapper;

    public PdfSpecification save(PdfSpecification entity) {
        String newId = UUID.randomUUID().toString();
        jdbcTemplate.update(
                "insert into pdf_specifications(id, graph_name, pdf_file) values (?,?,?)",
                newId, entity.getGraphName(), entity.getPdfFile()
        );
        entity.setId(newId);
        return entity;
    }
    
    public Optional<PdfSpecification> findById(String id) {
        try {
            PdfSpecification pdfSpec = jdbcTemplate.queryForObject(
                    "select id, graph_name, pdf_file, created_at from pdf_specifications where id = ?",
                    pdfSpecificationMapper,
                    id
            );
            return Optional.ofNullable(pdfSpec);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    public void deleteAllCreatedBefore(Instant threshold) {
        jdbcTemplate.update("delete from pdf_specifications where created_at < ?", Timestamp.from(threshold));
    }
}
