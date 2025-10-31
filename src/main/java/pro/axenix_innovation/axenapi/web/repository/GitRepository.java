package pro.axenix_innovation.axenapi.web.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;
import pro.axenix_innovation.axenapi.web.mapper.GitRepositoryMapper;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 *     Репозиторий для таблицы gitrepo
 */
@Repository
@RequiredArgsConstructor
public class GitRepository {

    private final JdbcTemplate jdbcTemplate;
    private final GitRepositoryMapper gitRepositoryMapper;

    /**
     * Находит первую запись в таблице GitRepo по заданному типу и статусу активности.
     *
     * @param type тип репозитория {@link GitRepoType}.
     * @param enabled флаг активности репозитория (true - активен, false - неактивен).
     * @return первый найденный объект GitRepo, соответствующий заданным критериям,
     *         или null, если записей нет.
     */
    public GitRepo findFirstByTypeAndEnabled(GitRepoType type, Boolean enabled) {
        List<GitRepo> gitRepos = jdbcTemplate.query(
                "select id, service, url, auth_type, token, login, password, status, type, enabled, local_path from gitrepo where type = ? and enabled = ? limit 1",
                gitRepositoryMapper,
                type.name(),
                enabled
        );

        return gitRepos.isEmpty() ? null : gitRepos.getFirst();
    }

    public List<GitRepo> findAll() {
        return jdbcTemplate.query(
                "select id, service, url, auth_type, token, login, password, status, type, enabled, local_path from gitrepo",
                gitRepositoryMapper
        );
    }

    public Optional<GitRepo> findById(String id) {
        try {
            GitRepo repo = jdbcTemplate.queryForObject(
                    "select id, service, url, auth_type, token, login, password, status, type, enabled, local_path from gitrepo where id = ?",
                    gitRepositoryMapper,
                    id
            );
            return Optional.of(repo);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    public void deleteById(String id) {
        jdbcTemplate.update("delete from gitrepo where id = ?", id);
    }

    public GitRepo save(GitRepo entity) {
        if (entity.getId() != null && findById(entity.getId()).isPresent()) {
            return update(entity);
        }

        String id = entity.getId() != null ? entity.getId() : UUID.randomUUID().toString();
        jdbcTemplate.update(
            "insert into gitrepo(id, service, url, auth_type, token, login, password, status, type, enabled, local_path) " +
                "values (?,?,?,?,?,?,?,?,?,?,?)",
            id,
            entity.getService(),
            entity.getUrl(),
            entity.getAuthType() == null ? null : entity.getAuthType().name(),
            entity.getToken(),
            entity.getLogin(),
            entity.getPassword(),
            entity.getStatus(),
            entity.getType() == null ? null : entity.getType().name(),
            entity.getEnabled(),
            entity.getLocalPath()
        );
        entity.setId(id);
        return entity;
    }

    public int updateEnabled(String id, boolean enabled) {
        return jdbcTemplate.update(
                "update gitrepo set enabled=? where id=?",
                enabled,
                id
        );
    }

    public int updateEnabledByType(GitRepoType type, boolean enabled) {
        return jdbcTemplate.update(
                "update gitrepo set enabled=? where type=?",
                enabled,
                type == null ? null : type.name()
        );
    }

    public boolean existsByLocalPath(String localPath) {
        if (localPath == null) return false;
        Boolean exists = jdbcTemplate.queryForObject(
                "select exists(select 1 from gitrepo where local_path = ?)",
                Boolean.class,
                localPath
        );
        return Boolean.TRUE.equals(exists);
    }

    public boolean existsByUrl(String url) {
        if (url == null) return false;
        Boolean exists = jdbcTemplate.queryForObject(
                "select exists(select 1 from gitrepo where url = ?)",
                Boolean.class,
                url
        );
        return Boolean.TRUE.equals(exists);
    }

    public GitRepo update(GitRepo entity) {
        jdbcTemplate.update(
                "update gitrepo set service=?, url=?, auth_type=?, token=?, login=?, password=?, status=?, type=?, enabled=?, local_path=? where id=?",
                entity.getService(),
                entity.getUrl(),
                entity.getAuthType() == null ? null : entity.getAuthType().name(),
                entity.getToken(),
                entity.getLogin(),
                entity.getPassword(),
                entity.getStatus(),
                entity.getType() == null ? null : entity.getType().name(),
                entity.getEnabled(),
                entity.getLocalPath(),
                entity.getId()
        );
        return entity;
    }

    public void deleteAll() {
        jdbcTemplate.update("delete from gitrepo");
    }

    /**
     * Находит репозиторий по имени сервиса и типу.
     *
     * @param service имя сервиса (например, "docs-service")
     * @param type тип репозитория (например, "DOCUMENTATION")
     * @return Optional<GitRepo>, пустой если не найден
     */
    public Optional<GitRepo> findByServiceAndType(String service, String type) {
        try {
            GitRepo repo = jdbcTemplate.queryForObject(
                    "SELECT id, service, url, auth_type, token, login, password, status, type, enabled, local_path " +
                            "FROM gitrepo " +
                            "WHERE service = ? AND type = ?",
                    gitRepositoryMapper,
                    service,
                    type
            );
            return Optional.of(repo);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }
}
