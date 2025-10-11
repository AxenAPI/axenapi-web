package pro.axenix_innovation.axenapi.web.service.git.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.jgit.api.*;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.TransportException;
import org.eclipse.jgit.lib.Ref;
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
import pro.axenix_innovation.axenapi.web.service.DocumentationService;
import pro.axenix_innovation.axenapi.web.service.IndexJsonService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService;
import pro.axenix_innovation.axenapi.web.util.WithGitLock;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

import static pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService.DEFAULT_MAIN_BRANCH;
import static pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService.DOC_REPOSITORY_PATH;

@Slf4j
@Service
@RequiredArgsConstructor
@WithGitLock
public class GitCommandServiceImpl implements GitCommandService {

    private final MessageHelper messageHelper;
    private final LocalGitRepositoryService localGitRepositoryService;
    private final DocumentationStatusService documentationStatusService;
    private final IndexJsonService indexJsonService;
    private final DocumentationService documentationService;

    @Override
    public String cloneProject() {
        log.info("Starting cloneProject() - checking local repository existence at: {}", DOC_REPOSITORY_PATH);
        try {
            if (!localGitRepositoryService.isRepositoryExists()) {
                String repoUrl = localGitRepositoryService.getRepositoryUrl();
                log.info("Local repository not found. Cloning from '{}' into '{}' (all branches)", repoUrl, DOC_REPOSITORY_PATH);
                cloneCommand();
                log.info("Clone completed. Initializing repository metadata");
                ensureRootMetaAfterClone();
            } else {
                log.info("Local repository already exists. Skipping clone.");
            }
            String path = getLocalGit().getRepository().getDirectory().getAbsolutePath().replaceAll(".git", "");
            log.info("cloneProject() finished. Local repository path: {}", path);
            return path;
        } catch (RepositoryNotFoundException e) {
            log.error("Clone failed: repository not found: {}", e.getMessage());
            throw new CloneRepositoryNotFoundException(e.getMessage());
        } catch (BranchNotFoundException e) {
            log.error("Clone failed: branch not found: {}", e.getMessage());
            throw new CloneBranchNotFoundException(e.getMessage());
        } catch (Exception e) {
            log.error("Clone failed with unexpected error ({}): {}", e.getClass().getSimpleName(), e.getMessage(), e);
            throw new GitCloneException("Failed to clone repository: %s".formatted(e.getMessage()));
        }
    }


    private void ensureRootMetaAfterClone() {
        try {
            Path repoPath = Paths.get(DOC_REPOSITORY_PATH).toAbsolutePath().normalize();
            log.debug("Initializing repository root metadata at: {}", repoPath);
            if (!Files.exists(repoPath)) return;

            String projectName = extractRepoName(localGitRepositoryService.getRepositoryUrl());
            log.debug("Detected project name for metadata: {}", projectName);

            // Ensure root _index.json
            var rootIdx = indexJsonService.ensureIndex(repoPath, projectName);
            rootIdx.put("depth", 0);
            rootIdx.put("level", 0);

            // Ensure project markdown at root
            Path projectMarkdown = repoPath.resolve(projectName + ".md");
            if (!Files.exists(projectMarkdown)) {
                Files.writeString(projectMarkdown, "# " + projectName + System.lineSeparator());
                log.debug("Created root markdown: {}", projectMarkdown);
            }

            // Register child pages (directories under root)
            // Skip service directories like .git, .idea, node_modules, etc.
            try (var dirs = Files.list(repoPath)) {
                dirs.filter(Files::isDirectory)
                    .filter(dir -> !isServiceDirectory(dir))
                    .forEach(dir -> {
                        try {
                            var childIdx = indexJsonService.ensureIndex(dir, dir.getFileName().toString());
                            String id = childIdx.has("id") ? childIdx.get("id").asText() : UUID.randomUUID().toString();
                            String title = childIdx.has("title") ? childIdx.get("title").asText() : dir.getFileName().toString();
                            boolean hasChildren = documentationService.hasChildren(dir);
                            indexJsonService.addOrUpdateChild(rootIdx, id, title, hasChildren);
                            log.debug("Registered child in index: id={}, title={}, hasChildren={}", id, title, hasChildren);
                        } catch (Exception e) {
                            log.debug("Skip child registration for {} due to: {}", dir, e.getMessage());
                        }
                    });
            }

            indexJsonService.write(repoPath, rootIdx);
            log.info("Repository root metadata initialized/updated successfully at {}", repoPath);
        } catch (Exception e) {
            log.warn("Failed to initialize repository root metadata: {}", e.getMessage());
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
            log.warn("Git repository is not cloned or disabled. Path: {}", DOC_REPOSITORY_PATH);
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_CLONED);
        }
    }

    private Git getLocalGit() {
        checkExistence();
        return localGitRepositoryService.getClonedLocalGit();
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
            } else if (isNetworkError(e)) {
                status = HttpStatus.SERVICE_UNAVAILABLE;
            }
            throw new GitException(
                    "Failed to create merge request",
                    RESP_ERROR_DOC_CREATE_MR,
                    status
            );
        }
    }

    private void cloneCommand() throws GitLabApiException, GitAPIException {
        String url = localGitRepositoryService.getRepositoryUrl();
        File dir = new File(DOC_REPOSITORY_PATH);
        log.debug("Executing Git.cloneRepository: url='{}', dir='{}', allBranches=true", url, dir.getAbsolutePath());
        Git.cloneRepository()
            // todo: проверить работу с пустыми репозиториями
            //.setBare(true)
            .setURI(url)
            .setCredentialsProvider(localGitRepositoryService.getLocalCredentialsProvider())
            .setDirectory(dir)
            .setCloneAllBranches(true)
            .call();
    }

    private void addCommand(String docPath) throws GitAPIException {
        var git = getLocalGit();
        log.debug("git add: {}", docPath);
        git.add().addFilepattern(docPath).call();
        Status status = git.status().call();
        log.debug("Status after add: added={}, changed={}, removed={}, missing={}",
                status.getAdded(), status.getChanged(), status.getRemoved(), status.getMissing());

        boolean isRemovedEmpty = status.getRemoved().isEmpty() && status.getChanged().isEmpty() && status.getMissing().isEmpty();
        if (!isRemovedEmpty) {
            String parent = docPath.contains("/") ? docPath.substring(0, docPath.lastIndexOf('/')) : docPath;
            log.debug("Updating index for parent directory: {} (setUpdate=true)", parent);
            git.add()
                .addFilepattern(parent)
                .setUpdate(true)
                .call();
        }

        boolean isAddedEmpty = status.getAdded().isEmpty() || !status.getAdded().contains(docPath);
        if (isAddedEmpty && isRemovedEmpty) {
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
        Status status = getLocalGit().status().call();
        boolean isNotChanged = status.getAdded().isEmpty() && status.getChanged().isEmpty() && status.getRemoved().isEmpty();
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
        log.debug("Creating commit on branch '{}' with message UUID {}. Changed files: added={}, changed={}, removed={}",
                branchName, message, status.getAdded(), status.getChanged(), status.getRemoved());
        git.commit()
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

    private boolean isNetworkError(Throwable t) {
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

    private PullResult pullCommand(String pullBranch, Git localGit) throws GitLabApiException, GitAPIException {
        String remoteBranch = getRemoteBranch(pullBranch, localGit);
        log.info("Pulling with rebase from remote branch '{}'", remoteBranch);
        return localGit.pull()
            .setCredentialsProvider(localGitRepositoryService.getLocalCredentialsProvider())
            .setRemoteBranchName(remoteBranch)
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

    private String getRemoteBranch(String sourceBranch, Git localGit) {
        try {
            List<Ref> allRefs = localGit.getRepository().getRefDatabase().getRefs();
            Optional<Ref> refSourceBranch = allRefs.stream()
                .filter(ref -> ref.getName().contains(sourceBranch))
                .findFirst();

            String remote = refSourceBranch.map(Ref::getName).orElse(null);
            if (remote == null) {
                log.error("Remote branch not found for source '{}': available refs: {}", sourceBranch, allRefs);
            } else {
                log.debug("Resolved remote branch for '{}': '{}'", sourceBranch, remote);
            }
            return Optional.ofNullable(remote).orElseThrow(() -> new BranchNotFoundException(sourceBranch));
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
    public void checkoutBranch(String branchName) {
        log.info("Checking out to branch '{}'", branchName);
        try {
            var git = getLocalGit();
            git.checkout()
                    .setName(branchName)
                    .setCreateBranch(!isLocalBranchExists(branchName, git))
                    .call();
            log.info("Checked out to branch '{}' successfully", branchName);
        } catch (BranchNotFoundException e) {
            log.error(messageHelper.getMessage("axenapi.info.branch.not_found", branchName));
            throw new NotFoundException(AppCodeMessageKey.BRANCH_ERROR_NOT_FOUND);

        } catch (BadRequestException e) {
            log.error("Bad request during branch checkout '{}': {}", branchName, e.getMessage());
            throw new BadRequestException(AppCodeMessageKey.BRANCHES_ERROR_BAD_REQUEST);

        } catch (Exception e) {
            log.error(messageHelper.getMessage("axenapi.info.branch.internal_error_switch", branchName), e);
            throw new GitBranchesException("Internal error", ERROR_BRANCH_INTERNAL);
        }
    }

    @Override
    public void createAndCheckoutBranch(String branchName) {
        log.info("Creating and checking out new branch '{}' from current base", branchName);
        try {
            var git = getLocalGit();
            if (isLocalBranchExists(branchName, git)) {
                log.error(messageHelper.getMessage("axenapi.info.branch.already_exists", branchName));
                throw new BranchAlreadyExistsException(branchName);
            }

            String rebasingBranch = git.getRepository().getBranch();
            String startPoint = getRemoteBranch(rebasingBranch, git);
            log.debug("Using start point '{}' to create branch '{}'", startPoint, branchName);
            CheckoutCommand checkoutCommand = git.checkout()
                .setName(branchName)
                .setStartPoint(startPoint)
                .setCreateBranch(true);

            checkoutCommand.call();
            log.info("Branch '{}' created and checked out successfully", branchName);
        } catch (BadRequestException e) {
            log.error("Bad request during createAndCheckout for '{}': {}", branchName, e.getMessage());
            throw new BadRequestException(AppCodeMessageKey.BRANCHES_ERROR_BAD_REQUEST);
        } catch (Exception e) {
            log.error("Failed to create and checkout branch '{}': {}", branchName, e.getMessage(), e);
            throw new GitBranchesException("Failed to create and checkout branch: " + branchName, ERROR_BRANCH_INTERNAL);
        }
    }

    @Override
    public void updateRepository() {
        log.info("Starting updateRepository()");
        try {
            var git = getLocalGit();
            String mainBranch = Optional.ofNullable(localGitRepositoryService.getGitLabApiProject().getDefaultBranch())
                    .orElse(DEFAULT_MAIN_BRANCH);
            log.info("Resolved main/default branch for update: '{}'", mainBranch);

            PullResult pullResult = pullCommand(mainBranch, git);
            RebaseResult.Status status = pullResult.getRebaseResult().getStatus();
            log.info("Pull completed with rebase status: {}", status);
            handleRebaseResult(status, git);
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
            } else if (isNetworkError(e)) {
                status = HttpStatus.SERVICE_UNAVAILABLE;
            }
            throw new GitException(
                    "Failed update repository",
                    RESP_ERROR_UPDATE_REPOSITORY,
                    status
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
            ensureRootMetaAfterClone();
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
            } else if (isNetworkError(e)) {
                status = HttpStatus.SERVICE_UNAVAILABLE;
            }
            throw new GitException(
                    "Push failed", RESP_ERROR_PUSH_DOC, status
            );
        }
    }

    private void handleRebaseResult(RebaseResult.Status rebaseStatus, Git git) throws GitAPIException, GitLabApiException {
        switch (rebaseStatus) {
            case OK, FAST_FORWARD:
                log.info("Rebase status {} - pushing changes", rebaseStatus);
                pushCommand(git);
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
}

