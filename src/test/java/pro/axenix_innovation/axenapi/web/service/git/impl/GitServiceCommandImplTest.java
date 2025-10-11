package pro.axenix_innovation.axenapi.web.service.git.impl;

import org.eclipse.jgit.api.*;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefDatabase;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.gitlab4j.api.GitLabApi;
import org.gitlab4j.api.GitLabApiException;
import org.gitlab4j.api.MergeRequestApi;
import org.gitlab4j.api.UserApi;
import org.gitlab4j.api.models.MergeRequest;
import org.gitlab4j.api.models.Project;
import org.gitlab4j.api.models.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import pro.axenix_innovation.axenapi.web.exception.git.GitCloneException;
import pro.axenix_innovation.axenapi.web.exception.git.GitRebaseException;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService;
import pro.axenix_innovation.axenapi.web.service.git.status.enums.DocumentationStatus;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.eclipse.jgit.api.RebaseResult.Status.CONFLICTS;
import static org.eclipse.jgit.api.RebaseResult.Status.FAST_FORWARD;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

public class GitServiceCommandImplTest {

    @InjectMocks
    private GitCommandServiceImpl gitCommandServiceImpl;

    @Mock
    private LocalGitRepositoryService localGitRepositoryServiceMock;

    @Mock
    private Git localGitMock;

    @Mock
    private CheckoutCommand checkoutCommandMock;

    @Mock
    private DocumentationStatusService documentationStatusService;

    @Mock
    private MessageHelper messageHelper;

    @Mock
    Repository repositoryMock;

    @Mock
    Project projectMock;

    @Mock
    PullCommand pullCommandMock;

    @Mock
    PullResult pullResultMock;

    @Mock
    RebaseResult rebaseResultMock;

    private final String docPath = "section1/1";
    private final String mrTitle = "title";

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(localGitRepositoryServiceMock.getClonedLocalGit()).thenReturn(localGitMock);
        when(localGitRepositoryServiceMock.isRepositoryExists()).thenReturn(true);
    }

    @Test
    public void testCloneProjectIfProjectExists() {
        when(localGitRepositoryServiceMock.isRepositoryExists()).thenReturn(true);
        when(localGitRepositoryServiceMock.getClonedLocalGit()).thenReturn(localGitMock);

        File fileMock = mock(File.class);
        when(localGitMock.getRepository()).thenReturn(repositoryMock);
        when(repositoryMock.getDirectory()).thenReturn(fileMock);
        when(fileMock.getAbsolutePath()).thenReturn("path");

        String result = gitCommandServiceImpl.cloneProject();

        assertNotNull(result);
    }

    @Test
    public void testCloneProjectIfProjectNotExists() throws GitAPIException, IOException, GitLabApiException {
        AtomicBoolean flg = new AtomicBoolean();
        when(localGitRepositoryServiceMock.isRepositoryExists()).thenAnswer(a -> flg.get());

        CloneCommand cloneCommandMock = mock(CloneCommand.class);
        when(localGitRepositoryServiceMock.getRepositoryUrl()).thenReturn("uri");
        when(cloneCommandMock.setURI(anyString())).thenReturn(cloneCommandMock);
        when(cloneCommandMock.setCredentialsProvider(any())).thenReturn(cloneCommandMock);
        when(cloneCommandMock.setDirectory(any())).thenReturn(cloneCommandMock);
        when(cloneCommandMock.setCloneAllBranches(true)).thenReturn(cloneCommandMock);
        try (MockedStatic<Git> gitMock = mockStatic(Git.class)) {
            gitMock.when(Git::cloneRepository).thenReturn(cloneCommandMock);
            when(cloneCommandMock.call()).then(a -> {
                flg.set(true);
                return localGitMock;
            });

            checkoutCommand(true);

            File fileMock = mock(File.class);
            when(localGitMock.getRepository()).thenReturn(repositoryMock);
            when(repositoryMock.getDirectory()).thenReturn(fileMock);
            when(fileMock.getAbsolutePath()).thenReturn("path");

            String result = gitCommandServiceImpl.cloneProject();

            assertNotNull(result);
            verify(cloneCommandMock).setURI("uri");
            verify(cloneCommandMock).setCloneAllBranches(true);
            verify(cloneCommandMock).call();
        }
    }

    @Test
    void testCloneProjectWithException() throws GitAPIException {
        try (MockedStatic<Git> gitMock = mockStatic(Git.class)) {
            CloneCommand cloneCommandMock = mock(CloneCommand.class);
            gitMock.when(Git::cloneRepository).thenReturn(cloneCommandMock);
            when(localGitRepositoryServiceMock.isRepositoryExists()).thenReturn(false);
            when(cloneCommandMock.setURI(anyString())).thenReturn(cloneCommandMock);
            when(cloneCommandMock.call()).thenThrow(new RuntimeException("Error"));

            assertThrows(GitCloneException.class, () -> gitCommandServiceImpl.cloneProject());
        }
    }

    @Test
    void testCreateCommitSuccess() throws GitAPIException, IOException {
        CommitCommand commitCommandMock = mock(CommitCommand.class);
        StatusCommand statusCommandMock = mock(StatusCommand.class);
        Status statusMock = mock(Status.class);
        Set<String> added = new HashSet<>();
        Set<String> changed = new HashSet<>();
        added.add("file1");
        changed.add("file1");

        afterCommit(statusMock);
        when(statusMock.getAdded()).thenReturn(added);
        when(statusMock.getChanged()).thenReturn(changed);

        when(localGitMock.commit()).thenReturn(commitCommandMock);
        when(commitCommandMock.setMessage(anyString())).thenReturn(commitCommandMock);
        when(commitCommandMock.setCredentialsProvider(any())).thenReturn(commitCommandMock);
        when(commitCommandMock.call()).thenReturn(mock(RevCommit.class));

        gitCommandServiceImpl.createCommit();

        assertNotNull(commitCommandMock);
        assertNotNull(statusCommandMock);
        verify(commitCommandMock).call();
    }

    @Test
    void testCreateCommitWithExceptionNotChanges() throws GitAPIException, IOException {
        Status statusMock = mock(Status.class);
        afterCommit(statusMock);
        when(statusMock.getAdded()).thenReturn(new HashSet<>());
        when(statusMock.getChanged()).thenReturn(new HashSet<>());

        assertThrows(RuntimeException.class, () -> gitCommandServiceImpl.createCommit());
    }

    @Test
    void testAddFileSuccess() throws GitAPIException, IOException {
        Status statusMock = mock(Status.class);
        AddCommand addCommandMock = mock(AddCommand.class);
        Set<String> added = new HashSet<>();
        added.add(docPath);

        afterCommit(statusMock);
        when(localGitMock.add()).thenReturn(addCommandMock);
        when(addCommandMock.addFilepattern(docPath)).thenReturn(addCommandMock);
        when(addCommandMock.call()).thenReturn(mock(DirCache.class));
        when(statusMock.getRemoved()).thenReturn(new HashSet<>());
        when(statusMock.getChanged()).thenReturn(new HashSet<>());
        when(statusMock.getMissing()).thenReturn(new HashSet<>());
        when(statusMock.getAdded()).thenReturn(added);

        gitCommandServiceImpl.addFile(docPath);
        assertNotNull(addCommandMock);
        assertNotNull(statusMock);
        verify(addCommandMock).call();
    }

    @Test
    void testAddFileWithExceptionNotChanges() throws GitAPIException, IOException {
        Status statusMock = mock(Status.class);
        AddCommand addCommandMock = mock(AddCommand.class);

        afterCommit(statusMock);
        when(localGitMock.add()).thenReturn(addCommandMock);
        when(addCommandMock.addFilepattern(docPath)).thenReturn(addCommandMock);
        when(addCommandMock.call()).thenReturn(mock(DirCache.class));
        when(statusMock.getAdded()).thenReturn(new HashSet<>());

        assertThrows(RuntimeException.class, () -> gitCommandServiceImpl.addFile(docPath));
    }

    @Test
    void testCreateMergeRequestSuccess() throws Exception {
        Git localGitMock = mock(Git.class);
        PushCommand pushCommandMock = mock(PushCommand.class);
        when(localGitRepositoryServiceMock.getClonedLocalGit()).thenReturn(localGitMock);
        when(localGitMock.push()).thenReturn(pushCommandMock);
        when(pushCommandMock.setCredentialsProvider(any())).thenReturn(pushCommandMock);
        when(pushCommandMock.call()).thenReturn(Collections.emptyList());

        when(localGitRepositoryServiceMock.getLocalGitRepository()).thenReturn(repositoryMock);
        when(repositoryMock.getBranch()).thenReturn("develop"); // исходная ветка

        Project projectMock = mock(Project.class);
        when(localGitRepositoryServiceMock.getGitLabApiProject()).thenReturn(projectMock);
        when(projectMock.getId()).thenReturn(1L);
        when(projectMock.getDefaultBranch()).thenReturn("main"); // дефолтная ветка

        GitLabApi gitLabApiMock = mock(GitLabApi.class);
        MergeRequestApi mergeRequestApiMock = mock(MergeRequestApi.class);
        MergeRequest mergeRequestMock = mock(MergeRequest.class);
        UserApi userApiMock = mock(UserApi.class);
        User userMock = mock(User.class);

        when(localGitRepositoryServiceMock.getGitLabApi()).thenReturn(gitLabApiMock);
        when(gitLabApiMock.getUserApi()).thenReturn(userApiMock);
        when(userApiMock.getCurrentUser()).thenReturn(userMock);
        when(userMock.getId()).thenReturn(1L);
        when(gitLabApiMock.getMergeRequestApi()).thenReturn(mergeRequestApiMock);
        when(mergeRequestApiMock.createMergeRequest(
                anyLong(), anyString(), anyString(), anyString(), anyString(), anyLong()))
                .thenReturn(mergeRequestMock);
        when(mergeRequestMock.getWebUrl()).thenReturn("url");

        String result = gitCommandServiceImpl.createMergeRequest("mrTitle");

        assertNotNull(result);
        assertEquals("url", result);
        verify(pushCommandMock).call();
        verify(mergeRequestApiMock).createMergeRequest(
                anyLong(), eq("develop"), eq("main"), eq("mrTitle"), eq(""), eq(1L));
    }

    @Test
    void testCreateMergeRequestWithPushException() throws GitAPIException {
        PushCommand pushCommandMock = mock(PushCommand.class);

        when(localGitRepositoryServiceMock.getClonedLocalGit()).thenReturn(localGitMock);
        when(localGitMock.push()).thenReturn(pushCommandMock);
        when(pushCommandMock.setCredentialsProvider(any())).thenReturn(pushCommandMock);
        when(pushCommandMock.call()).thenThrow(new RuntimeException("Error"));

        assertThrows(RuntimeException.class, () -> gitCommandServiceImpl.createMergeRequest(mrTitle));
    }

    @Test
    void testUpdateRepositorySuccess() throws GitAPIException, GitLabApiException, IOException {
        PushCommand pushCommandMock = mock(PushCommand.class);

        updateRepository();
        when(rebaseResultMock.getStatus()).thenReturn(FAST_FORWARD);

        when(localGitMock.push()).thenReturn(pushCommandMock);
        when(pushCommandMock.setCredentialsProvider(any())).thenReturn(pushCommandMock);
        when(pushCommandMock.call()).thenReturn(Collections.emptyList());

        gitCommandServiceImpl.updateRepository();
        verify(localGitMock, times(1)).pull();
        verify(pullCommandMock, times(1)).call();
        verify(pullResultMock, times(1)).getRebaseResult();
        verify(localGitMock, times(1)).push();
        verify(pushCommandMock, times(1)).call();
    }

    @Test
    void testUpdateRepositoryWithConflictRebaseException() throws GitAPIException, IOException, GitLabApiException {
        updateRepository();
        when(rebaseResultMock.getStatus()).thenReturn(CONFLICTS);

        GitRebaseException exception = assertThrows(GitRebaseException.class, () ->
                gitCommandServiceImpl.updateRepository()
        );
        assertTrue(exception.getMessage().contains("Rebase conflicts detected"));
    }

    private void afterCommit(Status statusMock) throws IOException, GitAPIException {
        StatusCommand statusCommandMock = mock(StatusCommand.class);

        when(localGitRepositoryServiceMock.getLocalGitRepository()).thenReturn(repositoryMock);
        when(repositoryMock.getBranch()).thenReturn("dev");
        when(localGitRepositoryServiceMock.getClonedLocalGit()).thenReturn(localGitMock);
        when(localGitMock.status()).thenReturn(statusCommandMock);
        when(statusCommandMock.call()).thenReturn(statusMock);
    }

    private void checkoutCommand(Boolean isNewLocalBranch) throws GitAPIException, IOException, GitLabApiException {
        when(localGitMock.checkout()).thenReturn(checkoutCommandMock);
        when(checkoutCommandMock.setName(anyString())).thenReturn(checkoutCommandMock);

        ListBranchCommand listBranchCommandMock = mock(ListBranchCommand.class);
        Ref branchMock = mock(Ref.class);

        when(branchMock.getName()).thenReturn("refs/heads/develop");
        when(localGitRepositoryServiceMock.getClonedLocalGit()).thenReturn(localGitMock);
        when(localGitMock.branchList()).thenReturn(listBranchCommandMock);
        when(listBranchCommandMock.setListMode(ListBranchCommand.ListMode.ALL)).thenReturn(listBranchCommandMock);
        when(listBranchCommandMock.call()).thenReturn(Collections.singletonList(branchMock));

        when(documentationStatusService.getDocumentationStatus()).thenReturn(DocumentationStatus.ACTUAL.name());
        if (isNewLocalBranch ) {
            getRemoteBranch();
            when(checkoutCommandMock.setStartPoint(anyString())).thenReturn(checkoutCommandMock);
        }

        when(checkoutCommandMock.call()).thenReturn(mock(Ref.class));
    }

    private void getRemoteBranch() throws IOException {
        RefDatabase refDatabaseMock = mock(RefDatabase.class);
        when(localGitMock.getRepository()).thenReturn(repositoryMock);
        when(repositoryMock.getRefDatabase()).thenReturn(refDatabaseMock);

        // Provide an exact remote ref for the branch so getRemoteBranch() succeeds
        Ref remoteRef = mock(Ref.class);
        when(remoteRef.getName()).thenReturn("refs/remotes/origin/develop");
        when(refDatabaseMock.getRefs()).thenReturn(List.of(remoteRef));

        when(checkoutCommandMock.setStartPoint("refs/remotes/origin/develop")).thenReturn(checkoutCommandMock);
    }

    private void updateRepository() throws GitLabApiException, IOException, GitAPIException {
        when(localGitRepositoryServiceMock.getGitLabApiProject()).thenReturn(projectMock);
        when(projectMock.getDefaultBranch()).thenReturn("develop");

        getRemoteBranch();
        when(localGitMock.pull()).thenReturn(pullCommandMock);
        when(pullCommandMock.setCredentialsProvider(any())).thenReturn(pullCommandMock);
        // pullCommand should use fully qualified remote branch name
        when(pullCommandMock.setRemoteBranchName("refs/remotes/origin/develop")).thenReturn(pullCommandMock);
        when(pullCommandMock.setRebase(true)).thenReturn(pullCommandMock);
        when(pullCommandMock.call()).thenReturn(pullResultMock);

        when(pullResultMock.getRebaseResult()).thenReturn(rebaseResultMock);
    }
}
