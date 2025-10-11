package pro.axenix_innovation.axenapi.web.service.git.status;

import org.eclipse.jgit.lib.Repository;
import org.gitlab4j.api.GitLabApi;
import org.gitlab4j.api.GitLabApiException;
import org.gitlab4j.api.MergeRequestApi;
import org.gitlab4j.api.RepositoryApi;
import org.gitlab4j.api.models.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.status.enums.DocumentationStatus;
import pro.axenix_innovation.axenapi.web.service.git.status.enums.MergeRequestStatus;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService.DEFAULT_MAIN_BRANCH;

public class DocumentationStatusServiceTest {

    @InjectMocks
    private DocumentationStatusService documentationStatusService;

    @Mock
    private GitLabApi gitLabApiMock;

    @Mock
    private Project projectMock;

    @Mock
    private LocalGitRepositoryService localGitRepositoryServiceMock;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    public void testGetDocumentationStatusMRNotExists() throws GitLabApiException, IOException {
        MergeRequest lastMergeRequest = getLastMergeRequest(false);

        String status = documentationStatusService.getDocumentationStatus();

        assertEquals(status, DocumentationStatus.ACTUAL.name());
        assertNull(lastMergeRequest);
        verify(localGitRepositoryServiceMock).getGitLabApi();
        verify(localGitRepositoryServiceMock).getGitLabApiProject();
        verify(localGitRepositoryServiceMock).getLocalGitRepository();
    }

    @Test
    public void testGetDocumentationStatusMROpened() throws GitLabApiException, IOException {
        MergeRequest lastMergeRequest = getLastMergeRequest(true);
        when(lastMergeRequest.getState()).thenReturn("opened");
        when(lastMergeRequest.getHasConflicts()).thenReturn(false);

        String status = documentationStatusService.getDocumentationStatus();

        assertEquals(status, MergeRequestStatus.PENDING_PUBLISH.name());
        assertNotNull(lastMergeRequest);
        verify(localGitRepositoryServiceMock).getGitLabApi();
        verify(localGitRepositoryServiceMock).getGitLabApiProject();
        verify(localGitRepositoryServiceMock).getLocalGitRepository();
    }

    @Test
    public void testGetDocumentationStatusMRHasConflicts() throws GitLabApiException, IOException {
        MergeRequest lastMergeRequest = getLastMergeRequest(true);
        when(lastMergeRequest.getState()).thenReturn("opened");
        when(lastMergeRequest.getHasConflicts()).thenReturn(true);

        String status = documentationStatusService.getDocumentationStatus();

        assertEquals(status, MergeRequestStatus.CONFLICTED.name());
        assertNotNull(lastMergeRequest);
        verify(localGitRepositoryServiceMock).getGitLabApi();
        verify(localGitRepositoryServiceMock).getGitLabApiProject();
        verify(localGitRepositoryServiceMock).getLocalGitRepository();
    }

    @Test
    public void testGetDocumentationStatusMRClosed() throws GitLabApiException, IOException {
        MergeRequest lastMergeRequest = getLastMergeRequest(true);
        when(lastMergeRequest.getState()).thenReturn("closed");

        String status = documentationStatusService.getDocumentationStatus();

        assertEquals(status, MergeRequestStatus.REJECTED.name());
        assertNotNull(lastMergeRequest);
        verify(localGitRepositoryServiceMock).getGitLabApiProject();
        verify(localGitRepositoryServiceMock).getLocalGitRepository();
    }

    @Test
    public void testGetDocumentationStatusMRMergedIsActual() throws GitLabApiException, IOException {
        MergeRequest lastMergeRequest = getLastMergeRequest(true);
        when(lastMergeRequest.getState()).thenReturn("merged");
        String actualStatus = checkActualBranch(true);

        String status = documentationStatusService.getDocumentationStatus();

        assertEquals(status, DocumentationStatus.ACTUAL.name());
        assertEquals(actualStatus, DocumentationStatus.ACTUAL.name());
        assertNotNull(lastMergeRequest);
        verify(localGitRepositoryServiceMock, times(2)).getGitLabApi();
        verify(localGitRepositoryServiceMock, times(2)).getGitLabApiProject();
        verify(localGitRepositoryServiceMock, times(2)).getLocalGitRepository();
    }

    @Test
    public void testGetDocumentationStatusMRMergedIsOutdated() throws GitLabApiException, IOException {
        MergeRequest lastMergeRequest = getLastMergeRequest(true);
        when(lastMergeRequest.getState()).thenReturn("merged");
        String actualStatus = checkActualBranch(false);

        String status = documentationStatusService.getDocumentationStatus();

        assertEquals(status, DocumentationStatus.OUTDATED.name());
        assertEquals(actualStatus, DocumentationStatus.OUTDATED.name());
        assertNotNull(lastMergeRequest);
        verify(localGitRepositoryServiceMock, times(2)).getGitLabApi();
        verify(localGitRepositoryServiceMock, times(2)).getGitLabApiProject();
        verify(localGitRepositoryServiceMock, times(2)).getLocalGitRepository();
    }

    private MergeRequest getLastMergeRequest(boolean mrIsExists) throws GitLabApiException, IOException {
        MergeRequestApi mergeRequestApiMock = mock(MergeRequestApi.class);
        Repository repositoryMock = mock(Repository.class);
        MergeRequest mergeRequestMock = mock(MergeRequest.class);
        List<MergeRequest> mergeRequests = Arrays.asList(mergeRequestMock, mock(MergeRequest.class));

        when(localGitRepositoryServiceMock.getGitLabApi()).thenReturn(gitLabApiMock);
        when(localGitRepositoryServiceMock.getGitLabApiProject()).thenReturn(projectMock);
        when(projectMock.getId()).thenReturn(1L);
        when(localGitRepositoryServiceMock.getLocalGitRepository()).thenReturn(repositoryMock);
        when(repositoryMock.getBranch()).thenReturn("branch");
        when(gitLabApiMock.getMergeRequestApi()).thenReturn(mergeRequestApiMock);

        if (mrIsExists) {
            when(mergeRequestApiMock.getMergeRequests(any(MergeRequestFilter.class))).thenReturn(mergeRequests);
            return mergeRequestMock;
        } else {
            when(mergeRequestApiMock.getMergeRequests(any(MergeRequestFilter.class))).thenReturn(List.of());
            return null;
        }
    }

    private String checkActualBranch(boolean isActual) throws GitLabApiException, IOException {
        CompareResults compareResultsMock = mock(CompareResults.class);
        RepositoryApi repositoryApiMock = mock(RepositoryApi.class);
        Repository repositoryMock = mock(Repository.class);
        Diff diffMock = mock(Diff.class);

        when(localGitRepositoryServiceMock.getGitLabApi()).thenReturn(gitLabApiMock);
        when(localGitRepositoryServiceMock.getGitLabApiProject()).thenReturn(projectMock);
        when(gitLabApiMock.getRepositoryApi()).thenReturn(repositoryApiMock);
        when(localGitRepositoryServiceMock.getLocalGitRepository()).thenReturn(repositoryMock);
        when(repositoryMock.getBranch()).thenReturn("branch");
        String defaultBranch = "develop";
        when(localGitRepositoryServiceMock.getDefaultBranch()).thenReturn(defaultBranch);
        when(repositoryApiMock
                .compare(1L, "branch", defaultBranch, null, null)
        ).thenReturn(compareResultsMock);

        if (isActual) {
            when(compareResultsMock.getDiffs()).thenReturn(null);
            return DocumentationStatus.ACTUAL.name();
        } else {
            List<Diff> diffs = Arrays.asList(diffMock, mock(Diff.class));
            when(compareResultsMock.getDiffs()).thenReturn(diffs);
            return DocumentationStatus.OUTDATED.name();
        }
    }
}
