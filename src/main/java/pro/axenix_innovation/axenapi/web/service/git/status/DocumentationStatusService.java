package pro.axenix_innovation.axenapi.web.service.git.status;

import lombok.AllArgsConstructor;
import org.gitlab4j.api.GitLabApi;
import org.gitlab4j.api.GitLabApiException;
import org.gitlab4j.api.models.CompareResults;
import org.gitlab4j.api.models.MergeRequest;
import org.gitlab4j.api.models.MergeRequestFilter;
import org.gitlab4j.api.models.Project;
import org.gitlab4j.models.Constants;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.exception.git.GitException;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.status.enums.DocumentationStatus;
import pro.axenix_innovation.axenapi.web.service.git.status.enums.MergeRequestStatus;

import java.io.IOException;
import java.util.List;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.ERROR_GET_STATUS_DOC;


@Service
@AllArgsConstructor
public class DocumentationStatusService {

    private final LocalGitRepositoryService localGitRepositoryService;

    public String getDocumentationStatus() {
        try {
            String status = checkDocStatus();
            if (status.equals(MergeRequestStatus.PUBLISHED.name())) {
                return DocumentationStatus.ACTUAL.name();
            }

            return status;
        } catch (GitLabApiException | IOException e) {
            throw new GitException(e.getMessage(), ERROR_GET_STATUS_DOC, HttpStatus.BAD_REQUEST);
        }
    }

    private String checkDocStatus() throws GitLabApiException, IOException {
        MergeRequest lastMergeRequest = getLastMergeRequest();
        if (lastMergeRequest == null) {
            return DocumentationStatus.ACTUAL.name();
        }

        return switch (lastMergeRequest.getState()) {
            case "opened", "locked" -> getStatusForOpenOrLocked(lastMergeRequest);
            case "closed" -> MergeRequestStatus.REJECTED.name();
            case "merged" -> getStatusForMerged();
            default -> checkActualBranch();
        };
    }

    private MergeRequest getLastMergeRequest() throws GitLabApiException, IOException {
        GitLabApi gitLabApi = localGitRepositoryService.getGitLabApi();
        Project project = localGitRepositoryService.getGitLabApiProject();

        MergeRequestFilter mergeRequestFilter = new MergeRequestFilter()
                .withProjectId(project.getId())
                .withSourceBranch(localGitRepositoryService.getLocalGitRepository().getBranch())
                .withTargetBranch(localGitRepositoryService.getDefaultBranch())
                .withOrderBy(Constants.MergeRequestOrderBy.CREATED_AT)
                .withSort(Constants.SortOrder.DESC);

        List<MergeRequest> mergeRequests = gitLabApi.getMergeRequestApi().getMergeRequests(mergeRequestFilter);

        return mergeRequests.isEmpty() ? null : mergeRequests.get(0);
    }

    private String checkActualBranch() throws GitLabApiException, IOException {
        GitLabApi gitLabApi = localGitRepositoryService.getGitLabApi();
        Project project = localGitRepositoryService.getGitLabApiProject();
        try {
            CompareResults compare = gitLabApi.getRepositoryApi().compare(
                    project.getId(),
                    localGitRepositoryService.getLocalGitRepository().getBranch(),
                    localGitRepositoryService.getDefaultBranch(),
                    null,
                    null
            );
            boolean compareResult = (compare == null) || compare.getDiffs() == null || compare.getDiffs().isEmpty();

            return compareResult ? DocumentationStatus.ACTUAL.name() : DocumentationStatus.OUTDATED.name();
        } catch (GitLabApiException e) {
            return DocumentationStatus.ACTUAL.name();
        }
    }

    private String getStatusForOpenOrLocked(MergeRequest mergeRequest) {
        return mergeRequest.getHasConflicts()
                ? MergeRequestStatus.CONFLICTED.name()
                : MergeRequestStatus.PENDING_PUBLISH.name();
    }

    private String getStatusForMerged() throws GitLabApiException, IOException {
        String updatingStatus = checkActualBranch();
        return updatingStatus.equals(DocumentationStatus.OUTDATED.name())
                ? updatingStatus
                : MergeRequestStatus.PUBLISHED.name();
    }
}
