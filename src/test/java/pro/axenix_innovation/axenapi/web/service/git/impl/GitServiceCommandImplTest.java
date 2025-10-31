package pro.axenix_innovation.axenapi.web.service.git.impl;

import org.eclipse.jgit.api.*;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefDatabase;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.transport.FetchResult;
import org.eclipse.jgit.transport.PushResult;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.RemoteRefUpdate;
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
import pro.axenix_innovation.axenapi.web.exception.git.GitException;
import pro.axenix_innovation.axenapi.web.exception.git.GitRebaseException;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.GitExceptionResolver;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService;
import pro.axenix_innovation.axenapi.web.service.git.status.enums.DocumentationStatus;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
    private GitExceptionResolver gitExceptionResolverMock;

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

    @Mock
    FetchCommand fetchCommandMock;

    @Mock
    FetchResult fetchResultMock;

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
        when(localGitRepositoryServiceMock.isActiveRepositoryClonedAndMatches()).thenReturn(true);
        when(localGitRepositoryServiceMock.getRepositoryUrl()).thenReturn("http://example.com/repo.git");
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
            doNothing().when(gitExceptionResolverMock).handleNetworkException(any());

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
        when(commitCommandMock.setAll(true)).thenReturn(commitCommandMock);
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
        updateRepository();
        when(rebaseResultMock.getStatus()).thenReturn(FAST_FORWARD);

        gitCommandServiceImpl.updateRepository();
        verify(localGitMock, times(1)).pull();
        verify(pullCommandMock, times(1)).call();
        verify(pullResultMock, times(1)).getRebaseResult();
    }

    @Test
    void testUpdateRepositoryWithConflictRebaseException() throws GitAPIException, IOException, GitLabApiException {
        updateRepository();
        when(rebaseResultMock.getStatus()).thenReturn(CONFLICTS);
        doNothing().when(gitExceptionResolverMock).handleNetworkException(any());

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

        when(localGitMock.fetch()).thenReturn(fetchCommandMock);
        when(fetchCommandMock.setCredentialsProvider(any())).thenReturn(fetchCommandMock);
        when(fetchCommandMock.setRemoveDeletedRefs(true)).thenReturn(fetchCommandMock);
        when(fetchCommandMock.call()).thenReturn(fetchResultMock);

        Repository repositoryMock = mock(Repository.class);
        when(localGitMock.getRepository()).thenReturn(repositoryMock);
        when(repositoryMock.getBranch()).thenReturn("develop");

        Ref remoteRef = mock(Ref.class);
        when(remoteRef.getName()).thenReturn("refs/remotes/origin/develop");
        when(repositoryMock.exactRef("refs/remotes/origin/develop")).thenReturn(remoteRef);

        when(localGitMock.pull()).thenReturn(pullCommandMock);
        when(pullCommandMock.setCredentialsProvider(any())).thenReturn(pullCommandMock);
        // pullCommand should use fully qualified remote branch name
        when(pullCommandMock.setRemoteBranchName("develop")).thenReturn(pullCommandMock);
        when(pullCommandMock.setRebase(true)).thenReturn(pullCommandMock);
        when(pullCommandMock.call()).thenReturn(pullResultMock);

        when(pullResultMock.getRebaseResult()).thenReturn(rebaseResultMock);
    }

    @Test
    void testPushSuccess() throws Exception {
        String branch = "dev";

        PushCommand pushCommand = mock(PushCommand.class);
        PushResult pushResult = mock(PushResult.class);
        RemoteRefUpdate refUpdate = mock(RemoteRefUpdate.class);

        when(localGitRepositoryServiceMock.getClonedLocalGit()).thenReturn(localGitMock);
        when(localGitMock.push()).thenReturn(pushCommand);
        when(pushCommand.setCredentialsProvider(any())).thenReturn(pushCommand);
        when(pushCommand.setRemote("origin")).thenReturn(pushCommand);
        when(pushCommand.setRefSpecs(any(RefSpec.class))).thenReturn(pushCommand);
        when(pushCommand.setForce(false)).thenReturn(pushCommand);
        when(pushCommand.call()).thenReturn(Collections.singletonList(pushResult));

        when(pushResult.getRemoteUpdate("refs/heads/" + branch)).thenReturn(refUpdate);
        when(refUpdate.getStatus()).thenReturn(RemoteRefUpdate.Status.OK);

        assertDoesNotThrow(() -> gitCommandServiceImpl.push(branch));
        verify(localGitMock).push();
        verify(pushCommand).call();
        verify(pushResult).getRemoteUpdate("refs/heads/" + branch);
    }

    @Test
    void testPushFailureRejectedNonFastForward() throws Exception {
        String branch = "dev";

        PushCommand pushCommand = mock(PushCommand.class);
        PushResult pushResult = mock(PushResult.class);
        RemoteRefUpdate refUpdate = mock(RemoteRefUpdate.class);

        when(localGitRepositoryServiceMock.getClonedLocalGit()).thenReturn(localGitMock);
        when(localGitMock.push()).thenReturn(pushCommand);
        when(pushCommand.setCredentialsProvider(any())).thenReturn(pushCommand);
        when(pushCommand.setRemote("origin")).thenReturn(pushCommand);
        when(pushCommand.setRefSpecs(any(RefSpec.class))).thenReturn(pushCommand);
        when(pushCommand.setForce(false)).thenReturn(pushCommand);
        when(pushCommand.call()).thenReturn(Collections.singletonList(pushResult));

        when(pushResult.getRemoteUpdate("refs/heads/" + branch)).thenReturn(refUpdate);
        when(refUpdate.getStatus()).thenReturn(RemoteRefUpdate.Status.REJECTED_NONFASTFORWARD);
        when(refUpdate.getMessage()).thenReturn("non-fast-forward");

        GitException e = assertThrows(GitException.class, () -> gitCommandServiceImpl.push(branch));
        assertTrue(e.getMessage().contains("REJECTED_NONFASTFORWARD"));
    }
}
