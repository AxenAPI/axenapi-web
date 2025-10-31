package pro.axenix_innovation.axenapi.web.service.git.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.ApplicationContext;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.exception.git.GitRepositoryException;
import pro.axenix_innovation.axenapi.web.exception.git.RepositoryNotFoundException;
import pro.axenix_innovation.axenapi.web.mapper.GitRepoMapper;
import pro.axenix_innovation.axenapi.web.model.GitRepoDto;
import pro.axenix_innovation.axenapi.web.repository.GitRepository;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService;

import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.RESP_UNEXPECTED_ERROR;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_GIT_REPOSITORY_NOT_FOUND;

@Slf4j
@Component
@RequiredArgsConstructor
@Profile("local")
public class GitRepositoryServiceImpl implements GitRepositoryService {

    private final GitRepository gitRepository;
    private final GitRepoMapper gitRepoMapper;

    private final MessageHelper messageHelper;
    private final ApplicationContext applicationContext;


    private static final String URL_PATTERN = "^\\s*(https?|ssh|git)://[\\w.\\-]+(:\\d+)?/.+\\s*$";

    private final Pattern urlRegex = Pattern.compile(URL_PATTERN);


    @Override
    public GitRepo getDocumentationGitRepository() {
        return gitRepository.findFirstByTypeAndEnabled(GitRepoType.DOCUMENTATION, true);
    }

    @Override
    @Transactional
    public List<GitRepo> getList() {
        List<GitRepo> gitRepos = gitRepository.findAll();
        log.info(messageHelper.getMessage("axenapi.info.git.get.list", gitRepos.size()));
        return gitRepos;
    }

    @Override
    public GitRepo getById(String id) {
        log.info(messageHelper.getMessage("axenapi.info.git.get"), id);
        return gitRepository.findById(id)
                .orElseThrow(() -> new RepositoryNotFoundException(
                        AppCodeMessageKey.REPOSITORY_NOT_FOUND,
                        Map.of("repositoryName", id.toString()),
                        WARN_GIT_REPOSITORY_NOT_FOUND.getCode(),
                        RESP_UNEXPECTED_ERROR.getMessageKey()
                ));

    }

    @Override
    @Transactional
    public void delete(String id) {
        log.info(messageHelper.getMessage("axenapi.info.git.delete"), id);
        gitRepository.deleteById(id);
    }

    @Override
    @Transactional
    public GitRepo put(String id, GitRepoDto gitRepoDto) {
        try {
            log.info(messageHelper.getMessage("axenapi.info.git.update"), id);
            updateUrl(gitRepoDto);
            GitRepo entity = getById(id);
            gitRepoMapper.fillEntity(gitRepoDto, entity);

            return gitRepository.save(entity);
        } catch (Exception e) {
            throw new GitRepositoryException(e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public GitRepo create(GitRepoDto gitRepoDto) {
        try {
            log.info(messageHelper.getMessage("axenapi.info.git.create"), gitRepoDto);

            // Validate URL if present
            if (gitRepoDto.getUrl() != null && !gitRepoDto.getUrl().isBlank()) {
                if (!urlRegex.matcher(gitRepoDto.getUrl()).matches()) {
                    throw new GitRepositoryException(
                            "url must be a valid URL (e.g., https://example.com/repo.git or ssh://user@host/repo.git)"
                    );
                }
            }

            updateUrl(gitRepoDto);
            
            // Check URL uniqueness
            if (gitRepoDto.getUrl() != null && gitRepository.existsByUrl(gitRepoDto.getUrl())) {
                throw new GitRepositoryException("Repository with this URL already exists");
            }
            
            GitRepo entity = gitRepoMapper.toGitRepo(gitRepoDto);
            // normalize localPath if provided
            if (entity.getLocalPath() != null && !entity.getLocalPath().isBlank()) {
                entity.setLocalPath(Paths.get(entity.getLocalPath()).toAbsolutePath().normalize().toString());
                // uniqueness validation for local_path if provided
                if (gitRepository.existsByLocalPath(entity.getLocalPath())) {
                    throw new GitRepositoryException("local_path must be unique");
                }
            }
            return gitRepository.save(entity);

        } catch (GitRepositoryException e) {
            throw e;
        } catch (Exception e) {
            throw new GitRepositoryException(e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public void changeActivation(String id, boolean activate) {
        log.info("Изменение флага активации репозитория {} на {}", id, activate);
        GitRepo repo = getById(id);

        if (activate) {
            // Disable all repos of the same type before enabling selected
            gitRepository.updateEnabledByType(repo.getType(), false);
        }

        // Perform the update. Do not rely on affected rows count since some DBs return 0 when value unchanged.
        gitRepository.updateEnabled(id, activate);
    }

    private NotFoundException prepareNotFoundException(String id) {
        return new RepositoryNotFoundException(
                AppCodeMessageKey.REPOSITORY_NOT_FOUND,
                Map.of("repositoryName", id),
                WARN_GIT_REPOSITORY_NOT_FOUND.getCode(),
                RESP_UNEXPECTED_ERROR.getMessageKey()
        );
    }

    @Override
    @Transactional
    public void updateLocalPath(String id, String localPath) {
        GitRepo repo = getById(id);
        // Preserve the path as provided (do not convert to OS-specific absolute path)
        String norm = (localPath != null && !localPath.isBlank()) ? localPath : null;
        repo.setLocalPath(norm);
        gitRepository.save(repo);
    }

    private void updateUrl(GitRepoDto gitRepoDto) {
        if (gitRepoDto.getUrl() != null) {
            gitRepoDto.setUrl(StringUtils.removeEnd(gitRepoDto.getUrl(), ".git"));
        }
    }

    @Override
    @Transactional
    public GitRepo changeActivationAndSync(String id, boolean activate) {
        // 1) Validate token if activating
        if (activate) {
            GitRepo repo = getById(id);
            LocalGitRepositoryService gitBranchService = applicationContext.getBean(LocalGitRepositoryService.class);
            
            // Validate token before activation
            if (!gitBranchService.validateToken(repo.getUrl(), repo.getToken())) {
                throw new GitRepositoryException("Invalid or expired Git token. Please update the token and try again.");
            }
        }
        
        // 2) Toggle activation (auto-deactivates previous active repo of the same type)
        changeActivation(id, activate);

        // 3) On enable -> ensure local repository is prepared (clone or update)
        if (activate) {
            // Acquire collaborators lazily to avoid circular dependency cycles
            LocalGitRepositoryService gitBranchService = applicationContext.getBean(LocalGitRepositoryService.class);
            GitCommandService gitCmd = applicationContext.getBean(GitCommandService.class);

            boolean matches = false;
            try {
                matches = gitBranchService.isActiveRepositoryClonedAndMatches();
            } catch (Exception e) {
                log.warn("Failed to check local repository match: {}", e.getMessage());
            }

            if (!matches) {
                // If local repo exists but does not match, remove it before clone
                try {
                    if (gitBranchService.isRepositoryExists()) {
                        gitBranchService.deleteLocalRepository();
                    }
                } catch (Exception e) {
                    log.warn("Failed to remove local documentation repository before reclone: {}", e.getMessage());
                }

                // Ensure DB has localPath set before clone
                try {
                    GitRepo current = getById(id);
                    if (current.getLocalPath() == null || current.getLocalPath().isBlank()) {
                        String suggested = suggestDefaultLocalPath(current.getUrl());
                        updateLocalPath(id, suggested);
                    }
                } catch (Exception e) {
                    log.warn("Failed to pre-set localPath for repo {}: {}", id, e.getMessage());
                }

                // Clone the active repository and persist localPath
                String localPath = gitCmd.cloneProject();
                try {
                    updateLocalPath(id, localPath);
                } catch (Exception e) {
                    log.warn("Failed to update localPath for repo {}: {}", id, e.getMessage());
                }
            } else {
                // If matches, perform update (fetch + rebase)
                gitCmd.updateRepository();
                // Ensure DB has normalized local_path so frontend uses correct base without duplication
                try {
                    String normalized = applicationContext.getBean(LocalGitRepositoryService.class).getRepositoryLocalPath();
                    if (normalized != null && !normalized.isBlank()) {
                        // Preserve original format
                        updateLocalPath(id, normalized);
                    }
                } catch (Exception e) {
                    log.warn("Failed to normalize/persist local_path after update for repo {}: {}", id, e.getMessage());
                }
            }

            // 3) Reload documentation context after successful switch (best-effort)
            try {
                applicationContext.getBean(DocumentationStatusService.class).getDocumentationStatus();
            } catch (Exception e) {
                log.debug("Documentation context refresh skipped: {}", e.getMessage());
            }
        }

        // 4) Return current repository state (with localPath if set)
        return getById(id);
    }

    private String suggestDefaultLocalPath(String url) {
        try {
            String project = extractRepoName(url);
            String home = System.getProperty("user.home");
            return Paths.get(home, "AxenAPI", "documentations", project).toAbsolutePath().normalize().toString();
        } catch (Exception e) {
            // Fallback to temp directory if anything goes wrong
            String project = extractRepoName(url);
            return Paths.get(System.getProperty("java.io.tmpdir"), "axenapi", project).toAbsolutePath().normalize().toString();
        }
    }

    private String extractRepoName(String url) {
        if (url == null || url.isBlank()) return "documentation";
        String u = url.trim();
        if (u.endsWith(".git")) u = u.substring(0, u.length() - 4);
        int idx = u.lastIndexOf('/');
        return idx >= 0 ? u.substring(idx + 1) : u;
    }
}
