package pro.axenix_innovation.axenapi.web.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import pro.axenix_innovation.axenapi.web.entity.RepositoryTrackerSettings;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Репозиторий для работы с настройками интеграции репозитория с трекером задач
 */
@Repository
@RequiredArgsConstructor
public class RepositoryTrackerSettingsRepository {

    private final JdbcTemplate jdbcTemplate;
    private final RepositoryTrackerSettingsRowMapper rowMapper = new RepositoryTrackerSettingsRowMapper();

    /**
     * Найти настройки трекера по ID репозитория
     */
    public Optional<RepositoryTrackerSettings> findByRepositoryId(String repositoryId) {
        try {
            RepositoryTrackerSettings settings = jdbcTemplate.queryForObject(
                    "SELECT id, repository_id, tracker_type, base_url, auth_config, project_id, project_name, " +
                    "is_active, created_at, updated_at " +
                    "FROM repository_tracker_settings WHERE repository_id = ?",
                    rowMapper,
                    repositoryId
            );
            return Optional.ofNullable(settings);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    /**
     * Найти активные настройки трекера по ID репозитория
     */
    public Optional<RepositoryTrackerSettings> findByRepositoryIdAndIsActive(String repositoryId, Boolean isActive) {
        try {
            RepositoryTrackerSettings settings = jdbcTemplate.queryForObject(
                    "SELECT id, repository_id, tracker_type, base_url, auth_config, project_id, project_name, " +
                    "is_active, created_at, updated_at " +
                    "FROM repository_tracker_settings WHERE repository_id = ? AND is_active = ?",
                    rowMapper,
                    repositoryId,
                    isActive
            );
            return Optional.ofNullable(settings);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    /**
     * Проверить существование настроек для репозитория
     */
    public boolean existsByRepositoryId(String repositoryId) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM repository_tracker_settings WHERE repository_id = ?)",
                Boolean.class,
                repositoryId
        );
        return Boolean.TRUE.equals(exists);
    }

    /**
     * Найти настройки по ID
     */
    public Optional<RepositoryTrackerSettings> findById(UUID id) {
        try {
            RepositoryTrackerSettings settings = jdbcTemplate.queryForObject(
                    "SELECT id, repository_id, tracker_type, base_url, auth_config, project_id, project_name, " +
                    "is_active, created_at, updated_at " +
                    "FROM repository_tracker_settings WHERE id = ?",
                    rowMapper,
                    id
            );
            return Optional.ofNullable(settings);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    /**
     * Получить все настройки
     */
    public List<RepositoryTrackerSettings> findAll() {
        return jdbcTemplate.query(
                "SELECT id, repository_id, tracker_type, base_url, auth_config, project_id, project_name, " +
                "is_active, created_at, updated_at " +
                "FROM repository_tracker_settings",
                rowMapper
        );
    }

    /**
     * Получить все активные настройки
     */
    public List<RepositoryTrackerSettings> findAllByIsActive(Boolean isActive) {
        return jdbcTemplate.query(
                "SELECT id, repository_id, tracker_type, base_url, auth_config, project_id, project_name, " +
                "is_active, created_at, updated_at " +
                "FROM repository_tracker_settings WHERE is_active = ?",
                rowMapper,
                isActive
        );
    }

    /**
     * Сохранить настройки (создать или обновить)
     */
    public RepositoryTrackerSettings save(RepositoryTrackerSettings settings) {
        if (settings.getId() != null && findById(settings.getId()).isPresent()) {
            return update(settings);
        }
        return insert(settings);
    }

    /**
     * Вставить новые настройки
     */
    private RepositoryTrackerSettings insert(RepositoryTrackerSettings settings) {
        UUID id = settings.getId() != null ? settings.getId() : UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();
        
        jdbcTemplate.update(
                "INSERT INTO repository_tracker_settings " +
                "(id, repository_id, tracker_type, base_url, auth_config, project_id, project_name, " +
                "is_active, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id,
                settings.getRepositoryId(),
                settings.getTrackerType() != null ? settings.getTrackerType().name() : null,
                settings.getBaseUrl(),
                settings.getAuthConfig(),
                settings.getProjectId(),
                settings.getProjectName(),
                settings.getIsActive() != null ? settings.getIsActive() : true,
                Timestamp.valueOf(now),
                Timestamp.valueOf(now)
        );
        
        settings.setId(id);
        settings.setCreatedAt(now);
        settings.setUpdatedAt(now);
        return settings;
    }

    /**
     * Обновить существующие настройки
     */
    private RepositoryTrackerSettings update(RepositoryTrackerSettings settings) {
        LocalDateTime now = LocalDateTime.now();
        
        jdbcTemplate.update(
                "UPDATE repository_tracker_settings SET " +
                "repository_id = ?, tracker_type = ?, base_url = ?, auth_config = ?, " +
                "project_id = ?, project_name = ?, is_active = ?, updated_at = ? " +
                "WHERE id = ?",
                settings.getRepositoryId(),
                settings.getTrackerType() != null ? settings.getTrackerType().name() : null,
                settings.getBaseUrl(),
                settings.getAuthConfig(),
                settings.getProjectId(),
                settings.getProjectName(),
                settings.getIsActive(),
                Timestamp.valueOf(now),
                settings.getId()
        );
        
        settings.setUpdatedAt(now);
        return settings;
    }

    /**
     * Удалить настройки по ID
     */
    public void deleteById(UUID id) {
        jdbcTemplate.update("DELETE FROM repository_tracker_settings WHERE id = ?", id);
    }

    /**
     * Удалить настройки по ID репозитория
     */
    public void deleteByRepositoryId(String repositoryId) {
        jdbcTemplate.update("DELETE FROM repository_tracker_settings WHERE repository_id = ?", repositoryId);
    }

    /**
     * Деактивировать настройки
     */
    public int deactivate(UUID id) {
        return jdbcTemplate.update(
                "UPDATE repository_tracker_settings SET is_active = false, updated_at = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now()),
                id
        );
    }

    /**
     * Активировать настройки
     */
    public int activate(UUID id) {
        return jdbcTemplate.update(
                "UPDATE repository_tracker_settings SET is_active = true, updated_at = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now()),
                id
        );
    }

    /**
     * RowMapper для преобразования ResultSet в RepositoryTrackerSettings
     */
    private static class RepositoryTrackerSettingsRowMapper implements RowMapper<RepositoryTrackerSettings> {
        @Override
        public RepositoryTrackerSettings mapRow(ResultSet rs, int rowNum) throws SQLException {
            RepositoryTrackerSettings settings = new RepositoryTrackerSettings();
            settings.setId(UUID.fromString(rs.getString("id")));
            settings.setRepositoryId(rs.getString("repository_id"));
            
            String trackerTypeStr = rs.getString("tracker_type");
            if (trackerTypeStr != null) {
                settings.setTrackerType(TrackerType.valueOf(trackerTypeStr));
            }
            
            settings.setBaseUrl(rs.getString("base_url"));
            settings.setAuthConfig(rs.getString("auth_config"));
            settings.setProjectId(rs.getString("project_id"));
            settings.setProjectName(rs.getString("project_name"));
            settings.setIsActive(rs.getBoolean("is_active"));
            
            Timestamp createdAt = rs.getTimestamp("created_at");
            if (createdAt != null) {
                settings.setCreatedAt(createdAt.toLocalDateTime());
            }
            
            Timestamp updatedAt = rs.getTimestamp("updated_at");
            if (updatedAt != null) {
                settings.setUpdatedAt(updatedAt.toLocalDateTime());
            }
            
            return settings;
        }
    }
}
