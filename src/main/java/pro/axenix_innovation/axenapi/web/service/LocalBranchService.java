package pro.axenix_innovation.axenapi.web.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ListBranchCommand;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.exception.git.GitAuthorizationException;
import pro.axenix_innovation.axenapi.web.exception.git.GitBranchesException;
import pro.axenix_innovation.axenapi.web.model.BranchInfo;
import pro.axenix_innovation.axenapi.web.service.git.GitExceptionResolver;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.ERROR_BRANCH_INTERNAL;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.ERROR_BRANCH_UNAUTHORIZED;

@Slf4j
@Service
@Profile("local")
@RequiredArgsConstructor
public class LocalBranchService implements BranchService {

    private final GitRepositoryService gitRepositoryService;
    private final MessageHelper messageHelper;
    private final GitExceptionResolver gitExceptionResolver;
    private final LocalGitRepositoryService localGitRepositoryService;

    @Override
    public List<BranchInfo> getLocalBranches() {
        log.info("Получение информации по локальным веткам репозитория документации");

        try (var git = getGitRepo()) {
            return getLocalBranchesInfo(git);
        }
    }

    @Override
    public List<BranchInfo> getBranches() {
        log.info("Получение информации по веткам репозитория документации, с актуальным remote состоянием");

        try (var git = getGitRepo()) {
            return getBranchesInfo(git, true);
        }
    }

    private List<BranchInfo> getLocalBranchesInfo(Git git) {
        try {
            Set<String> localBranches = git.branchList().call().stream()
                .map(ref -> ref.getName().replace("refs/heads/", ""))
                .collect(Collectors.toSet());
            log.debug("Found {} local branches: {}", localBranches.size(), localBranches);

            if (localBranches.isEmpty()) {
                log.error("No local branches found in repository");
                throw new NotFoundException(AppCodeMessageKey.BRANCHES_ERROR_NOT_FOUND);
            }

            String currentBranch = git.getRepository().getBranch();
            log.debug("Current branch: {}", currentBranch);

            List<BranchInfo> result = new ArrayList<>();

            for (String branch : localBranches) {
                result.add(new BranchInfo(
                    branch,
                    branch.equals(currentBranch),
                    BranchInfo.RemoteStatusEnum.LOCAL,
                    BranchInfo.BaseStatusEnum.UNKNOWN,
                    getLastCommitTime(git, branch)
                ));
            }

            log.info("Successfully retrieved {} local branches", result.size());
            return result;
        } catch (NotFoundException e) {
            throw e;
        } catch (BadRequestException e) {
            throw e;
        } catch (IOException e) {
            log.warn("IO error while fetching local branches");
            throw new GitBranchesException("IO error", ERROR_BRANCH_INTERNAL);
        } catch (org.eclipse.jgit.api.errors.GitAPIException e) {
            String lower = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
            if (lower.contains("not authorized") || lower.contains("authentication failed") || lower.contains("auth fail") || lower.contains(" 401")) {
                throw new GitAuthorizationException("unauthorized", ERROR_BRANCH_UNAUTHORIZED);
            }
            if (lower.contains("forbidden") || lower.contains("permission denied") || lower.contains("access denied") || lower.contains("insufficient") || lower.contains(" 403")) {
                throw new GitAuthorizationException("forbidden", ERROR_BRANCH_UNAUTHORIZED);
            }
            gitExceptionResolver.handleNetworkException(e);
            log.warn("Git API error while fetching local branches");
            throw new GitBranchesException("Git API error", ERROR_BRANCH_INTERNAL);
        } catch (Exception e) {
            log.error("Unexpected error while fetching local branches");
            gitExceptionResolver.handleNetworkException(e);
            throw new GitBranchesException("Unexpected error", ERROR_BRANCH_INTERNAL);
        }
    }

    private List<BranchInfo> getBranchesInfo(Git git, boolean needFetch) {
        try {
            if (needFetch) {
                git.fetch()
                    .setCredentialsProvider(localGitRepositoryService.getLocalCredentialsProvider())
                    .setRemoveDeletedRefs(true)
                    .call();
            }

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
            String baseBranch = localGitRepositoryService.getDefaultBranch(git);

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
                        ObjectId resolved = git.getRepository().resolve(branch);
                        if (resolved != null) {
                            RevCommit branchCommit = walk.parseCommit(resolved);
                            RevCommit baseCommit = walk.parseCommit(baseId);

                            // отставание
                            walk.markStart(baseCommit);
                            walk.markUninteresting(branchCommit);

                            boolean isBehind = walk.next() != null;
                            baseStatus = isBehind ? BranchInfo.BaseStatusEnum.OUTDATED
                                : BranchInfo.BaseStatusEnum.ACTUAL;
                        } else {
                            log.warn("Failed to resolve ref for branch '{}'", branch);
                        }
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
            gitExceptionResolver.handleNetworkException(e);
            log.warn("Git API error while fetching branches");
            throw new GitBranchesException("Git API error", ERROR_BRANCH_INTERNAL);
        } catch (Exception e) {
            log.error("Unexpected error while fetching branches");
            gitExceptionResolver.handleNetworkException(e);
            throw new GitBranchesException("Unexpected error", ERROR_BRANCH_INTERNAL);
        }
    }

    private String getLastCommitTime(Git git, String branchName) {
        try {
            Ref ref = git.getRepository().findRef(branchName);
            if (ref == null) {
                ref = git.getRepository().findRef("refs/heads/" + branchName);
            }
            
            if (ref != null) {
                try (RevWalk walk = new RevWalk(git.getRepository())) {
                    RevCommit commit = walk.parseCommit(ref.getObjectId());
                    Instant lastCommit = commit.getAuthorIdent().getWhen().toInstant();
                    return lastCommit.toString();
                }
            }
        } catch (Exception e) {
            log.warn("Failed to get last commit time for branch '{}': {}", branchName, e.getMessage());
        }
        return null;
    }

    private Git getGitRepo() {
        if (!localGitRepositoryService.isRepositoryExists() || !localGitRepositoryService.isActiveRepositoryClonedAndMatches()) {
            log.warn("Локальный репозиторий не существует или не совпадает с настройками. Попытка повторного клонирования...");
            try {
                localGitRepositoryService.recloneRepository();
            } catch (IOException e) {
                log.error("Не удалось переклонировать репозиторий: {}", e.getMessage(), e);
                throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_CLONED);
            }
        }

        return localGitRepositoryService.getClonedLocalGit();
    }

    @Override
    public String getCurrentBranch() {
        return "";
    }

    @Override
    public void setCurrentBranch(String branch) {

    }
}

