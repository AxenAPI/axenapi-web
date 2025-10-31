package pro.axenix_innovation.axenapi.web.service.git;

import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Lazy;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ListBranchCommand;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.gitlab4j.api.GitLabApi;
import org.gitlab4j.api.GitLabApiException;
import org.gitlab4j.api.models.Project;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.exception.git.GitAuthorizationException;
import pro.axenix_innovation.axenapi.web.exception.git.GitBranchesException;
import pro.axenix_innovation.axenapi.web.model.BranchInfo;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.ERROR_BRANCH_INTERNAL;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.ERROR_BRANCH_UNAUTHORIZED;

@Slf4j
@Service
@RequiredArgsConstructor
public class LocalGitRepositoryService {

    @Lazy
    private final GitRepositoryService gitRepositoryService;
    private final MessageHelper messageHelper;
    private final GitExceptionResolver gitExceptionResolver;

    @Autowired
    private ApplicationContext applicationContext;

    private volatile String overrideRepositoryUrl;
    private volatile UsernamePasswordCredentialsProvider overrideCredentials;

    public final static String DEFAULT_MAIN_BRANCH = "develop";

    /**
     * Returns local filesystem path for the active documentation repository.
     * Uses GitRepo.localPath from DB; returns null if not set.
     */
    public String getRepositoryLocalPath() {
        GitRepo gitRepository = gitRepositoryService.getDocumentationGitRepository();
        if (gitRepository == null) return null;
        String lp = gitRepository.getLocalPath();
        if (lp == null || lp.isBlank()) return null;
        try {
            Path p = Paths.get(lp).toAbsolutePath().normalize();
            // Если по ошибке сохранён путь до .git, вернём его родитель как рабочее дерево
            if (p.getFileName() != null && ".git".equals(p.getFileName().toString())) {
                Path parent = p.getParent();
                return parent != null ? parent.toAbsolutePath().normalize().toString() : p.toAbsolutePath().normalize().toString();
            }
            return p.toString();
        } catch (Exception e) {
            return lp;
        }
    }

    public String getRepositoryUrl() {
        if (overrideRepositoryUrl != null && !overrideRepositoryUrl.isBlank()) {
            return normalizeUrl(overrideRepositoryUrl);
        }
        GitRepo gitRepository = gitRepositoryService.getDocumentationGitRepository();

        GitRepo repo = Optional.ofNullable(gitRepository)
                .orElseThrow(() -> new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_FOUND));
        String url = repo.getUrl();
        if (url == null || url.isBlank()) {
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_URL_NOT_CONFIGURED);
        }
        return normalizeUrl(url);
    }

    public String getRepositoryToken() {
        GitRepo gitRepository = gitRepositoryService.getDocumentationGitRepository();

        return Optional.ofNullable(gitRepository)
                .orElseThrow(() -> new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_FOUND))
                .getToken();

    }

    public boolean isRepositoryExists() {
        // проверяем наличие включенного репозитория для документации
        var rep = gitRepositoryService.getDocumentationGitRepository();
        if (rep == null || !Boolean.TRUE.equals(rep.getEnabled())) {
            return false;
        }
        String root = getRepositoryLocalPath();
        if (root == null || root.isBlank()) return false;

        // Проверяем, существует ли папка на диске
        Path repoPath = Paths.get(root);
        if (!Files.exists(repoPath)) {
            log.warn("Локальная папка репозитория не существует: {}", root);
            return false;
        }

        File gitDir = new File(new File(root), ".git");
        return gitDir.exists() && gitDir.isDirectory();
    }

    /**
     * Удаляет локальный репозиторий и клонирует его заново.
     */
    public void recloneRepository() throws IOException {
        log.info("Попытка повторного клонирования репозитория...");
        GitRepo gitRepo = gitRepositoryService.getDocumentationGitRepository();
        if (gitRepo == null) {
            log.error("Нет активного репозитория для клонирования.");
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_FOUND);
        }

        // Удаляем старую папку
        deleteLocalRepository();

        // Клонируем заново через GitCommandService
        GitCommandService gitCmd = applicationContext.getBean(GitCommandService.class);
        String localPath = gitCmd.cloneProject();
        log.info("Репозиторий успешно переклонирован в: {}", localPath);

        // Обновляем путь в БД
        gitRepositoryService.updateLocalPath(gitRepo.getId(), localPath);
    }

    public Repository getLocalGitRepository() {
        try {
            FileRepositoryBuilder repositoryBuilder = new FileRepositoryBuilder();
            return repositoryBuilder
                    .setGitDir(new File("%s/.git".formatted(getRepositoryLocalPath())))
                    .readEnvironment()
                    .findGitDir()
                    .setMustExist(true)
                    .build();
        } catch (IOException e) {
            throw new RuntimeException("Could not get git repository", e);
        }
    }

    public Git getClonedLocalGit() {
        return new Git(getLocalGitRepository());
    }

    /**
     * Reads remote.origin.url of the locally cloned repository (if present).
     * Returns Optional.empty() if repository is not present or URL cannot be read.
     */
    public Optional<String> getLocalRemoteUrl() {
        if (!isRepositoryExists()) return Optional.empty();
        try {
            Repository repo = getLocalGitRepository();
            StoredConfig config = repo.getConfig();
            String url = config.getString("remote", "origin", "url");
            if (url == null || url.isBlank()) return Optional.empty();
            return Optional.of(normalizeUrl(url));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /** Normalizes repository URL for comparison (removes trailing .git and trailing slashes). */
    private String normalizeUrl(String url) {
        if (url == null) return "";
        String res = url.trim();
        if (res.endsWith(".git")) res = res.substring(0, res.length() - 4);
        while (res.endsWith("/")) res = res.substring(0, res.length() - 1);
        return res;
    }

    /** Extract repository name from URL for default directory naming. */
    private String extractRepoName(String url) {
        if (url == null || url.isBlank()) return "documentation";
        String u = url.trim();
        if (u.endsWith(".git")) u = u.substring(0, u.length() - 4);
        int idx = u.lastIndexOf('/');
        return idx >= 0 ? u.substring(idx + 1) : u;
    }

    /**
     * Checks whether a local repository exists and its remote.origin.url matches the active repo URL from DB.
     */
    public boolean isActiveRepositoryClonedAndMatches() {
        if (!isRepositoryExists()) return false;
        String active = normalizeUrl(getRepositoryUrl());
        Optional<String> local = getLocalRemoteUrl();
        return local.map(active::equals).orElse(false);
    }

    /** Deletes the local documentation repository directory recursively. */
    public void deleteLocalRepository() throws IOException {
        String localPath = getRepositoryLocalPath();
        if (localPath == null) {
            log.warn("Repository local path is null, nothing to delete");
            return;
        }
        Path root = Paths.get(localPath).toAbsolutePath().normalize();
        if (!Files.exists(root)) return;
        // delete .git and all content
        try (var walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
    }

    public UsernamePasswordCredentialsProvider getLocalCredentialsProvider() {
        // При использовании Personal Access Token username игнорируется GitLab
        // Можно использовать любое значение, стандартное значение - "oauth2"
        String token = getRepositoryToken();
        if (token == null) token = "";
        return new UsernamePasswordCredentialsProvider("oauth2", token);
    }

    // Set per-request overrides
    public void setRepositoryUrlOverride(String url) {
        this.overrideRepositoryUrl = url;
    }

    public void setLocalCredentialsProviderOverride(UsernamePasswordCredentialsProvider provider) {
        this.overrideCredentials = provider;
    }

    public GitLabApi getGitLabApi() {
        try {
            URL uri = new URL(getRepositoryUrl());
            return new GitLabApi("%s://%s".formatted(uri.getProtocol(), uri.getHost()), getRepositoryToken());
        } catch (MalformedURLException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Validates if the provided token is valid by making a test API call to GitLab.
     * @param url Repository URL
     * @param token Access token to validate
     * @return true if token is valid, false otherwise
     */
    public boolean validateToken(String url, String token) {
        if (token == null || token.trim().isEmpty()) {
            log.warn("Token validation failed: token is null or empty");
            return false;
        }

        try {
            URL uri = new URL(url);
            String baseUrl = "%s://%s".formatted(uri.getProtocol(), uri.getHost());
            
            log.info("Validating token for URL: {}", baseUrl);
            
            try (GitLabApi gitLabApi = new GitLabApi(baseUrl, token)) {
                // Try to get current user - this will fail if token is invalid
                var user = gitLabApi.getUserApi().getCurrentUser();
                log.info("Token validation successful for user: {}", user.getUsername());
                return true;
            }
        } catch (GitLabApiException e) {
            log.warn("Token validation failed: GitLab API error (status: {}): {}", e.getHttpStatus(), e.getMessage());
            return false;
        } catch (MalformedURLException e) {
            log.error("Token validation failed: Invalid URL format: {}", url);
            return false;
        } catch (Exception e) {
            log.error("Token validation failed: Unexpected error: {}", e.getMessage(), e);
            return false;
        }
    }

    public Project getGitLabApiProject() throws GitLabApiException {
        GitRepo gitRepository = gitRepositoryService.getDocumentationGitRepository();
        List<String> parts = Arrays.stream(gitRepository.getUrl().split("/"))
                .filter(s -> !s.isEmpty())
                .toList();

        return getGitLabApi().getProjectApi().getProject(parts.get(parts.size() - 2), parts.getLast());
    }

    /**
     * Returns the repository default branch name determined dynamically.
     * Resolution order:
     * 1) origin/HEAD target (remote default branch)
     * 2) GitLab project default branch
     * 3) Fallback to DEFAULT_MAIN_BRANCH
     */
    public String getDefaultBranch() {
        // Try to resolve from origin/HEAD using a fresh Git instance if repo exists
        try (Git git = getClonedLocalGit()) {
            if (isRepositoryExists()) {
                Ref originHead = git.getRepository().exactRef("refs/remotes/origin/HEAD");
                if (originHead != null && originHead.getTarget() != null) {
                    String full = originHead.getTarget().getName();
                    if (full != null && full.startsWith("refs/remotes/origin/")) {
                        return full.replace("refs/remotes/origin/", "");
                    }
                }
            }
        } catch (Exception ignored) { }

        // Try GitLab project's default branch
        try {
            Project project = getGitLabApiProject();
            if (project != null && project.getDefaultBranch() != null && !project.getDefaultBranch().isBlank()) {
                return project.getDefaultBranch();
            }
        } catch (Exception ignored) { }

        // Fallback constant
        return DEFAULT_MAIN_BRANCH;
    }

    /**
     * Overload that uses provided Git instance to avoid opening new repository (useful for tests and current ops).
     */
    public String getDefaultBranch(Git git) {
        try {
            if (git != null) {
                Ref originHead = git.getRepository().exactRef("refs/remotes/origin/HEAD");
                if (originHead != null && originHead.getTarget() != null) {
                    String full = originHead.getTarget().getName();
                    if (full != null && full.startsWith("refs/remotes/origin/")) {
                        return full.replace("refs/remotes/origin/", "");
                    }
                }
            }
        } catch (Exception ignored) { }

        // Fallback to no-arg resolution (GitLab default or constant)
        return getDefaultBranch();
    }
}
