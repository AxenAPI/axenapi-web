package pro.axenix_innovation.axenapi.web.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pro.axenix_innovation.axenapi.web.entity.DocxSpecification;
import pro.axenix_innovation.axenapi.web.mapper.DocxSpecificationMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class DocxSpecificationRepository {

	private final JdbcTemplate jdbcTemplate;
	private final DocxSpecificationMapper docxSpecificationMapper;

	public DocxSpecification save(DocxSpecification entity) {
		String newId = UUID.randomUUID().toString();
		jdbcTemplate.update(
				"insert into docx_specifications(id, graph_name, docx_file) values (?,?,?)",
				newId, entity.getGraphName(), entity.getDocxFile()
		);
		entity.setId(newId);
        return entity;
    }

	public Optional<DocxSpecification> findById(String id) {
		try {
			DocxSpecification docxSpecification = jdbcTemplate.queryForObject(
					"select id, graph_name, docx_file, created_at from docx_specifications where id = ?",
					docxSpecificationMapper,
					id
			);
			return Optional.ofNullable(docxSpecification);
		} catch (EmptyResultDataAccessException e) {
			return Optional.empty();
		}
	}

	public void deleteAllCreatedBefore(Instant threshold) {
		jdbcTemplate.update("delete from docx_specifications where created_at < ?", Timestamp.from(threshold));
	}
}

