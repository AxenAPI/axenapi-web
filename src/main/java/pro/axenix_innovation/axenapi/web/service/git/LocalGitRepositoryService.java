package pro.axenix_innovation.axenapi.web.service.git;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
@AllArgsConstructor
public class LocalGitRepositoryService {

    private final GitRepositoryService gitRepositoryService;
    private final MessageHelper messageHelper;

    public final static String DOC_REPOSITORY_PATH = System.getProperty("user.home") + "/AxenAPI/documentations/articles";
    public final static String DEFAULT_MAIN_BRANCH = "develop";

    public String getRepositoryUrl() {
        GitRepo gitRepository = gitRepositoryService.getDocumentationGitRepository();

        return Optional.ofNullable(gitRepository)
                .orElseThrow(() -> new RuntimeException("Git repository to clone not found"))
                .getUrl();
    }

    public String getRepositoryToken() {
        GitRepo gitRepository = gitRepositoryService.getDocumentationGitRepository();

        return Optional.ofNullable(gitRepository)
                .orElseThrow(() -> new RuntimeException("Git repository to clone not found"))
                .getToken();

    }

    public boolean isRepositoryExists() {
        // проверяем наличие включенного репозитория для документации
        var rep = gitRepositoryService.getDocumentationGitRepository();

        if (rep == null || !Boolean.TRUE.equals(rep.getEnabled())) {
            return false;
        }

        File gitDir = new File(new File(DOC_REPOSITORY_PATH), ".git");

        // todo: добавить проверку совпадения remote с адресом репозитория
        return gitDir.exists() && gitDir.isDirectory();
    }

    public Repository getLocalGitRepository() {
        try {
            FileRepositoryBuilder repositoryBuilder = new FileRepositoryBuilder();
            return repositoryBuilder
                    .setGitDir(new File("%s/.git".formatted(DOC_REPOSITORY_PATH)))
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
        String res = url.trim();
        if (res.endsWith(".git")) res = res.substring(0, res.length() - 4);
        while (res.endsWith("/")) res = res.substring(0, res.length() - 1);
        return res;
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
        Path root = Paths.get(DOC_REPOSITORY_PATH).toAbsolutePath().normalize();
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
        return new UsernamePasswordCredentialsProvider("oauth2", getRepositoryToken());
    }

    public GitLabApi getGitLabApi() {
        try {
            URL uri = new URL(getRepositoryUrl());
            return new GitLabApi("%s://%s".formatted(uri.getProtocol(), uri.getHost()), getRepositoryToken());
        } catch (MalformedURLException e) {
            throw new RuntimeException(e);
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

    private boolean isNetwork(Throwable t) {
        Throwable cur = t;
        while (cur != null) {
            String name = cur.getClass().getName();
            String msg = cur.getMessage() != null ? cur.getMessage().toLowerCase() : "";
            if (name.contains("UnknownHostException") ||
                name.contains("ConnectException") ||
                name.contains("SocketTimeoutException") ||
                name.contains("NoRouteToHostException") ||
                name.contains("SSLException") ||
                msg.contains("unknown host") ||
                msg.contains("timed out") ||
                msg.contains("connection")) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    public List<BranchInfo> getBranches() {
        log.debug("Starting getBranches() method");

        if (!isRepositoryExists()) {
            log.warn("Repository not cloned, cannot fetch branches");
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_CLONED);
        }

        try (Git git = getClonedLocalGit()) {
            log.debug("Fetching branches from remote repository");

            git.fetch()
                    .setCredentialsProvider(getLocalCredentialsProvider())
                    .setRemoveDeletedRefs(true)
                    .call();
            log.debug("Successfully fetched branches from remote");

            Set<String> localBranches = git.branchList().call().stream()
                    .map(ref -> ref.getName().replace("refs/heads/", ""))
                    .collect(Collectors.toSet());
            log.debug("Found {} local branches: {}", localBranches.size(), localBranches);

            Set<String> remoteBranches = git.branchList()
                    .setListMode(ListBranchCommand.ListMode.REMOTE)
                    .call().stream()
                    .map(ref -> ref.getName().replace("refs/remotes/origin/", ""))
                    .collect(Collectors.toSet());
            log.debug("Found {} remote branches: {}", remoteBranches.size(), remoteBranches);

            Set<String> allBranches = new TreeSet<>();
            allBranches.addAll(localBranches);
            allBranches.addAll(remoteBranches);

            if (allBranches.isEmpty()) {
                log.error("No branches found in repository");
                throw new NotFoundException(AppCodeMessageKey.BRANCHES_ERROR_NOT_FOUND);
            }

            // Use dynamically resolved server default branch
            String baseBranch = getDefaultBranch(git);

            // Resolve base commit id from local or from remote if needed
            ObjectId baseId = git.getRepository().resolve("refs/heads/" + baseBranch);
            if (baseId == null) {
                // Fallback to plain branch name (for tests/mocks)
                baseId = git.getRepository().resolve(baseBranch);
            }
            if (baseId == null) {
                Ref remoteRef = git.getRepository().findRef("refs/remotes/origin/" + baseBranch);
                if (remoteRef == null) {
                    // Fallback to short remote ref name used in some tests/mocks
                    remoteRef = git.getRepository().findRef("origin/" + baseBranch);
                }
                if (remoteRef != null) {
                    baseId = remoteRef.getObjectId();
                }
            }
            if (baseId == null) {
                log.error("Base branch '{}' not found in repository", baseBranch);
                throw new NotFoundException(
                        AppCodeMessageKey.BRANCHES_ERROR_NOT_FOUND,
                        Map.of("branchName", baseBranch)
                );
            }

            String currentBranch = git.getRepository().getBranch();
            log.debug("Current branch: {}", currentBranch);

            List<BranchInfo> result = new ArrayList<>();

            for (String branch : allBranches) {
                boolean localExists = localBranches.contains(branch);
                boolean remoteExists = remoteBranches.contains(branch);

                BranchInfo.RemoteStatusEnum remoteStatus =
                        localExists && remoteExists ? BranchInfo.RemoteStatusEnum.PUBLISHED :
                                localExists ? BranchInfo.RemoteStatusEnum.LOCAL :
                                        BranchInfo.RemoteStatusEnum.REMOTE;

                BranchInfo.BaseStatusEnum baseStatus = BranchInfo.BaseStatusEnum.UNKNOWN;

                if (localExists) {
                    try (RevWalk walk = new RevWalk(git.getRepository())) {
                        RevCommit branchCommit = walk.parseCommit(
                                Objects.requireNonNull(git.getRepository().resolve(branch)));
                        RevCommit baseCommit = walk.parseCommit(baseId);

                        // отставание
                        walk.markStart(baseCommit);
                        walk.markUninteresting(branchCommit);

                        boolean isBehind = walk.next() != null;
                        baseStatus = isBehind ? BranchInfo.BaseStatusEnum.OUTDATED
                                : BranchInfo.BaseStatusEnum.ACTUAL;
                    } catch (Exception e) {
                        log.warn("Failed to determine base status for branch '{}': {}", branch, e.getMessage());
                    }
                }

                Instant lastCommit = null;
                Ref ref = localExists
                        ? git.getRepository().findRef(branch)
                        : git.getRepository().findRef("origin/" + branch);

                if (ref != null) {
                    try (RevWalk walk = new RevWalk(git.getRepository())) {
                        RevCommit commit = walk.parseCommit(ref.getObjectId());
                        lastCommit = commit.getAuthorIdent().getWhen().toInstant();
                    } catch (Exception e) {
                        log.warn("Failed to get last commit time for branch '{}': {}", branch, e.getMessage());
                    }
                }

                result.add(new BranchInfo(
                        branch,
                        branch.equals(currentBranch),
                        remoteStatus,
                        baseStatus,
                        lastCommit != null ? lastCommit.toString() : null
                ));
            }

            log.info("Successfully retrieved {} branches", result.size());
            return result;
        } catch (GitBranchesException e) {
            // Re-throw GitBranchesException as is (already logged)
            throw e;
        } catch (NotFoundException e) {
            // Re-throw NotFoundException as is (already logged)
            throw e;
        } catch (BadRequestException e) {
            // Re-throw BadRequestException as is (already logged)
            throw e;
        } catch (IOException e) {
            log.warn("IO error while fetching branches");
            throw new GitBranchesException("IO error", ERROR_BRANCH_INTERNAL);
        } catch (org.eclipse.jgit.api.errors.GitAPIException e) {
            String lower = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
            // Classify authorization
            if (lower.contains("not authorized") || lower.contains("authentication failed") || lower.contains("auth fail") || lower.contains(" 401")) {
                throw new GitAuthorizationException("unauthorized", ERROR_BRANCH_UNAUTHORIZED);
            }
            if (lower.contains("forbidden") || lower.contains("permission denied") || lower.contains("access denied") || lower.contains("insufficient") || lower.contains(" 403")) {
                throw new GitAuthorizationException("forbidden", ERROR_BRANCH_UNAUTHORIZED);
            }
            // Connectivity detection by message and cause chain
            if (lower.contains("unknownhost") || lower.contains("unknown host") || lower.contains("timed out") || lower.contains("connection") || isNetwork(e)) {
                log.warn("Network error while fetching branches");
                throw new GitBranchesException("Network error", ERROR_BRANCH_INTERNAL);
            }
            log.warn("Git API error while fetching branches");
            throw new GitBranchesException("Git API error", ERROR_BRANCH_INTERNAL);
        } catch (Exception e) {
            if (isNetwork(e)) {
                log.warn("Network error while fetching branches");
                throw new GitBranchesException("Network error", ERROR_BRANCH_INTERNAL);
            }
            log.error("Unexpected error while fetching branches");
            throw new GitBranchesException("Unexpected error", ERROR_BRANCH_INTERNAL);
        }
    }

}
