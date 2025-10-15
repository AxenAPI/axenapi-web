package pro.axenix_innovation.axenapi.web.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
public class GitRepositoryServiceTest {
    @Autowired
    GitRepositoryService gitRepositoryService;

    @MockitoBean
    private MessageHelper messageHelper;

    @Autowired
    private LocalGitRepositoryService localGitRepositoryService;

    @Test
    @Sql(statements = {
        "insert into gitrepo (token, url, type, enabled) values ('token', 'localhost', 'DOCUMENTATION', true);",
        "insert into gitrepo (token, url, type, enabled) values ('token', 'localhost', 'CODE', true);"
    })
    void shouldSuccessfullyGetEnabledDocRepo() {
        GitRepo gitRepo = gitRepositoryService.getDocumentationGitRepository();
        assertNotNull(gitRepo);
        assertEquals(GitRepoType.DOCUMENTATION, gitRepo.getType());
    }

    @Test
    @Sql(statements = {
        "insert into gitrepo (token, url, type, enabled) values ('token', 'localhost', 'DOCUMENTATION', false);",
        "insert into gitrepo (token, url, type, enabled) values ('token', 'localhost', 'CODE', true);"
    })
    void shouldSuccessfullyPassDisabledDocRepo() {
        GitRepo gitRepo = gitRepositoryService.getDocumentationGitRepository();
        assertNull(gitRepo);
    }

    @Test
    void testGetBranchesThrowsBadRequestIfRepoNotCloned() {
        LocalGitRepositoryService spyService = spy(localGitRepositoryService);
        doReturn(false).when(spyService).isRepositoryExists();

        when(messageHelper.getMessage(any(BadRequestException.class)))
                .thenReturn("Репозиторий не клонирован");
        BadRequestException ex = assertThrows(
                BadRequestException.class,
                spyService::getBranches
        );

        String message = messageHelper.getMessage(ex);
        assertEquals("Репозиторий не клонирован", message);
    }
}
