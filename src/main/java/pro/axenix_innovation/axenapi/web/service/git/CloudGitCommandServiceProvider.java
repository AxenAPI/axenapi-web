package pro.axenix_innovation.axenapi.web.service.git;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.client.AdminApiClient;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.exception.git.BranchAlreadyExistsException;
import pro.axenix_innovation.axenapi.web.exception.git.BranchNotFoundException;
import pro.axenix_innovation.axenapi.web.exception.git.GitBranchesException;
import pro.axenix_innovation.axenapi.web.model.BranchInfo;
import pro.axenix_innovation.axenapi.web.service.BranchService;
import pro.axenix_innovation.axenapi.web.service.CloudBranchService;
import pro.axenix_innovation.axenapi.web.service.CloudDocumentationProvider;
import pro.axenix_innovation.axenapi.web.service.DocumentationProvider;

import java.util.List;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.ERROR_BRANCH_INTERNAL;

@Component
@Slf4j
@RequiredArgsConstructor
@Profile("cloud")
public class CloudGitCommandServiceProvider implements GitCommandServiceProvider {

    private final AdminApiClient adminClient;
    private final BranchService branchService;
    private final DocumentationProvider documentationProvider;
    private final GitRepositoryService gitRepositoryService;
    @Override
    public void checkoutBranch(String branchName) {
        log.info("Checking out to branch '{}' in cloud mode", branchName);

        try {
            // Получаем активный репозиторий
            GitRepo repo = gitRepositoryService.getDocumentationGitRepository();
            if (repo == null || !Boolean.TRUE.equals(repo.getEnabled())) {
                throw new IllegalStateException("No active documentation repository configured");
            }

            // Получаем список веток с использованием URL и токена
            List<BranchInfo> branches = adminClient.getAllRepositoryBranches(
                    repo.getUrl(),
                    repo.getToken()
            );

            boolean branchExists = branches.stream()
                    .anyMatch(branch -> branch.getName() != null && branch.getName().equals(branchName));

            if (!branchExists) {
                log.error("Branch '{}' not found in repository", branchName);
                throw new BranchNotFoundException("Branch not found: " + branchName);
            }

            ((CloudBranchService) branchService).setCurrentBranch(branchName);

            if (documentationProvider instanceof CloudDocumentationProvider) {
                ((CloudDocumentationProvider) documentationProvider).invalidateCache();
            }

            log.info("Successfully switched to branch '{}'", branchName);

        } catch (BranchNotFoundException e) {
            log.error("Branch '{}' not found during checkout", branchName);
            throw new NotFoundException(AppCodeMessageKey.BRANCH_ERROR_NOT_FOUND);

        } catch (BranchAlreadyExistsException e) {
            // Re-throw BranchAlreadyExistsException as-is to preserve specific error information
            throw e;
        } catch (BadRequestException e) {
            log.error("Bad request during branch checkout '{}': {}", branchName, e.getMessage());
            throw new BadRequestException(AppCodeMessageKey.BRANCHES_ERROR_BAD_REQUEST);

        } catch (Exception e) {
            log.error("Internal error during branch checkout '{}': {}", branchName, e.getMessage(), e);
            throw new GitBranchesException("Internal error", ERROR_BRANCH_INTERNAL);
        }
    }
}