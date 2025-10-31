package pro.axenix_innovation.axenapi.web.service.git.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.jgit.api.*;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.TransportException;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.transport.PushResult;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.RemoteRefUpdate;
import org.gitlab4j.api.GitLabApi;
import org.gitlab4j.api.GitLabApiException;
import org.gitlab4j.api.models.MergeRequest;
import org.gitlab4j.api.models.Project;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.exception.git.*;
import pro.axenix_innovation.axenapi.web.model.BranchInfo;
import pro.axenix_innovation.axenapi.web.model.GitRepositoryInfo;
import pro.axenix_innovation.axenapi.web.service.BranchService;
import pro.axenix_innovation.axenapi.web.service.DocumentationProvider;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.GitExceptionResolver;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.util.WithGitLock;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

@Slf4j
@Service
@RequiredArgsConstructor
@WithGitLock
public class GitCommandServiceImpl implements GitCommandService {
    private static final String REFS_REMOTES = "refs/remotes";
    private static final String REMOTE_NAME = "origin";

    private final MessageHelper messageHelper;
    private final LocalGitRepositoryService localGitRepositoryService;
    private final DocumentationProvider documentationProvider;
    private final GitExceptionResolver gitExceptionResolver;
    private final BranchService branchService;
    private final pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService gitRepositoryService;

    @Override
    public String cloneProject() {
        log.info("Starting cloneProject() - checking local repository existence at: {}", localGitRepositoryService.getRepositoryLocalPath());
        try {
            String targetDir = null;
            if (!localGitRepositoryService.isRepositoryExists() || !localGitRepositoryService.isActiveRepositoryClonedAndMatches()) {
                // Удаляем существующий репозиторий, если он не совпадает с настройками
                if (localGitRepositoryService.isRepositoryExists()) {
                    log.info("Local repository exists but does not match settings. Removing...");
                    localGitRepositoryService.deleteLocalRepository();
                }

                String repoUrl = localGitRepositoryService.getRepositoryUrl();
                String configuredDir = localGitRepositoryService.getRepositoryLocalPath();
                log.info("Local repository not found or does not match. Cloning from '{}'{} (all branches)", repoUrl,
                    (configuredDir != null && !configuredDir.isBlank())
                        ? " into '" + Paths.get(configuredDir).toAbsolutePath().normalize() + "'"
                        : " into default location");
                Git cloned = cloneCommand(configuredDir);
                String actualDir;
                try {
                    File gitDir = cloned.getRepository().getDirectory();
                    File workTree = (gitDir != null) ? gitDir.getParentFile() : null;
                    actualDir = (workTree != null) ? workTree.getAbsolutePath() : (gitDir != null ? gitDir.getAbsolutePath() : null);
                } catch (Exception ex) {
                    actualDir = configuredDir;
                }
                if (actualDir == null || actualDir.isBlank()) {
                    throw new RuntimeException("Failed to resolve local path after clone");
                }
                targetDir = Paths.get(actualDir).toAbsolutePath().normalize().toString();
                log.info("Clone completed. Initializing repository metadata");
                ensureRootMetaAfterClone(targetDir);
            } else {
                log.info("Local repository already exists and matches settings. Skipping clone.");
                // Derive current working tree path
                String lp = localGitRepositoryService.getRepositoryLocalPath();
                if (lp != null && !lp.isBlank()) {
                    targetDir = Paths.get(lp).toAbsolutePath().normalize().toString();
                } else {
                    try {
                        File gitDir = localGitRepositoryService.getClonedLocalGit().getRepository().getDirectory();
                        File workTree = (gitDir != null) ? gitDir.getParentFile() : null;
                        if (workTree != null) {
                            targetDir = workTree.getAbsolutePath();
                        } else if (gitDir != null) {
                            targetDir = gitDir.getAbsolutePath();
                        } else {
                            throw new RuntimeException("Active documentation repository localPath is not configured in DB");
                        }
                    } catch (Exception ex) {
                        throw new RuntimeException("Failed to resolve local path from existing repository; configure localPath in DB", ex);
                    }
                }
            }
            String path = targetDir;
            try {
                var active = gitRepositoryService.getDocumentationGitRepository();
                if (active != null && (active.getLocalPath() == null || !active.getLocalPath().equals(path))) {
                    gitRepositoryService.updateLocalPath(active.getId(), path);
                }
            } catch (Exception ex) {
                log.warn("Failed to persist local_path for active documentation repo: {}", ex.getMessage());
            }
            log.info("cloneProject() finished. Local repository path: {}", path);
            return path;
        } catch (RepositoryNotFoundException e) {
            log.error("Clone failed: repository not found: {}", e.getMessage());
            throw new CloneRepositoryNotFoundException(e.getMessage());
        } catch (BranchNotFoundException e) {
            log.error("Clone failed: branch not found: {}", e.getMessage());
            throw new CloneBranchNotFoundException(e.getMessage());
        } catch (TransportException e) {
            log.warn("Clone failed due to transport error: {}", e.getMessage());
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_FOUND);
        } catch (Exception e) {
            log.error("Clone failed with unexpected error ({}): {}", e.getClass().getSimpleName(), e.getMessage(), e);
            gitExceptionResolver.handleNetworkException(e);
            throw new GitCloneException("Failed to clone repository: %s".formatted(e.getMessage()));
        }
    }

    private void ensureRootMetaAfterClone(String repoDir) {
        try {
            Path repoPath = Paths.get(repoDir).toAbsolutePath().normalize();
            if (!Files.exists(repoPath)) return;

            String projectName = extractRepoName(localGitRepositoryService.getRepositoryUrl());
            if (projectName == null || projectName.isBlank()) {
                projectName = repoPath.getFileName().toString();
            }

            Path indexFile = repoPath.resolve("_index.json");
            ObjectMapper mapper = new ObjectMapper();
            ObjectNode rootIdx;

            // Пытаемся прочитать существующий _index.json
            if (Files.exists(indexFile)) {
                try {
                    rootIdx = (ObjectNode) mapper.readTree(indexFile.toFile());
                } catch (Exception e) {
                    log.warn("Failed to parse _index.json, recreating: {}", e.getMessage());
                    rootIdx = null;
                }
            } else {
                rootIdx = null;
            }

            // Создаём/восстанавливаем корневой индекс
            if (rootIdx == null) {
                rootIdx = mapper.createObjectNode();
                rootIdx.put("id", UUID.randomUUID().toString());
                rootIdx.put("title", projectName);
                rootIdx.put("depth", 0);
                rootIdx.put("level", 0);
                rootIdx.set("tags", mapper.createArrayNode());
                rootIdx.set("child_pages", mapper.createArrayNode());
            } else {
                // Обновляем/гарантируем наличие полей
                if (!rootIdx.has("id")) {
                    rootIdx.put("id", UUID.randomUUID().toString());
                }
                if (!rootIdx.has("title") || rootIdx.get("title").asText().isBlank()) {
                    rootIdx.put("title", projectName);
                }
                rootIdx.put("depth", 0);
                rootIdx.put("level", 0);
            }

            // Создаём <projectName>.md
            Path projectMarkdown = repoPath.resolve(projectName + ".md");
            if (!Files.exists(projectMarkdown)) {
                Files.writeString(projectMarkdown, "# " + projectName + System.lineSeparator(), StandardCharsets.UTF_8);
                log.debug("Created root markdown: {}", projectMarkdown);
            }

            // Сканируем подкаталоги
            ArrayNode childPages = rootIdx.has("child_pages") && rootIdx.get("child_pages").isArray()
                    ? (ArrayNode) rootIdx.get("child_pages")
                    : mapper.createArrayNode();

            Set<String> existingDirs = new HashSet<>();
            for (JsonNode child : childPages) {
                if (child.has("dir_name")) {
                    existingDirs.add(child.get("dir_name").asText());
                }
            }

            try (var dirs = Files.list(repoPath)) {
                dirs.filter(Files::isDirectory)
                        .filter(dir -> !isServiceDirectory(dir))
                        .forEach(dir -> {
                            String dirName = dir.getFileName().toString();
                            if (existingDirs.contains(dirName)) return; // уже есть

                            String childId = UUID.randomUUID().toString();
                            boolean hasChildren = documentationProvider.hasChildren(String.valueOf(dir));
                            ObjectNode child = mapper.createObjectNode();
                            child.put("id", childId);
                            child.put("title", dirName);
                            child.put("dir_name", dirName);
                            child.put("order", 0);
                            child.put("has_children", hasChildren);
                            child.set("tags", mapper.createArrayNode());
                            child.set("child_pages", mapper.createArrayNode());
                            childPages.add(child);
                        });
            }

            rootIdx.set("child_pages", childPages);

            // Сохраняем
            Files.createDirectories(repoPath);
            mapper.writeValue(indexFile.toFile(), rootIdx);
            log.info("Repository root metadata initialized successfully at {}", repoPath);

        } catch (Exception e) {
            log.warn("Failed to initialize repository root metadata: {}", e.getMessage(), e);
        }
    }

    private String extractRepoName(String url) {
        if (url == null || url.isBlank()) return "documentation";
        String u = url.trim();
        if (u.endsWith(".git")) u = u.substring(0, u.length() - 4);
        int idx = u.lastIndexOf('/');
        return idx >= 0 ? u.substring(idx + 1) : u;
    }

    /**
     * Check if directory is a service/system directory that should not be registered as documentation page
     */
    private boolean isServiceDirectory(Path dir) {
        String name = dir.getFileName().toString();
        return name.startsWith(".") || // .git, .idea, .vscode, etc.
               name.equals("node_modules") ||
               name.equals("target") ||
               name.equals("build") ||
               name.equals("dist") ||
               name.equals("out");
    }

    private void checkExistence() {
        if (!localGitRepositoryService.isRepositoryExists()) {
            log.warn("Git repository is not cloned or disabled. Path: {}", localGitRepositoryService.getRepositoryLocalPath());
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_CLONED);
        }
    }

    /**
     * Проверяет существование локального репозитория и при необходимости клонирует его.
     */
    private void ensureRepositoryExists() {
        if (!localGitRepositoryService.isRepositoryExists() || !localGitRepositoryService.isActiveRepositoryClonedAndMatches()) {
            log.warn("Локальный репозиторий не существует или не совпадает с настройками. Попытка повторного клонирования...");
            try {
                localGitRepositoryService.recloneRepository();
            } catch (IOException e) {
                log.error("Не удалось переклонировать репозиторий: {}", e.getMessage(), e);
                throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_CLONED);
            }
        }
    }

    private Git getLocalGit() {
        ensureRepositoryExists(); // Проверяем и при необходимости клонируем
        return localGitRepositoryService.getClonedLocalGit();
    }

    @Override
    public boolean hasChanged() {
        log.info("Проверка незафиксированных изменений репозитория");

        try {
            getLocalGit();
            Status status = getLocalGit().status().call();

            return !status.getAdded().isEmpty() ||
                !status.getChanged().isEmpty() ||
                !status.getRemoved().isEmpty() ||
                !status.getModified().isEmpty();
        } catch (GitAPIException e) {
            var msg = "Ошибка при проверке незафиксированных изменений репозитория: %s}".formatted(e.getMessage());

            log.error(msg, e);

            throw new RuntimeException(msg, e);
        }
    }

    private boolean fetch(Git git) {
        try {
            git.fetch()
                .setCredentialsProvider(localGitRepositoryService.getLocalCredentialsProvider())
                .setRemoveDeletedRefs(true)
                .call();

            return true;
        } catch (Exception e) {
            log.error("Ошибка при выполнении команды `fetch`", e);
            return false;
        }
    }

    @Override
    public void createCommit() {
        log.info("Starting createCommit()");

        try {
            commitCommand();
            log.info("Commit created successfully");
        } catch (GitAPIException | GitLabApiException | IOException e) {
            log.error("Failed to create commit: {}", e.getMessage(), e);
            throw new GitException(
                    "Failed to create commit", RESP_ERROR_COMMIT_DOC, HttpStatus.BAD_REQUEST
            );
        }
    }

    @Override
    public void addFile(String docPath) {
        log.info("Adding file to git index: {}", docPath);
        try {
            addCommand(docPath);
            log.info("File added to index: {}", docPath);
        } catch (GitAPIException e) {
            log.error("Failed to add file '{}': {}", docPath, e.getMessage(), e);
            throw new GitException(
                    "Failed to add file", RESP_ERROR_ADD_DOC, HttpStatus.BAD_REQUEST
            );
        }
    }

    @Override
    public String createMergeRequest(String title) {
        log.info("Starting createMergeRequest() with title='{}'", title);
        try {
            pushCommand();
            String url = createMergeRequestCommand(title);
            log.info("Merge request created or reused: {}", url);
            return url;
        } catch (TransportException e) {
            String msg = e.getMessage() != null ? e.getMessage() : "";
            log.warn("TransportException while creating MR: {}", msg);
            if (msg.contains("non-fast-forward") || msg.contains("fetch first") ||
                    msg.contains("update was rejected") || msg.contains("stale info")) {
                throw new GitException(
                        "Failed to create merge request: local branch is outdated; pull required",
                        RESP_ERROR_DOC_CREATE_MR,
                        HttpStatus.BAD_REQUEST
                );
            }
            throw new GitException(
                    "Failed to create merge request: %s".formatted(e.getMessage()),
                    RESP_ERROR_DOC_CREATE_MR,
                    HttpStatus.INTERNAL_SERVER_ERROR
            );
        } catch (GitAPIException | GitLabApiException | IOException e) {
            log.error("Failed to create merge request: {}", e.getMessage(), e);
            HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
            if (e instanceof GitLabApiException gl) {
                Integer hs = gl.getHttpStatus();
                if (hs != null) {
                    if (hs == 401) {
                        status = HttpStatus.UNAUTHORIZED;
                        log.warn("GitLab authorization failed (401) during MR creation: invalid token or authentication failed");
                    } else if (hs == 403) {
                        status = HttpStatus.FORBIDDEN;
                        log.warn("GitLab authorization forbidden (403) during MR creation: insufficient permissions");
                    } else if (hs >= 500) {
                        status = HttpStatus.BAD_GATEWAY;
                    }
                }
            }
            gitExceptionResolver.handleNetworkException(e);
            throw new GitException(
                    "Failed to create merge request",
                    RESP_ERROR_DOC_CREATE_MR,
                    status
            );
        }
    }

    private Git cloneCommand(String targetDir) throws GitLabApiException, GitAPIException {
        String url = localGitRepositoryService.getRepositoryUrl();
        CloneCommand builder = Git.cloneRepository()
            .setURI(url)
            .setCredentialsProvider(localGitRepositoryService.getLocalCredentialsProvider())
            .setCloneAllBranches(true);
        if (targetDir != null && !targetDir.isBlank()) {
            File dir = new File(targetDir);
            // Ensure parent directories exist
            try {
                Path parent = dir.toPath().getParent();
                if (parent != null) Files.createDirectories(parent);
            } catch (IOException ex) {
                throw new RuntimeException("Failed to create parent directories for clone dir: " + targetDir, ex);
            }
            log.debug("Executing Git.cloneRepository into explicit dir: url='{}', dir='{}', allBranches=true", url, dir.getAbsolutePath());
            builder.setDirectory(dir);
        } else {
            log.debug("Executing Git.cloneRepository into default dir: url='{}', allBranches=true", url);
        }
        return builder.call();
    }

    private void addCommand(String docPath) throws GitAPIException {
        var git = getLocalGit();
        log.debug("git add: {}", docPath);
        docPath = docPath.trim();
        //remove first '/' if exists in docPath
        if(docPath.charAt(0) == '/') {
            docPath =  docPath.substring(1);
        }
        // Also remove "./" prefix if present
        if(docPath.startsWith("./")) {
            docPath = docPath.substring(2);
        }
        log.debug("git add fixed docpath: {}", docPath);

        // Получаем статус перед добавлением
        Status statusBefore = git.status().call();
        log.debug("Status before add: added={}, changed={}, removed={}, missing={}, modified={}, untracked={}",
            statusBefore.getAdded(), statusBefore.getChanged(), statusBefore.getRemoved(),
            statusBefore.getMissing(), statusBefore.getModified(), statusBefore.getUntracked());

        git.add().addFilepattern(docPath).call();
        Status status = git.status().call();
        log.debug("Status after add: added={}, changed={}, removed={}, missing={}, modified={}, untracked={}",
            status.getAdded(), status.getChanged(), status.getRemoved(),
            status.getMissing(), status.getModified(), status.getUntracked());

        boolean isRemovedEmpty = status.getRemoved().isEmpty() && status.getChanged().isEmpty() && status.getMissing().isEmpty();
        if (!isRemovedEmpty) {
            String parent = docPath.contains("/") ? docPath.substring(0, docPath.lastIndexOf('/')) : docPath;
            log.debug("Updating index for parent directory: {} (setUpdate=true)", parent);
            git.add()
                .addFilepattern(parent)
                .setUpdate(true)
                .call();
            // Refresh status after second add
            status = git.status().call();
            log.debug("Status after update: added={}, changed={}, removed={}, missing={}, modified={}, untracked={}",
                status.getAdded(), status.getChanged(), status.getRemoved(),
                status.getMissing(), status.getModified(), status.getUntracked());
        }

        // Check if the file was actually staged (can be in Added, Changed, Modified, or Removed)
        // For newly added files, they might appear in getUntracked before git add, and disappear from untracked after
        boolean isStaged = status.getAdded().contains(docPath) ||
            status.getChanged().contains(docPath) ||
            status.getModified().contains(docPath) ||
            status.getRemoved().contains(docPath);

        // Additionally, if the file was previously untracked and we tried to add it,
        // it should no longer be in the untracked list (meaning git add worked)
        boolean wasUntracked = statusBefore.getUntracked().contains(docPath);
        boolean noLongerUntracked = !status.getUntracked().contains(docPath);

        // A file is considered successfully added if:
        // 1. It's in one of the change categories (added, changed, modified, removed), OR
        // 2. It was untracked before and is no longer untracked after git add (meaning git add worked)
        boolean successfullyAdded = isStaged || (wasUntracked && noLongerUntracked);

        // Also check for variations of the path that might occur due to normalization
        if (!successfullyAdded) {
            // Try with "./" prefix
            String pathWithDotSlash = "./" + docPath;
            isStaged = status.getAdded().contains(pathWithDotSlash) ||
                status.getChanged().contains(pathWithDotSlash) ||
                status.getModified().contains(pathWithDotSlash) ||
                status.getRemoved().contains(pathWithDotSlash);
            wasUntracked = statusBefore.getUntracked().contains(pathWithDotSlash);
            noLongerUntracked = !status.getUntracked().contains(pathWithDotSlash);
            successfullyAdded = isStaged || (wasUntracked && noLongerUntracked);

            if (!successfullyAdded) {
                // Try without "./" prefix (original docPath without normalization)
                String originalPath = docPath;
                if(originalPath.startsWith("./")) {
                    originalPath = originalPath.substring(2);
                } else {
                    originalPath = "./" + originalPath;
                }

                isStaged = status.getAdded().contains(originalPath) ||
                    status.getChanged().contains(originalPath) ||
                    status.getModified().contains(originalPath) ||
                    status.getRemoved().contains(originalPath);
                wasUntracked = statusBefore.getUntracked().contains(originalPath);
                noLongerUntracked = !status.getUntracked().contains(originalPath);
                successfullyAdded = isStaged || (wasUntracked && noLongerUntracked);
            }

            if (!successfullyAdded) {
                // Try with normalized path (without leading "./" or "/")
                String normalizedPath = docPath;
                if (normalizedPath.startsWith("./")) {
                    normalizedPath = normalizedPath.substring(2);
                } else if (normalizedPath.startsWith("/")) {
                    normalizedPath = normalizedPath.substring(1);
                }

                isStaged = status.getAdded().contains(normalizedPath) ||
                    status.getChanged().contains(normalizedPath) ||
                    status.getModified().contains(normalizedPath) ||
                    status.getRemoved().contains(normalizedPath);
                wasUntracked = statusBefore.getUntracked().contains(normalizedPath);
                noLongerUntracked = !status.getUntracked().contains(normalizedPath);
                successfullyAdded = isStaged || (wasUntracked && noLongerUntracked);
            }
        }

        if (!successfullyAdded) {
            log.info("No changes detected for path '{}', skipping add.", docPath);
            throw new GitExceptionNoChanges(
                "No changes to add",
                RESP_ERROR_ADD_DOC,
                HttpStatus.OK
            );
        }
    }

    private void commitCommand() throws GitAPIException, GitLabApiException, IOException {
        var git = getLocalGit();
        Status status = git.status().call();

        var isNotChanged = status.getAdded().isEmpty() &&
            status.getChanged().isEmpty() &&
            status.getRemoved().isEmpty() &&
            status.getModified().isEmpty();

        if (isNotChanged) {
            log.error(messageHelper.getMessage(ERROR_COMMIT_DOC_NOT_CHANGES));
            throw new GitExceptionNoChanges(
                    "No changes for the commit",
                    ERROR_COMMIT_DOC_NOT_CHANGES,
                    HttpStatus.OK
            );
        }
        String message = String.valueOf(UUID.randomUUID());
        String branchName = getCurrentBranchSafe(git);

        log.debug("Creating commit on branch '{}' with message UUID {}. Changed files: added={}, changed={}, removed={}, modified={}",
                branchName, message, status.getAdded(), status.getChanged(), status.getRemoved(), status.getModified());

        git.commit()
            .setAll(true)  // Automatically stage all modified and deleted files before commit (like git commit -a)
            .setMessage(message)
            .setCredentialsProvider(localGitRepositoryService.getLocalCredentialsProvider())
            .call();
    }

    private void pushCommand() throws GitLabApiException, GitAPIException {
        var git = getLocalGit();
        pushCommand(git);
    }

    private void pushCommand(Git localGit) throws GitLabApiException, GitAPIException {
        String branch;
        try { branch = localGit.getRepository().getBranch(); } catch (Exception e) { branch = "<unknown>"; }
        log.info("Pushing branch '{}' to remote 'origin'", branch);
        localGit.push()
            .setCredentialsProvider(localGitRepositoryService.getLocalCredentialsProvider())
            .call();
        log.info("Push completed for branch '{}'", branch);
    }

    private String getCurrentBranchSafe(Git git) {
        try {
            if (git != null && git.getRepository() != null) {
                return git.getRepository().getBranch();
            }
        } catch (Exception ignored) { }
        try {
            return localGitRepositoryService.getLocalGitRepository().getBranch();
        } catch (Exception ignored) { }
        return "<unknown>";
    }

    private PullResult pullCommand(String pullBranch, Git localGit) throws GitLabApiException, GitAPIException {
        String remoteBranch = getRemoteBranch(pullBranch, localGit);
        var prefix = "%s/%s/".formatted(REFS_REMOTES, REMOTE_NAME);
        var branch = remoteBranch.replace(prefix, "");

        log.info("Pulling with rebase from remote branch '{}'", branch);

        return localGit.pull()
            .setCredentialsProvider(localGitRepositoryService.getLocalCredentialsProvider())
            .setRemoteBranchName(branch)
            .setRebase(true)
            .call();
    }

    private String createMergeRequestCommand(String title) throws GitLabApiException, IOException, GitAPIException {
        checkExistence();

        GitLabApi gitLabApi = localGitRepositoryService.getGitLabApi();
        Project project = localGitRepositoryService.getGitLabApiProject();
        String source = localGitRepositoryService.getLocalGitRepository().getBranch();
        // target to GitLab project default branch
        String target = Optional.ofNullable(project.getDefaultBranch()).orElseGet(localGitRepositoryService::getDefaultBranch);

        // If user publishes default branch itself, skip MR creation and just return empty URL
        if (source.equals(target)) {
            log.info("Source branch '{}' equals default target branch '{}'. Skipping MR creation.", source, target);
            return "";
        }

        try {
            log.info("Creating merge request: source='{}' -> target='{}' with title='{}'", source, target, title);
            MergeRequest mergeRequest = gitLabApi.getMergeRequestApi().createMergeRequest(
                project.getId(),
                source,
                target,
                title,
                "",
                gitLabApi.getUserApi().getCurrentUser().getId()
            );

            String mrUrl = mergeRequest.getWebUrl();
            log.info("Merge request created: {}", mrUrl);
            return mrUrl;
        } catch (GitLabApiException e) {
            // Check if MR already exists for this branch
            String errorMessage = e.getMessage() != null ? e.getMessage() : "";
            if (errorMessage.contains("Another open merge request already exists for this source branch")) {
                // Extract MR number from error message (e.g., "!5")
                String mrNumber = extractMRNumber(errorMessage);
                
                // Try to find existing MR
                List<MergeRequest> existingMRs = gitLabApi.getMergeRequestApi()
                    .getMergeRequests(project.getId(), org.gitlab4j.api.Constants.MergeRequestState.OPENED);
                
                Optional<MergeRequest> existingMR = existingMRs.stream()
                    .filter(mr -> mr.getSourceBranch().equals(source) && mr.getTargetBranch().equals(target))
                    .findFirst();

                if (existingMR.isPresent()) {
                    String mrUrl = existingMR.get().getWebUrl();
                    log.info(messageHelper.getMessage("axenapi.info.merge.request.doc.already_exists", mrUrl));
                    return mrUrl;
                }

                // If we couldn't find the MR but know it exists, construct URL from error message
                if (mrNumber != null) {
                    String baseUrl = project.getWebUrl();
                    String mrUrl = baseUrl + "/-/merge_requests/" + mrNumber;
                    log.info(messageHelper.getMessage("axenapi.info.merge.request.doc.already_exists", mrUrl));
                    return mrUrl;
                }
            }
            
            // Re-throw if it's a different error
            log.error("GitLab API error while creating MR: {}", errorMessage, e);
            throw e;
        }
    }
    
    private String extractMRNumber(String errorMessage) {
        // Extract MR number from message like "!5"
        if (errorMessage != null && errorMessage.contains("!")) {
            int exclamationIndex = errorMessage.lastIndexOf('!');
            if (exclamationIndex >= 0 && exclamationIndex < errorMessage.length() - 1) {
                // Try to extract number after '!'
                String afterExclamation = errorMessage.substring(exclamationIndex + 1);
                StringBuilder number = new StringBuilder();
                for (char c : afterExclamation.toCharArray()) {
                    if (Character.isDigit(c)) {
                        number.append(c);
                    } else {
                        break;
                    }
                }
                if (number.length() > 0) {
                    return number.toString();
                }
            }
        }
        return null;
    }

    /**
     * Ищет в удаленном репозитории ветку по названию
     *
     * @param sourceBranch ветка, для которой ищется удаленная по названию
     * @param localGit репозиторий для работы
     * @throws BranchNotFoundException
     * @throws GitBranchesException
     * @return название удаленной ветки в формате refs/remotes/origin/branch_name
     */
    private String getRemoteBranch(String sourceBranch, Git localGit) {
        try {
            // todo: возможно стоит параметром держать, имя удаленки может быть произвольным (не только origin)
            var prefix = "%s/%s/".formatted(REFS_REMOTES, REMOTE_NAME);
            var remoteBranchRef = prefix + sourceBranch;

            var ref = localGit.getRepository().exactRef(remoteBranchRef);

            if (ref == null) {
                log.error("Remote branch not found for source `{}`", sourceBranch);
                throw new BranchNotFoundException(sourceBranch);
            }

            log.info("Resolved remote branch for '{}': '{}'", sourceBranch, ref.getName());

            return ref.getName();
        } catch (IOException e) {
            log.error("Failed to read refs for remote branch resolution: {}", e.getMessage(), e);
            throw new GitBranchesException("IO error", ERROR_BRANCH_INTERNAL);
        }
    }

    private boolean isLocalBranchExists(String sourceBranch, Git localGit) {
        try {
            List<Ref> branches = localGit.branchList()
                .setListMode(ListBranchCommand.ListMode.ALL)
                .call();

            String branch = branches
                .stream()
                .map(Ref::getName)
                .filter(name -> name.startsWith("refs/heads/"))
                .map(name -> name.substring("refs/heads/".length()))
                .filter(branchName -> branchName.equals(sourceBranch))
                .findFirst()
                .orElse(null);

            boolean exists = branch != null;
            log.debug("Local branch '{}' exists: {}", sourceBranch, exists);
            return exists;

        } catch (GitAPIException e) {
            log.error("Git error checking local branch existence for '{}': {}", sourceBranch, e.getMessage(), e);
            throw new GitBranchesException("Git API error", ERROR_BRANCH_INTERNAL);
        }
    }

    @Override
    public void createAndCheckoutBranch(String branch) {
        log.info("Выполнение перехода на ветку `{}`", branch);
        checkout(branch, false);
        log.info("Успешно выполнен переход на ветку `{}`", branch);
    }

    @Override
    public void checkout(String branch) {
        log.info("Выполнение перехода на существующую ветку `{}`", branch);
        checkout(branch, true);
        log.info("Успешно выполнен переход на существующую ветку `{}`", branch);
    }

    private void checkout(String branch, boolean needExists) {
        try {
            var git = getLocalGit();
            var exists = isLocalBranchExists(branch, git);
            var checkoutCommand = git.checkout()
                .setName(branch);

            if (needExists) {
                if (!exists) {
                    String startPoint = getRemoteBranch(branch, git);
                    log.info("Найдена удаленная ветка для трекинга `{}`", startPoint);

                    checkoutCommand
                        .setCreateBranch(true)
                        .setUpstreamMode(CreateBranchCommand.SetupUpstreamMode.SET_UPSTREAM)
                        .setStartPoint(startPoint);
                }
            } else {
                // если ветка не должна существовать, но существует, то ошибка
                if (exists) {
                    log.error(messageHelper.getMessage("axenapi.info.branch.already_exists", branch));
                    throw new BranchAlreadyExistsException(branch);
                }

                checkoutCommand
                    .setCreateBranch(true);
            }

            checkoutCommand.call();
        } catch (BadRequestException e) {
            log.error("Bad request during createAndCheckout for '{}': {}", branch, e.getMessage());
            throw new BadRequestException(AppCodeMessageKey.BRANCHES_ERROR_BAD_REQUEST);
        } catch (Exception e) {
            log.error("Failed to create and checkout branch '{}': {}", branch, e.getMessage(), e);
            throw new GitBranchesException("Failed to create and checkout branch: " + branch, ERROR_BRANCH_INTERNAL);
        }
    }

    @Override
    public void updateRepository() {
        log.info("Starting updateRepository()");
        try {
            var git = getLocalGit();

            log.info("Fetching all refs from remote");
            git.fetch()
                .setCredentialsProvider(localGitRepositoryService.getLocalCredentialsProvider())
                .setRemoveDeletedRefs(true)
                .call();

            String currentBranch = getCurrentBranchSafe(git);
            log.info("Updating current branch '{}' with rebase from its remote", currentBranch);
            PullResult pullResult = pullCommand(currentBranch, git);
            RebaseResult.Status status = pullResult.getRebaseResult().getStatus();
            log.info("Current branch '{}' pull --rebase status: {}", currentBranch, status);
            handleRebaseResult(status);
        } catch (TransportException e) {
            log.warn("Update failed due to transport error: {}", e.getMessage());
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_FOUND);
        } catch (GitAPIException | GitLabApiException e) {
            log.info("Error update repository: {}", e.getMessage());
            HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
            if (e instanceof GitLabApiException gl) {
                Integer hs = gl.getHttpStatus();
                if (hs != null) {
                    if (hs == 401) {
                        status = HttpStatus.UNAUTHORIZED;
                        log.warn("GitLab authorization failed (401) during repository update: invalid token or authentication failed");
                    } else if (hs == 403) {
                        status = HttpStatus.FORBIDDEN;
                        log.warn("GitLab authorization forbidden (403) during repository update: insufficient permissions");
                    } else if (hs >= 500) {
                        status = HttpStatus.BAD_GATEWAY;
                    }
                }
            }
            gitExceptionResolver.handleNetworkException(e);
            throw new GitException(
                    "Failed update repository",
                    RESP_ERROR_UPDATE_REPOSITORY,
                    status
            );
        } catch (GitRebaseException e) {
            throw new GitRebaseException(e.getMessage());
        } catch (Exception e) {
            log.info("Failed update repository: {}", e.getMessage());
            gitExceptionResolver.handleNetworkException(e);
            throw new GitException(
                    "Failed update repository",
                    RESP_ERROR_UPDATE_REPOSITORY,
                    HttpStatus.INTERNAL_SERVER_ERROR
            );
        }
    }

    @Override
    public void addDirectory(String directory) {
        log.info("Adding directory to git index: {}", directory);
        try {
            var git = getLocalGit();
            git.add().addFilepattern(directory).call();

            Status status = git.status().call();
            log.debug("Status after add directory: added={}, changed={}, removed={}, missing={}",
                    status.getAdded(), status.getChanged(), status.getRemoved(), status.getMissing());
            if (status.getAdded().isEmpty()) {
                log.info("No changes detected for directory '{}', skipping add.", directory);
                throw new GitExceptionNoChanges(
                        "No changes to add",
                        RESP_ERROR_ADD_DOC,
                        HttpStatus.OK
                );
            }
            ensureRootMetaAfterClone(localGitRepositoryService.getRepositoryLocalPath());
            log.info("Directory '{}' added to index successfully", directory);
        } catch (GitAPIException e) {
            log.error("Failed to add directory '{}': {}", directory, e.getMessage(), e);
            throw new GitException(
                    "Failed to add file", RESP_ERROR_ADD_DOC, HttpStatus.BAD_REQUEST
            );
        }
    }

    @Override
    public void pushDocumentation() {
        log.info("Starting pushDocumentation()");
        try {
            createCommit();
            pushCommand();
            log.info("pushDocumentation() completed successfully");
        } catch (TransportException e) {
            log.warn("Push failed due to transport error: {}", e.getMessage());
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_FOUND);
        } catch (GitLabApiException | GitAPIException e) {
            log.error("Push failed: {}", e.getMessage(), e);
            HttpStatus status = HttpStatus.BAD_REQUEST;
            if (e instanceof GitLabApiException gl) {
                Integer hs = gl.getHttpStatus();
                if (hs != null) {
                    if (hs == 401) {
                        status = HttpStatus.UNAUTHORIZED;
                        log.warn("GitLab authorization failed (401) during push: invalid token or authentication failed");
                    } else if (hs == 403) {
                        status = HttpStatus.FORBIDDEN;
                        log.warn("GitLab authorization forbidden (403) during push: insufficient permissions");
                    } else if (hs >= 500) {
                        status = HttpStatus.BAD_GATEWAY;
                    }
                }
            }
            gitExceptionResolver.handleNetworkException(e);
            throw new GitException(
                    "Push failed", RESP_ERROR_PUSH_DOC, status
            );
        } catch (Exception e) {
            log.error("Push failed: {}", e.getMessage(), e);
            gitExceptionResolver.handleNetworkException(e);
            throw new GitException(
                    "Push failed", RESP_ERROR_PUSH_DOC, HttpStatus.INTERNAL_SERVER_ERROR
            );
        }
    }

    @Override
    public void push(String branchName) {
        log.info("Pushing branch '{}'", branchName);
        try {
            var localGit = getLocalGit();
            Iterable<PushResult> results = doPush(localGit, branchName);
            handlePushStatuses(branchName, results);
        } catch (GitException e) {
            throw new GitException(e.getMessage(), RESP_ERROR_PUSH_DOC, HttpStatus.BAD_REQUEST);
        } catch (TransportException e) {
            gitExceptionResolver.handleNetworkException(e);
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_FOUND);
        } catch (GitAPIException e) {
            gitExceptionResolver.handleNetworkException(e);
            throw new GitException(
                    "Push failed", RESP_ERROR_PUSH_DOC, HttpStatus.BAD_REQUEST
            );
        } catch (Exception e) {
            gitExceptionResolver.handleNetworkException(e);
            throw new GitException(
                    "Push failed", RESP_ERROR_PUSH_DOC, HttpStatus.INTERNAL_SERVER_ERROR
            );
        }
        log.info("Push completed for branch '{}'", branchName);
    }

    private Iterable<PushResult> doPush(Git git, String branchName) throws GitAPIException {
        return git.push()
                .setCredentialsProvider(localGitRepositoryService.getLocalCredentialsProvider())
                .setRemote("origin")
                .setRefSpecs(new RefSpec("refs/heads/" + branchName + ":refs/heads/" + branchName))
                .setForce(false)
                .call();
    }

    private void handlePushStatuses(String branchName, Iterable<PushResult> pushResults) {
        boolean hasFailure = false;
        StringBuilder summary = new StringBuilder();
        for (PushResult result : pushResults) {
            RemoteRefUpdate refUpdate = result.getRemoteUpdate("refs/heads/" + branchName);
            if (refUpdate == null) continue;

            RemoteRefUpdate.Status status = refUpdate.getStatus();
            if (status == RemoteRefUpdate.Status.OK || status == RemoteRefUpdate.Status.UP_TO_DATE) {
                log.info("Push result for branch '{}': {}", branchName, status);
                continue;
            }
            hasFailure = true;
            summary.append(status.name());
            String msg = refUpdate.getMessage();
            if (msg != null && !msg.isBlank()) summary.append('(').append(msg).append(')');
            summary.append(' ');
            log.warn("Push non-success status for branch '{}': {}{}", branchName, status, (msg != null ? ": " + msg : ""));
        }
        if (hasFailure) {
            String exceptionMessage = !summary.isEmpty() ? summary.toString().trim() : "unspecified failure";
            throw new GitException(exceptionMessage, RESP_ERROR_PUSH_DOC, HttpStatus.BAD_REQUEST);
        }
    }

    private void handleRebaseResult(RebaseResult.Status rebaseStatus) throws GitAPIException, GitLabApiException {
        switch (rebaseStatus) {
            case OK, FAST_FORWARD:
                log.info("Rebase status {} - local branch updated from remote", rebaseStatus);
                break;
            case UP_TO_DATE:
                log.info(messageHelper.getMessage("axenapi.info.update.repository.synced"));
                break;
            case STOPPED, CONFLICTS:
                log.warn("Rebase conflicts detected");
                throw new GitRebaseException("Rebase conflicts detected");
            case ABORTED:
                log.warn("Rebase was aborted");
                throw new GitRebaseException("Rebase was aborted");
            case EDIT:
                log.warn("Rebase requires editing");
                throw new GitRebaseException("Rebase requires editing");
            case FAILED:
                log.warn("Rebase failed");
                throw new GitRebaseException("Rebase failed");
            case UNCOMMITTED_CHANGES:
                log.warn("Rebase cannot proceed: uncommitted changes present");
                throw new GitRebaseException("You have uncommitted changes");
            default:
                log.warn("Unexpected rebase status: {}", rebaseStatus);
                throw new GitRebaseException("Unexpected rebase status: " + rebaseStatus);
        }
    }

    @Override
    public void rebaseBranch(String branchName) {
        if (branchName == null || branchName.trim().isEmpty()) {
            throw new IllegalArgumentException("Branch name must not be null or empty");
        }

        log.info("Starting rebase of '{}' onto current branch", branchName);
        try {
            Git git = getLocalGit();

            if (!isLocalBranchExists(branchName, git)) {
                List<Ref> remoteRefs;
                try {
                    remoteRefs = (List<Ref>) git.lsRemote()
                            .setRemote("origin")
                            .setHeads(true)
                            .call();
                } catch (GitAPIException e) {
                    log.warn("Failed to fetch remote refs for branch validation: {}", e.getMessage());
                    remoteRefs = List.of();
                }

                boolean remoteExists = remoteRefs.stream()
                        .anyMatch(ref -> ref.getName().endsWith("/" + branchName));

                if (!remoteExists) {
                    log.error("Branch '{}' does not exist locally or remotely", branchName);
                    throw new IllegalArgumentException("Branch '" + branchName + "' not found");
                }
            }

            RebaseResult result = git.rebase()
                    .setUpstream("refs/heads/" + branchName)
                    .call();

            RebaseResult.Status status = result.getStatus();
            log.info("Rebase completed with status: {}", status);

            if (status == RebaseResult.Status.OK || status == RebaseResult.Status.NOTHING_TO_COMMIT) {
                log.info("Rebase of '{}' completed successfully", branchName);
            } else if (status == RebaseResult.Status.CONFLICTS) {
                git.rebase().setOperation(RebaseCommand.Operation.ABORT).call();
                log.warn("Rebase of '{}' aborted due to conflicts", branchName);
                throw new IllegalStateException("Rebase failed: conflicts detected in branch '" + branchName + "'");
            } else if (status == RebaseResult.Status.UNCOMMITTED_CHANGES) {
                log.warn("Rebase of '{}' failed: uncommitted changes present", branchName);
                throw new IllegalStateException("Rebase failed: you have uncommitted changes");
            } else {
                log.warn("Rebase of '{}' ended with unexpected status: {}", branchName, status);
                throw new IllegalStateException("Rebase failed with status: " + status);
            }

        } catch (GitAPIException e) {
            log.error("Git API error during rebase of '{}': {}", branchName, e.getMessage(), e);
            throw new RuntimeException("Git rebase failed: " + e.getMessage(), e);
        }
    }

    @Override
    public void mergeBranch(String branchName) {
        if (branchName == null || branchName.trim().isEmpty()) {
            throw new IllegalArgumentException("Branch name must not be null or empty");
        }

        log.info("Starting merge of '{}' into current branch", branchName);
        try {
            Git git = getLocalGit();

            if (!isLocalBranchExists(branchName, git)) {
                List<Ref> remoteRefs;
                try {
                    remoteRefs = (List<Ref>) git.lsRemote()
                            .setRemote("origin")
                            .setHeads(true)
                            .call();
                } catch (GitAPIException e) {
                    log.warn("Failed to fetch remote refs for branch validation: {}", e.getMessage());
                    remoteRefs = List.of();
                }

                boolean remoteExists = remoteRefs.stream()
                        .anyMatch(ref -> ref.getName().endsWith("/" + branchName));

                if (!remoteExists) {
                    log.error("Branch '{}' does not exist locally or remotely", branchName);
                    throw new IllegalArgumentException("Branch '" + branchName + "' not found");
                }

                log.info("Fetching remote branch '{}'", branchName);
                git.fetch()
                        .setRemote("origin")
                        .setRefSpecs(new RefSpec("refs/heads/" + branchName + ":refs/remotes/origin/" + branchName))
                        .call();
            }

            MergeResult result = git.merge()
                    .include(git.getRepository().findRef("refs/heads/" + branchName))
                    .call();

            MergeResult.MergeStatus status = result.getMergeStatus();
            log.info("Merge completed with status: {}", status);

            if (status == MergeResult.MergeStatus.ALREADY_UP_TO_DATE ||
                    status == MergeResult.MergeStatus.FAST_FORWARD ||
                    status == MergeResult.MergeStatus.MERGED) {
                log.info("Merge of '{}' completed successfully", branchName);
            } else if (status == MergeResult.MergeStatus.CONFLICTING) {
                log.warn("Merge of '{}' resulted in conflicts", branchName);
                throw new GitMergeConflictException(RESP_ERROR_MERGE_CONFLICT, branchName);
            } else if (status == MergeResult.MergeStatus.FAILED) {
                log.error("Merge of '{}' failed due to Git error", branchName);
                throw new IllegalStateException("Merge failed: " + result.toString());
            } else {
                log.warn("Merge of '{}' ended with unexpected status: {}", branchName, status);
                throw new IllegalStateException("Merge failed with status: " + status);
            }

        } catch (GitAPIException | IOException e) {
            log.error("Git API error during merge of '{}': {}", branchName, e.getMessage(), e);
            throw new RuntimeException("Git merge failed: " + e.getMessage(), e);
        }
    }

    @Override
    public String getDiff() {
        try {
            ProcessBuilder diffPb = new ProcessBuilder("git", "diff");
            diffPb.redirectErrorStream(true);
            Process diffProcess = diffPb.start();
            String diffOutput = new String(diffProcess.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (diffProcess.waitFor() != 0) {
                throw new IOException("Failed to get diff. Output: " + diffOutput);
            }
            return diffOutput;
        } catch (IOException | InterruptedException e) {
            throw new RuntimeException("Error getting diff: " + e.getMessage(), e);
        }
    }

    @Override
    public void abortMerge() {
        try {
            ProcessBuilder abortPb = new ProcessBuilder("git", "merge", "--abort");
            abortPb.start().waitFor();
            log.info("Executed 'git merge --abort' to clean up repository state.");
        } catch (Exception e) {
            log.warn("Could not abort merge, perhaps there was nothing to abort: {}", e.getMessage());
        }
    }

    private String resolveCloneDirectory() {
        String lp = localGitRepositoryService.getRepositoryLocalPath();
        if (lp == null || lp.isBlank()) {
            throw new RuntimeException("Active documentation repository localPath is not configured in DB");
        }
        try {
            return Paths.get(lp).toAbsolutePath().normalize().toString();
        } catch (Exception e) {
            return lp;
        }
    }

    @Override
    public GitRepositoryInfo getRepositoryInfo(String filePath) {
        log.info("Получение информации по активному репозиторию документации");

        var repo = gitRepositoryService.getDocumentationGitRepository();

        if (repo == null) {
            throw new NotFoundException(AppCodeMessageKey.REPOSITORY_NOT_FOUND);
        }

        boolean hasLocal = localGitRepositoryService.isRepositoryExists();
        String localPath = null;
        boolean isSync = false;
        boolean hasUncommitted = false;
        Boolean hasUnsavedFileChanges = null;
        List<String> unsavedFiles = new ArrayList<>();
        List<BranchInfo> branches = new ArrayList<>();

        if (hasLocal) {
            try (Git git = localGitRepositoryService.getClonedLocalGit()) {
                // получаем путь до локального репозитория
                File gitDir = git.getRepository().getDirectory();

                if (gitDir != null) {
                    File workTree = gitDir.getParentFile();
                    localPath = (workTree != null)
                        ? workTree.getAbsolutePath()
                        : gitDir.getAbsolutePath();
                }


                // Определяем текущий статус по репозиторию
                // выполнение fetch, для синхронизации с удаленным репозиторием
                isSync = fetch(git);

                Status status = git.status().call();

                Set<String> changed = collectChangedFiles(status);
                hasUncommitted = !changed.isEmpty();
                unsavedFiles = new ArrayList<>(changed);

                if (!StringUtils.isBlank(filePath)) {
                    hasUnsavedFileChanges = changed.contains(normalizePath(filePath));
                }
            } catch (Exception e) {
                throw new GitException(
                    "Failed to read repository status: " + e.getMessage(),
                    AppCodeMessageKey.RESP_UNEXPECTED_ERROR,
                    HttpStatus.INTERNAL_SERVER_ERROR
                );
            }

            branches = branchService.getLocalBranches();
        } else {
            String repoLocalFromDb = repo.getLocalPath();

            if (!StringUtils.isBlank(repoLocalFromDb)) {
                localPath = repoLocalFromDb;
            }
        }

        if (Objects.isNull(hasUnsavedFileChanges) && !StringUtils.isBlank(filePath)) {
            hasUnsavedFileChanges = false;
        }

        return GitRepositoryInfo.builder()
                .repositoryName(extractRepoName(repo.getUrl()))
                .repositoryId(parseUuidOrNull(repo.getId()))
                .hasLocalRepository(hasLocal)
                .localRepositoryPath(localPath)
                .hasUncommittedChanges(hasUncommitted)
                .hasUnsavedFileChanges(hasUnsavedFileChanges)
                .unsavedFiles(unsavedFiles)
                .branches(branches)
                .isSync(isSync)
                .build();
    }

    private Set<String> collectChangedFiles(Status status) {
        Set<String> changed = new LinkedHashSet<>();
        changed.addAll(status.getAdded());
        changed.addAll(status.getChanged());
        changed.addAll(status.getRemoved());
        changed.addAll(status.getMissing());
        changed.addAll(status.getModified());
        changed.addAll(status.getUntracked());
        changed.addAll(status.getUntrackedFolders());
        changed.addAll(status.getConflicting());
        return changed;
    }

    private String normalizePath(String filePath) {
        String norm = filePath.replace("\\", "/");
        if (norm.startsWith("/")) {
            norm = norm.substring(1);
        }
        return norm;
    }

    private UUID parseUuidOrNull(String id) {
        try {
            return UUID.fromString(id);
        } catch (Exception e) {
            return null;
        }
    }
}

