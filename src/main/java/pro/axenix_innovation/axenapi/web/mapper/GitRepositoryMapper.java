package pro.axenix_innovation.axenapi.web.mapper;

import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoAuthType;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;

import java.sql.ResultSet;
import java.sql.SQLException;

@Component
public class GitRepositoryMapper implements RowMapper<GitRepo> {

    @Override
    public @NotNull GitRepo mapRow(final ResultSet resultSet, final int rowNum) throws SQLException {
        String authType = resultSet.getString("auth_type");
        String type = resultSet.getString("type");

        return GitRepo.builder()
                .id(resultSet.getString("id"))
                .service(resultSet.getString("service"))
                .url(resultSet.getString("url"))
                .authType(authType == null ? null : GitRepoAuthType.valueOf(authType))
                .token(resultSet.getString("token"))
                .login(resultSet.getString("login"))
                .password(resultSet.getString("password"))
                .status(resultSet.getString("status"))
                .type(type == null ? null : GitRepoType.valueOf(type))
                .enabled(resultSet.getBoolean("enabled"))
                .localPath(resultSet.getString("local_path"))
                .build();
    }
}
