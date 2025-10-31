package pro.axenix_innovation.axenapi.web.service.git;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import pro.axenix_innovation.axenapi.web.Main;
import pro.axenix_innovation.axenapi.web.repository.GitRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = Main.class)
public class GitRepositoryServiceIntegrationTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void gitRepositoryLoads() {
        assertThat(applicationContext).isNotNull();
        // Try to get GitRepository directly
        GitRepository gitRepository = applicationContext.getBean(GitRepository.class);
        assertThat(gitRepository).isNotNull();
    }
}