package pro.axenix_innovation.axenapi.web.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pro.axenix_innovation.axenapi.web.entity.DocPageGraphLink;
import pro.axenix_innovation.axenapi.web.mapper.DocPageGraphLinkRowMapper;

import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class DocPageGraphLinkRepository {

    private final JdbcTemplate jdbcTemplate;
    private final DocPageGraphLinkRowMapper mapper;

    public void upsert(UUID pageUuid, UUID objectUuid, String objectType) {
        int updated = jdbcTemplate.update(
                "UPDATE doc_page_graph_link SET object_type=? WHERE page_uuid=? AND object_uuid=?",
                objectType, pageUuid.toString(), objectUuid.toString()
        );
        if (updated == 0) {
            jdbcTemplate.update(
                    "INSERT INTO doc_page_graph_link(page_uuid, object_uuid, object_type) VALUES (?,?,?)",
                    pageUuid.toString(), objectUuid.toString(), objectType
            );
        }
    }

    public int deleteByPage(UUID pageUuid) {
        return jdbcTemplate.update("DELETE FROM doc_page_graph_link WHERE page_uuid=?", pageUuid.toString());
    }

    public int delete(UUID pageUuid, UUID objectUuid, String objectType) {
        return jdbcTemplate.update(
                "DELETE FROM doc_page_graph_link WHERE page_uuid=? AND object_uuid=? AND object_type=?",
                pageUuid.toString(), objectUuid.toString(), objectType
        );
    }

    public List<DocPageGraphLink> findByPage(UUID pageUuid) {
        return jdbcTemplate.query(
                "SELECT page_uuid, object_uuid, object_type FROM doc_page_graph_link WHERE page_uuid=?",
                mapper, pageUuid.toString()
        );
    }

    public List<DocPageGraphLink> findByObject(UUID objectUuid, String objectType) {
        return jdbcTemplate.query(
                "SELECT page_uuid, object_uuid, object_type FROM doc_page_graph_link WHERE object_uuid=? AND object_type=?",
                mapper, objectUuid.toString(), objectType
        );
    }
}
