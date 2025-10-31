package pro.axenix_innovation.axenapi.web.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.client.AdminApiClient;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.model.BranchInfo;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;

import java.util.List;

@Component
@Profile("cloud")
@RequiredArgsConstructor
public class CloudBranchService implements BranchService {

    private final AdminApiClient adminClient;
    private final GitRepositoryService gitRepositoryService;

    private String currentBranch = "main";

    public void setCurrentBranch(String branch) {
        this.currentBranch = branch;
    }

    public String getCurrentBranch() {
        return currentBranch;
    }

    @Override
    public List<BranchInfo> getLocalBranches() {
        return getBranches();
    }

    @Override
    public List<BranchInfo> getBranches() {
        GitRepo repo = gitRepositoryService.getDocumentationGitRepository();
        if (repo == null || !Boolean.TRUE.equals(repo.getEnabled())) {
            throw new IllegalStateException("No active documentation repository configured");
        }

        return adminClient.getRepositoryBranchesWithMetadata(
                repo.getUrl(),
                repo.getToken(),
                this.currentBranch
        );
    }

}