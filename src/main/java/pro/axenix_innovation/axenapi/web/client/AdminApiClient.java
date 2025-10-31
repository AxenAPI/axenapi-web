package pro.axenix_innovation.axenapi.web.client;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import pro.axenix_innovation.axenapi.web.config.AppProperties;
import pro.axenix_innovation.axenapi.web.entity.GitLabTreeEntry;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.model.BranchInfo;
import pro.axenix_innovation.axenapi.web.model.GitLabBranch;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
@RequiredArgsConstructor
@Profile("cloud")
public class AdminApiClient {

    private final WebClient.Builder webClientBuilder;
    private final AppProperties appProperties;
    private final WebClient adminServiceWebClient;

    private WebClient getWebClient(String gitLabToken) {
        return webClientBuilder
                .defaultHeader("X-GitLab-Token", gitLabToken)
                .baseUrl(appProperties.admin().baseUrl())
                .build();
    }

    // === УНИВЕРСАЛЬНЫЕ МЕТОДЫ (принимают URL и токен явно) ===

    public List<GitLabTreeEntry> getRepositoryTree(
            String repositoryUrl,
            String gitLabToken,
            String ref,
            String path,
            Boolean recursive) {

        return getWebClient(gitLabToken)
                .get()
                .uri(uriBuilder -> uriBuilder
                        .path("/repository/tree")
                        .queryParam("repositoryUrl", repositoryUrl)
                        .queryParam("ref", ref)
                        .queryParamIfPresent("path", Optional.ofNullable(path))
                        .queryParam("recursive", recursive != null ? recursive : false)
                        .build())
                .retrieve()
                .bodyToFlux(GitLabTreeEntry.class)
                .collectList()
                .block();
    }

    public String getFileContentRaw(
            String repositoryUrl,
            String gitLabToken,
            String filePath,
            String ref) {

        if (filePath != null) {
            filePath = filePath.replaceAll("^/+", "");
        }

        String finalFilePath = filePath;
        return getWebClient(gitLabToken)
                .get()
                .uri(uriBuilder -> uriBuilder
                        .path("/repository/files/{filePath}/raw")
                        .queryParam("repositoryUrl", repositoryUrl)
                        .queryParam("ref", ref)
                        .build(Map.of("filePath", finalFilePath)))
                .retrieve()
                .bodyToMono(String.class)
                .block();
    }

    public List<BranchInfo> getRepositoryBranches(
            String repositoryUrl,
            String gitLabToken,
            Integer perPage,
            Integer page) {

        List<GitLabBranch> gitLabBranches = getWebClient(gitLabToken)
                .get()
                .uri(uriBuilder -> uriBuilder
                        .path("/repository/branches")
                        .queryParam("repositoryUrl", repositoryUrl)
                        .queryParam("perPage", perPage != null ? Math.min(perPage, 100) : 100)
                        .queryParam("page", page != null ? page : 1)
                        .build())
                .retrieve()
                .bodyToFlux(GitLabBranch.class)
                .collectList()
                .block();

        if (gitLabBranches == null) {
            return new ArrayList<>();
        }

        List<BranchInfo> branchInfos = new ArrayList<>();
        for (GitLabBranch gitLabBranch : gitLabBranches) {
            BranchInfo branchInfo = convertToBranchInfo(gitLabBranch);
            branchInfos.add(branchInfo);
        }

        return branchInfos;
    }

    public List<BranchInfo> getAllRepositoryBranches(String repositoryUrl, String gitLabToken) {
        List<BranchInfo> allBranches = new ArrayList<>();
        int page = 1;
        int perPage = 100;
        List<BranchInfo> pageBranches;

        do {
            pageBranches = getRepositoryBranches(repositoryUrl, gitLabToken, perPage, page);
            allBranches.addAll(pageBranches);
            page++;
        } while (pageBranches != null && pageBranches.size() == perPage);

        return allBranches;
    }

    public List<BranchInfo> getRepositoryBranchesWithMetadata(
            String repositoryUrl,
            String gitLabToken,
            String currentBranch) {

        List<GitLabBranch> gitLabBranches = getAllGitLabBranches(repositoryUrl, gitLabToken);
        String baseBranch = getBaseBranch(repositoryUrl, gitLabToken);
        return convertToBranchInfoWithMetadata(gitLabBranches, currentBranch, baseBranch);
    }

    // === ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ===

    private List<GitLabBranch> getAllGitLabBranches(String repositoryUrl, String gitLabToken) {
        List<GitLabBranch> allBranches = new ArrayList<>();
        int page = 1;
        int perPage = 100;
        List<GitLabBranch> pageBranches;

        do {
            int finalPage = page;
            pageBranches = getWebClient(gitLabToken)
                    .get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/repository/branches")
                            .queryParam("repositoryUrl", repositoryUrl)
                            .queryParam("perPage", perPage)
                            .queryParam("page", finalPage)
                            .build())
                    .retrieve()
                    .bodyToFlux(GitLabBranch.class)
                    .collectList()
                    .block();

            if (pageBranches != null) {
                allBranches.addAll(pageBranches);
            }
            page++;
        } while (pageBranches != null && pageBranches.size() == perPage);

        return allBranches;
    }

    private String getBaseBranch(String repositoryUrl, String gitLabToken) {
        List<GitLabBranch> branches = getAllGitLabBranches(repositoryUrl, gitLabToken);
        for (GitLabBranch branch : branches) {
            if ("main".equals(branch.getName()) || "develop".equals(branch.getName())) {
                return branch.getName();
            }
        }
        return "main";
    }

    private BranchInfo convertToBranchInfo(GitLabBranch gitLabBranch) {
        BranchInfo branchInfo = new BranchInfo();
        branchInfo.setName(gitLabBranch.getName());
        branchInfo.setCurrent(false);
        branchInfo.setRemoteStatus(BranchInfo.RemoteStatusEnum.REMOTE);
        branchInfo.setBaseStatus(BranchInfo.BaseStatusEnum.UNKNOWN);

        if (gitLabBranch.getCommit() != null && gitLabBranch.getCommit().getCommittedDate() != null) {
            try {
                OffsetDateTime committedDate = gitLabBranch.getCommit().getCommittedDate();
                Instant instant = committedDate.toInstant();
                branchInfo.setLastCommit(instant.toString());
            } catch (Exception e) {
                branchInfo.setLastCommit(null);
            }
        }

        return branchInfo;
    }

    private List<BranchInfo> convertToBranchInfoWithMetadata(
            List<GitLabBranch> gitLabBranches,
            String currentBranch,
            String baseBranch) {

        List<BranchInfo> result = new ArrayList<>();
        for (GitLabBranch gitLabBranch : gitLabBranches) {
            BranchInfo branchInfo = new BranchInfo();
            branchInfo.setName(gitLabBranch.getName());
            branchInfo.setCurrent(gitLabBranch.getName() != null && gitLabBranch.getName().equals(currentBranch));
            branchInfo.setRemoteStatus(BranchInfo.RemoteStatusEnum.PUBLISHED);
            branchInfo.setBaseStatus(BranchInfo.BaseStatusEnum.ACTUAL);

            if (gitLabBranch.getCommit() != null && gitLabBranch.getCommit().getCommittedDate() != null) {
                try {
                    OffsetDateTime committedDate = gitLabBranch.getCommit().getCommittedDate();
                    Instant instant = committedDate.toInstant();
                    branchInfo.setLastCommit(instant.toString());
                } catch (Exception e) {
                    branchInfo.setLastCommit(null);
                }
            }
            result.add(branchInfo);
        }
        return result;
    }

    // === МЕТОДЫ, НЕ СВЯЗАННЫЕ С РЕПОЗИТОРИЕМ ДОКУМЕНТАЦИИ ===

    public List<GitRepo> getUserRepositories(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID is required");
        }

        return adminServiceWebClient
                .get()
                .uri(appProperties.admin().baseUrl() + "/api/v1/user/{userId}/repositories", userId)
                .retrieve()
                .bodyToFlux(GitRepo.class)
                .collectList()
                .blockOptional()
                .orElse(new ArrayList<>());
    }
}