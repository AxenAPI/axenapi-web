package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import pro.axenix_innovation.axenapi.web.entity.SearchResultWithTotal;
import pro.axenix_innovation.axenapi.web.model.DocumentationSearchResult;
import pro.axenix_innovation.axenapi.web.repository.DocPageGraphLinkRepository;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LocalDocumentationProviderSearchTest {

    @Mock
    private LocalGitRepositoryService localGitRepositoryService;

    @Mock
    private GitRepositoryService gitRepositoryService;

    @Mock
    private IndexJsonService indexJsonService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private DocPageGraphLinkRepository linkRepository;

    private LocalDocumentationProvider localDocumentationProvider;

    private Path tempDir;

    @BeforeEach
    void setUp() throws IOException, NoSuchFieldException, IllegalAccessException {
        tempDir = Files.createTempDirectory("test-docs");
        localDocumentationProvider = new LocalDocumentationProvider(
                localGitRepositoryService,
                gitRepositoryService,
                indexJsonService,
                applicationEventPublisher,
                linkRepository
        );
        
        when(localGitRepositoryService.getRepositoryLocalPath()).thenReturn(tempDir.toString());
        
        java.lang.reflect.Field baseDirField = LocalDocumentationProvider.class.getDeclaredField("baseDir");
        baseDirField.setAccessible(true);
        baseDirField.set(localDocumentationProvider, tempDir);
    }

    @Test
    void testSearchPagesWithTotal_CaseInsensitive() throws Exception {
        Path testDir = tempDir.resolve("test-section");
        Files.createDirectory(testDir);

        Path mdFile = testDir.resolve("test-page.md");
        String mdContent = "# Тестовая страница с заголовком\n\nСодержимое страницы.";
        Files.write(mdFile, mdContent.getBytes(StandardCharsets.UTF_8));

        ObjectNode rootNode = new ObjectMapper().createObjectNode();
        rootNode.put("id", UUID.randomUUID().toString());
        ArrayNode childPages = new ObjectMapper().createArrayNode();
        
        ObjectNode childNode = new ObjectMapper().createObjectNode();
        childNode.put("id", UUID.randomUUID().toString());
        childNode.put("dir_name", "test-section");
        childNode.put("title", "Тестовая страница с заголовком");
        childNode.put("has_children", false);
        childNode.set("child_pages", new ObjectMapper().createArrayNode());
        
        childPages.add(childNode);
        rootNode.set("child_pages", childPages);

        Path indexPath = tempDir.resolve("_index.json");
        Files.write(indexPath, new ObjectMapper().writeValueAsString(rootNode).getBytes(StandardCharsets.UTF_8));

        SearchResultWithTotal result = localDocumentationProvider.searchPagesWithTotal("тест", 0, 10);

        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        DocumentationSearchResult searchResult = result.getContent().get(0);
        assertEquals("Тестовая страница с заголовком", searchResult.getTitle());
        assertTrue(searchResult.getPagePath().endsWith(".md"));
    }

    @Test
    void testSearchPagesWithTotal_TitleExtractionFromMdFile() throws Exception {
        Path testDir = tempDir.resolve("another-section");
        Files.createDirectory(testDir);

        Path mdFile = testDir.resolve("another-section.md");
        String mdContent = "# Заголовок из файла\n\nСодержимое страницы.";
        Files.write(mdFile, mdContent.getBytes(StandardCharsets.UTF_8));

        ObjectNode rootNode = new ObjectMapper().createObjectNode();
        rootNode.put("id", UUID.randomUUID().toString());
        ArrayNode childPages = new ObjectMapper().createArrayNode();
        
        ObjectNode childNode = new ObjectMapper().createObjectNode();
        childNode.put("id", UUID.randomUUID().toString());
        childNode.put("dir_name", "another-section");
        childNode.put("title", "another-section"); // заголовок совпадает с именем директории
        childNode.put("has_children", false);
        childNode.set("child_pages", new ObjectMapper().createArrayNode());
        
        childPages.add(childNode);
        rootNode.set("child_pages", childPages);

        Path indexPath = tempDir.resolve("_index.json");
        Files.write(indexPath, new ObjectMapper().writeValueAsString(rootNode).getBytes(StandardCharsets.UTF_8));

        SearchResultWithTotal result = localDocumentationProvider.searchPagesWithTotal("Заголовок", 0, 10);

        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        DocumentationSearchResult searchResult = result.getContent().get(0);
        assertEquals("Заголовок из файла", searchResult.getTitle()); // должен быть извлечен из MD файла
        assertTrue(searchResult.getPagePath().endsWith(".md"));
    }

    @Test
    void testSearchPagesWithTotal_PathContainsMdExtension() throws Exception {
        Path testDir = tempDir.resolve("path-test");
        Files.createDirectory(testDir);

        Path mdFile = testDir.resolve("path-test.md");
        String mdContent = "# Путь с расширением\n\nСодержимое страницы.";
        Files.write(mdFile, mdContent.getBytes(StandardCharsets.UTF_8));

        ObjectNode rootNode = new ObjectMapper().createObjectNode();
        rootNode.put("id", UUID.randomUUID().toString());
        ArrayNode childPages = new ObjectMapper().createArrayNode();
        
        ObjectNode childNode = new ObjectMapper().createObjectNode();
        childNode.put("id", UUID.randomUUID().toString());
        childNode.put("dir_name", "path-test");
        childNode.put("title", "Путь с расширением");
        childNode.put("has_children", false);
        childNode.set("child_pages", new ObjectMapper().createArrayNode());
        
        childPages.add(childNode);
        rootNode.set("child_pages", childPages);

        Path indexPath = tempDir.resolve("_index.json");
        Files.write(indexPath, new ObjectMapper().writeValueAsString(rootNode).getBytes(StandardCharsets.UTF_8));

        SearchResultWithTotal result = localDocumentationProvider.searchPagesWithTotal("расширением", 0, 10);

        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        DocumentationSearchResult searchResult = result.getContent().get(0);
        assertTrue(searchResult.getPagePath().endsWith(".md"), "Путь должен содержать расширение .md");
    }

    @Test
    void testSearchPagesWithTotal_NoResults() throws Exception {
        ObjectNode rootNode = new ObjectMapper().createObjectNode();
        rootNode.put("id", UUID.randomUUID().toString());
        rootNode.set("child_pages", new ObjectMapper().createArrayNode());

        Path indexPath = tempDir.resolve("_index.json");
        Files.write(indexPath, new ObjectMapper().writeValueAsString(rootNode).getBytes(StandardCharsets.UTF_8));

        SearchResultWithTotal result = localDocumentationProvider.searchPagesWithTotal("несуществующий", 0, 10);

        assertNotNull(result);
        assertEquals(0, result.getContent().size());
        assertEquals(0, result.getTotalElements());
    }

}