package pro.axenix_innovation.axenapi.web.service.git.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.*;
import org.springframework.context.ApplicationContext;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;
import pro.axenix_innovation.axenapi.web.exception.git.GitRepositoryException;
import pro.axenix_innovation.axenapi.web.mapper.GitRepoMapper;
import pro.axenix_innovation.axenapi.web.model.GitRepoDto;
import pro.axenix_innovation.axenapi.web.repository.GitRepository;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService;

import java.io.IOException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class GitRepositoryServiceImplTest {

    @InjectMocks
    private GitRepositoryServiceImpl service;

    @Mock
    private GitRepository gitRepository;

    @Mock
    private GitRepoMapper gitRepoMapper;

    @Mock
    private MessageHelper messageHelper;

    @Mock
    private ApplicationContext applicationContext;

    @Mock
    private LocalGitRepositoryService localGitRepositoryService;

    @Mock
    private GitCommandService gitCommandService;

    @Mock
    private DocumentationStatusService documentationStatusService;

    @BeforeEach
    void init() {
        MockitoAnnotations.openMocks(this);
    }

    private GitRepo prepareRepo(GitRepoType type) {
        GitRepo repo = new GitRepo();
        repo.setType(type);
        return repo;
    }

    @Test
    void changeActivationAndSync_enable_reclone_when_not_matching_and_persist_localPath() throws IOException {
        String id = "id-1";
        GitRepo entity = prepareRepo(GitRepoType.DOCUMENTATION);
        entity.setUrl("https://gitlab.com/test/repo");
        entity.setToken("test-token");
        when(gitRepository.findById(id)).thenReturn(Optional.of(entity));
        when(gitRepository.updateEnabledByType(eq(GitRepoType.DOCUMENTATION), eq(false))).thenReturn(1);
        when(gitRepository.updateEnabled(eq(id), eq(true))).thenReturn(1);

        when(applicationContext.getBean(LocalGitRepositoryService.class)).thenReturn(localGitRepositoryService);
        when(applicationContext.getBean(GitCommandService.class)).thenReturn(gitCommandService);
        when(applicationContext.getBean(DocumentationStatusService.class)).thenReturn(documentationStatusService);

        // Mock token validation
        when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(true);
        when(localGitRepositoryService.isActiveRepositoryClonedAndMatches()).thenReturn(false);
        when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);

        String newLocalPath = "C:/path/to/repo";
        when(gitCommandService.cloneProject()).thenReturn(newLocalPath);

        // Ensure save returns same entity to keep mutation visible for final getById
        when(gitRepository.save(any(GitRepo.class))).thenAnswer(a -> a.getArgument(0));

        GitRepo result = service.changeActivationAndSync(id, true);

        verify(localGitRepositoryService).deleteLocalRepository();
        verify(gitCommandService).cloneProject();
        verify(gitRepository, atLeastOnce()).save(any(GitRepo.class));
        verify(documentationStatusService).getDocumentationStatus();

        assertEquals(newLocalPath, entity.getLocalPath());
        assertSame(entity, result);
    }

    @Test
    void changeActivationAndSync_enable_updates_only_when_matching() throws IOException {
        String id = "id-2";
        GitRepo entity = prepareRepo(GitRepoType.DOCUMENTATION);
        entity.setUrl("https://gitlab.com/test/repo");
        entity.setToken("test-token");
        when(gitRepository.findById(id)).thenReturn(Optional.of(entity));
        when(gitRepository.updateEnabledByType(eq(GitRepoType.DOCUMENTATION), eq(false))).thenReturn(1);
        when(gitRepository.updateEnabled(eq(id), eq(true))).thenReturn(1);

        when(applicationContext.getBean(LocalGitRepositoryService.class)).thenReturn(localGitRepositoryService);
        when(applicationContext.getBean(GitCommandService.class)).thenReturn(gitCommandService);
        when(applicationContext.getBean(DocumentationStatusService.class)).thenReturn(documentationStatusService);

        // Mock token validation
        when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(true);
        when(localGitRepositoryService.isActiveRepositoryClonedAndMatches()).thenReturn(true);

        GitRepo result = service.changeActivationAndSync(id, true);

        verify(localGitRepositoryService, never()).deleteLocalRepository();
        verify(gitCommandService, never()).cloneProject();
        verify(gitCommandService).updateRepository();
        verify(gitRepository, never()).save(any()); // no localPath update expected
        verify(documentationStatusService).getDocumentationStatus();
        assertSame(entity, result);
    }

    @Test
    void changeActivationAndSync_disable_does_not_touch_git() {
        String id = "id-3";
        GitRepo entity = prepareRepo(GitRepoType.DOCUMENTATION);
        when(gitRepository.findById(id)).thenReturn(Optional.of(entity));
        when(gitRepository.updateEnabled(eq(id), eq(false))).thenReturn(1);

        GitRepo out = service.changeActivationAndSync(id, false);

        assertSame(entity, out);
        verifyNoInteractions(applicationContext);
    }

    @Test
    void put_strips_dot_git_from_url_before_mapping() {
        String id = "id-4";
        GitRepoDto dto = new GitRepoDto();
        dto.setUrl("https://gitlab.com/group/project.git");

        GitRepo entity = new GitRepo();
        when(gitRepository.findById(id)).thenReturn(Optional.of(entity));

        // Capture the DTO passed into the mapper to ensure URL normalization is applied
        ArgumentCaptor<GitRepoDto> dtoCaptor = ArgumentCaptor.forClass(GitRepoDto.class);
        doAnswer(inv -> {
            GitRepoDto cap = inv.getArgument(0);
            GitRepo ent = inv.getArgument(1);
            ent.setUrl(cap.getUrl());
            return null;
        }).when(gitRepoMapper).fillEntity(dtoCaptor.capture(), eq(entity));

        when(gitRepository.save(entity)).thenReturn(entity);

        GitRepo saved = service.put(id, dto);

        assertNotNull(saved);
        assertEquals("https://gitlab.com/group/project", dtoCaptor.getValue().getUrl());
        assertEquals("https://gitlab.com/group/project", entity.getUrl());
        verify(gitRepository).save(entity);
    }

}
