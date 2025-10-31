package pro.axenix_innovation.axenapi.web.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = pro.axenix_innovation.axenapi.web.Main.class)
class GitRepositoryTest {
    
    @Autowired
    private GitRepository gitRepository;

    private GitRepo createRepo(String url, String token, GitRepoType type, boolean enabled) {
        GitRepo repo = new GitRepo();
        repo.setUrl(url);
        repo.setToken(token);
        repo.setType(type);
        repo.setEnabled(enabled);
        return gitRepository.save(repo);
    }

    @Test
    void testFindFirstByTypeAndEnabled() {
        // given
        createRepo("url1", "token1", GitRepoType.DOCUMENTATION, false);
        GitRepo active = createRepo("url2", "token2", GitRepoType.DOCUMENTATION, true);

        // when
        GitRepo result = gitRepository.findFirstByTypeAndEnabled(GitRepoType.DOCUMENTATION, true);
        assertNotNull(result);

        // then
        assertThat(result)
            .isEqualToComparingFieldByFieldRecursively(active);
    }

    @Test
    void testFindAll() {
        // given
        var expectedList = List.of(
            createRepo("url1", "token1", GitRepoType.CODE, true),
            createRepo("url2", "token2", GitRepoType.DOCUMENTATION, false)
        );

        // when
        List<GitRepo> all = gitRepository.findAll();

        // then
        assertThat(all)
            .usingRecursiveFieldByFieldElementComparator()
            .containsExactlyInAnyOrderElementsOf(expectedList);
    }

    @Test
    void testDeleteById() {
        // given
        GitRepo repo = createRepo("url1", "token1", GitRepoType.CODE, true);

        // when
        gitRepository.deleteById(repo.getId());

        // then
        var result = gitRepository.findAll();
        assertTrue(result.isEmpty());
    }

    @Test
    void testUpdateEnabled() {
        // given
        GitRepo repo = createRepo("url1", "token1", GitRepoType.CODE, false);

        // when
        int updated = gitRepository.updateEnabled(repo.getId(), true);

        // then
        repo.setEnabled(true);
        assertEquals(1, updated);

        GitRepo result = gitRepository.findById(repo.getId()).orElseThrow();
        assertThat(result)
            .isEqualToComparingFieldByFieldRecursively(repo);
    }

    @Test
    void testUpdate() {
        // given
        GitRepo repo = createRepo("url1", "token1", GitRepoType.CODE, true);
        repo.setUrl("updated-url");
        repo.setToken("updated-token");

        // when
        GitRepo updated = gitRepository.update(repo);

        // then
        assertEquals("updated-url", updated.getUrl());
        assertEquals("updated-token", updated.getToken());

        GitRepo fromDb = gitRepository.findById(repo.getId()).orElseThrow();

        assertThat(updated)
            .isEqualToComparingFieldByFieldRecursively(repo);
        assertThat(fromDb)
            .isEqualToComparingFieldByFieldRecursively(repo);
    }

    @Test
    void testDeleteAll() {
        // given
        createRepo("url1", "token1", GitRepoType.CODE, true);
        createRepo("url2", "token2", GitRepoType.DOCUMENTATION, false);

        // when
        gitRepository.deleteAll();

        // then
        List<GitRepo> all = gitRepository.findAll();
        assertTrue(all.isEmpty());
    }

    @Test
    void testFindByIdNotFound() {
        Optional<GitRepo> result = gitRepository.findById("non-existing-id");
        assertTrue(result.isEmpty());
    }
}