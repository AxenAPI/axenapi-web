package pro.axenix_innovation.axenapi.web.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pro.axenix_innovation.axenapi.web.entity.ServiceCode;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class ServiceCodeRepository {
    private final JdbcTemplate jdbcTemplate;

    public ServiceCode save(ServiceCode entity) {
        String newId = UUID.randomUUID().toString();
        jdbcTemplate.update(
                "insert into service_code(id, service_code_file) values (?,?)",
                newId, entity.getServiceCodeFile()
        );
        entity.setId(newId);
        return entity;
    }

    public void deleteAllCreatedBefore(Instant time) {
        jdbcTemplate.update("delete from service_code where created_at < ?", Timestamp.from(time));
    }
}
