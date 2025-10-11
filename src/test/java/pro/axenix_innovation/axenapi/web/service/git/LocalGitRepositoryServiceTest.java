package pro.axenix_innovation.axenapi.web.service.git;

import org.eclipse.jgit.api.FetchCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ListBranchCommand;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefDatabase;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.gitlab4j.api.GitLabApi;
import org.gitlab4j.api.GitLabApiException;
import org.gitlab4j.api.ProjectApi;
import org.gitlab4j.api.models.Project;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.*;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.model.BranchInfo;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.doReturn;

public class LocalGitRepositoryServiceTest {

    @InjectMocks
    private LocalGitRepositoryService localGitRepositoryService;

    @Mock
    private GitRepositoryService gitRepositoryServiceMock;

    @Mock
    private GitRepo gitRepoMock;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void testGetRepositoryUrlSuccess() {
        when(gitRepositoryServiceMock.getDocumentationGitRepository()).thenReturn(gitRepoMock);
        when(gitRepoMock.getUrl()).thenReturn("url");

        assertEquals(localGitRepositoryService.getRepositoryUrl(), gitRepoMock.getUrl());
        assertNotNull(gitRepoMock);
    }

    @Test
    void testGetRepositoryUrlWithException() {
        when(gitRepositoryServiceMock.getDocumentationGitRepository()).thenReturn(null);

        assertThrows(RuntimeException.class, () -> localGitRepositoryService.getRepositoryUrl());
    }

    @Test
    void testGetRepositoryTokenSuccess() {
        when(gitRepositoryServiceMock.getDocumentationGitRepository()).thenReturn(gitRepoMock);
        when(gitRepoMock.getToken()).thenReturn("token");

        assertEquals(localGitRepositoryService.getRepositoryToken(), gitRepoMock.getToken());
        assertNotNull(gitRepoMock);
    }

    @Test
    void testGetRepositoryTokenWithException() {
        when(gitRepositoryServiceMock.getDocumentationGitRepository()).thenReturn(null);

        assertThrows(RuntimeException.class, () -> localGitRepositoryService.getRepositoryToken());
    }

    @Test
    void testGetGitLabApiProjectWithException() throws GitLabApiException {
        when(gitRepositoryServiceMock.getDocumentationGitRepository()).thenReturn(gitRepoMock);
        when(gitRepoMock.getUrl()).thenReturn("http://url/url");
        GitLabApi gitLabApiMock = mock(GitLabApi.class);
        ProjectApi projectApiMock = mock(ProjectApi.class);

        when(gitLabApiMock.getProjectApi()).thenReturn(projectApiMock);
        when(projectApiMock.getProject("url", "url")).thenReturn(mock(Project.class));

        assertThrows(GitLabApiException.class, () -> localGitRepositoryService.getGitLabApiProject());
    }

    @Test
    void getBranches_uses_remote_HEAD_as_base() throws Exception {
        GitRepositoryService gitRepositoryService = mock(GitRepositoryService.class);
        MessageHelper messageHelper = mock(MessageHelper.class);
        LocalGitRepositoryService service = new LocalGitRepositoryService(gitRepositoryService, messageHelper);

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        repo.setUrl("http://gitlab.example/group/project");
        repo.setToken("token");
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);

        Git git = mock(Git.class);
        Repository repository = mock(Repository.class);

        FetchCommand fetchCommand = mock(FetchCommand.class, RETURNS_SELF);
        when(git.fetch()).thenReturn(fetchCommand);
        when(fetchCommand.call()).thenReturn(null);

        ListBranchCommand localBranchList = mock(ListBranchCommand.class, RETURNS_SELF);
        ListBranchCommand remoteBranchList = mock(ListBranchCommand.class, RETURNS_SELF);
        when(git.branchList()).thenReturn(localBranchList);
        when(git.branchList().setListMode(ListBranchCommand.ListMode.REMOTE)).thenReturn(remoteBranchList);

        Ref localFeature = mock(Ref.class);
        when(localFeature.getName()).thenReturn("refs/heads/feature");
        when(localBranchList.call()).thenReturn(List.of(localFeature));

        Ref remoteMain = mock(Ref.class);
        when(remoteMain.getName()).thenReturn("refs/remotes/origin/main");
        Ref remoteFeature = mock(Ref.class);
        when(remoteFeature.getName()).thenReturn("refs/remotes/origin/feature");
        when(remoteBranchList.call()).thenReturn(List.of(remoteMain, remoteFeature));

        when(git.getRepository()).thenReturn(repository);
        when(repository.getBranch()).thenReturn("feature");

        // Provide RefDatabase refs for new implementation
        RefDatabase refDb = mock(RefDatabase.class);
        when(repository.getRefDatabase()).thenReturn(refDb);
        Ref localHead = mock(Ref.class);
        when(localHead.getName()).thenReturn("refs/heads/feature");
        when(localHead.getObjectId()).thenReturn(mock(ObjectId.class));
        Ref remoteMainDb = mock(Ref.class);
        when(remoteMainDb.getName()).thenReturn("refs/remotes/origin/main");
        when(remoteMainDb.getObjectId()).thenReturn(mock(ObjectId.class));
        Ref remoteFeatureDb = mock(Ref.class);
        when(remoteFeatureDb.getName()).thenReturn("refs/remotes/origin/feature");
        when(remoteFeatureDb.getObjectId()).thenReturn(mock(ObjectId.class));
        when(refDb.getRefsByPrefix("refs/heads/")).thenReturn(List.of(localHead));
        when(refDb.getRefsByPrefix("refs/remotes/origin/")).thenReturn(List.of(remoteMainDb, remoteFeatureDb));

        Ref headRef = mock(Ref.class);
        Ref targetRef = mock(Ref.class);
        when(targetRef.getName()).thenReturn("refs/remotes/origin/main");
        when(headRef.getTarget()).thenReturn(targetRef);
        when(repository.exactRef("refs/remotes/origin/HEAD")).thenReturn(headRef);

        ObjectId mainId = mock(ObjectId.class);
        ObjectId featureId = mock(ObjectId.class);
        when(repository.resolve("main")).thenReturn(mainId);
        when(repository.resolve("feature")).thenReturn(featureId);
        when(repository.resolve("origin/main")).thenReturn(mainId);

        Ref featureRef = mock(Ref.class);
        when(featureRef.getObjectId()).thenReturn(featureId);
        when(repository.findRef("refs/heads/feature")).thenReturn(featureRef);
        when(repository.findRef("refs/remotes/origin/main")).thenReturn(mock(Ref.class));

        PersonIdent authorIdent = mock(PersonIdent.class);
        when(authorIdent.getWhen()).thenReturn(Date.from(Instant.now()));

        RevCommit mockCommit = mock(RevCommit.class);
        when(mockCommit.getAuthorIdent()).thenReturn(authorIdent);
        when(mockCommit.getId()).thenReturn(mock(ObjectId.class));

        try (MockedConstruction<RevWalk> mockedRevWalk = mockConstruction(RevWalk.class, (revWalk, context) -> {
            doAnswer(inv -> mockCommit).when(revWalk).parseCommit(any());
            doNothing().when(revWalk).markStart(Mockito.<RevCommit>any());
            when(revWalk.iterator()).thenReturn(Collections.singleton(mockCommit).iterator());
            when(revWalk.next()).thenReturn(mockCommit).thenReturn(null);
            doNothing().when(revWalk).close();
        })) {
            LocalGitRepositoryService serviceSpy = spy(service);
            doReturn(true).when(serviceSpy).isRepositoryExists();
            doReturn(git).when(serviceSpy).getClonedLocalGit();
            doReturn(new UsernamePasswordCredentialsProvider("user", "token"))
                    .when(serviceSpy).getLocalCredentialsProvider();

            List<BranchInfo> branches = serviceSpy.getBranches();

            assertNotNull(branches);
            assertFalse(branches.isEmpty());
            Set<String> names = branches.stream().map(BranchInfo::getName).collect(Collectors.toSet());
            assertTrue(names.contains("main"));
            assertTrue(names.contains("feature"));
        }
    }
}
