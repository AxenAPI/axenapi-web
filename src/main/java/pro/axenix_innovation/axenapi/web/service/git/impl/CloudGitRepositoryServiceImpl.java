package pro.axenix_innovation.axenapi.web.service.git.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.client.AdminApiClient;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.model.GitRepoDto;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
@Profile("cloud")
public class CloudGitRepositoryServiceImpl implements GitRepositoryService {

    private final AdminApiClient adminApiClient;

    public List<GitRepo> getList(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID is required");
        }
        log.debug("Fetching repositories for user: {}", userId);
        return adminApiClient.getUserRepositories(userId);
    }

    public GitRepo getDocumentationGitRepository(String userId) {
        return getList(userId).stream()
                .filter(r -> Boolean.TRUE.equals(r.getEnabled()))
                .findFirst()
                .orElse(null);
    }

    @Override
    public GitRepo getDocumentationGitRepository() {
        return null;
    }

    @Override
    public List<GitRepo> getList() {
        return List.of();
    }

    @Override
    public GitRepo getById(String id) {
        return null;
    }

    @Override
    public void delete(String id) {

    }

    @Override
    public GitRepo put(String id, GitRepoDto gitRepoDto) {
        return null;
    }

    @Override
    public GitRepo create(GitRepoDto gitRepoDto) {
        return null;
    }

    @Override
    public void changeActivation(String id, boolean activate) {

    }

    @Override
    public void updateLocalPath(String id, String localPath) {

    }

    @Override
    public GitRepo changeActivationAndSync(String id, boolean activate) {
        return null;
    }
}