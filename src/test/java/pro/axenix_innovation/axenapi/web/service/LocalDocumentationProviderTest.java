package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.InvalidRequestException;
import pro.axenix_innovation.axenapi.web.exception.PageConflictException;
import pro.axenix_innovation.axenapi.web.exception.PageNotFoundException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.repository.DocPageGraphLinkRepository;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

public class LocalDocumentationProviderTest {

    @TempDir
    Path tempDir;

    private LocalGitRepositoryService localGitRepositoryService;
    private GitRepositoryService gitRepositoryService;
    private LocalDocumentationProvider service;
    private IndexJsonService indexJsonService;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setup() throws Exception {
        indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        localGitRepositoryService = mock(LocalGitRepositoryService.class);
        gitRepositoryService = mock(GitRepositoryService.class);

        GitRepo repo = new GitRepo();
        repo.setId(UUID.randomUUID().toString());
        repo.setEnabled(true);
        repo.setLocalPath(tempDir.toString());
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
        when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);
        when(localGitRepositoryService.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        service = new LocalDocumentationProvider(
                localGitRepositoryService,
                gitRepositoryService,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );

        ObjectNode rootIndex = indexJsonService.newIndex(UUID.randomUUID().toString(), "root");
        indexJsonService.write(tempDir, rootIndex);
    }

    @Test
    void createPage_success_markdown() throws Exception {
        String target = "documentation/article/section1";
        String pageName = "My Page";

        Path targetDir = tempDir.resolve(target);
        Files.createDirectories(targetDir);

        String section1Id = UUID.randomUUID().toString();
        String articleId = UUID.randomUUID().toString();
        String docId = UUID.randomUUID().toString();

        String rootIndexJson = String.format(
                "{\n" +
                        "  \"child_pages\": [\n" +
                        "    {\n" +
                        "      \"id\": \"%s\",\n" +
                        "      \"title\": \"documentation\",\n" +
                        "      \"dir_name\": \"documentation\",\n" +
                        "      \"child_pages\": [\n" +
                        "        {\n" +
                        "          \"id\": \"%s\",\n" +
                        "          \"title\": \"article\",\n" +
                        "          \"dir_name\": \"article\",\n" +
                        "          \"child_pages\": [\n" +
                        "            {\n" +
                        "              \"id\": \"%s\",\n" +
                        "              \"title\": \"section1\",\n" +
                        "              \"dir_name\": \"section1\",\n" +
                        "              \"child_pages\": []\n" +
                        "            }\n" +
                        "          ]\n" +
                        "        }\n" +
                        "      ]\n" +
                        "    }\n" +
                        "  ]\n" +
                        "}",
                docId, articleId, section1Id
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndexJson);

        Files.createDirectories(tempDir.resolve(".git"));
        ReflectionTestUtils.setField(service, "baseDir", tempDir);

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory(target);
        req.setPageName(pageName);
        req.setKind(DocumentPageKind.MARKDOWN);

        CreateDocumentPageResponse resp = service.createPage(req);

        assertNotNull(resp);
        assertNotNull(resp.getRelativePath());
        assertTrue(resp.getRelativePath().endsWith("/" + pageName + "/" + pageName + ".md"));

        Path createdFile = tempDir.resolve(resp.getRelativePath());
        assertTrue(Files.exists(createdFile));

        String content = Files.readString(createdFile);
        assertTrue(content.startsWith("# " + pageName));

        Path pageDir = createdFile.getParent();


        Path rootIndexFile = tempDir.resolve("_index.json");
        assertTrue(Files.exists(rootIndexFile));
        JsonNode rootIdx = mapper.readTree(rootIndexFile.toFile());

        JsonNode documentationNode = null;
        if (rootIdx.has("child_pages") && rootIdx.get("child_pages").isArray()) {
            for (JsonNode child : rootIdx.get("child_pages")) {
                if (child.has("dir_name") && "documentation".equals(child.get("dir_name").asText())) {
                    documentationNode = child;
                    break;
                }
            }
        }

        JsonNode articleNode = null;
        if (documentationNode != null && documentationNode.has("child_pages") && documentationNode.get("child_pages").isArray()) {
            for (JsonNode child : documentationNode.get("child_pages")) {
                if (child.has("dir_name") && "article".equals(child.get("dir_name").asText())) {
                    articleNode = child;
                    break;
                }
            }
        }

        JsonNode section1Node = null;
        if (articleNode != null && articleNode.has("child_pages") && articleNode.get("child_pages").isArray()) {
            for (JsonNode child : articleNode.get("child_pages")) {
                if (child.has("dir_name") && "section1".equals(child.get("dir_name").asText())) {
                    section1Node = child;
                    break;
                }
            }
        }

        assertNotNull(section1Node, "Узел section1 не найден в корневом _index.json");
        assertTrue(section1Node.has("child_pages") && section1Node.get("child_pages").isArray());

        boolean found = false;
        for (JsonNode child : section1Node.get("child_pages")) {
            if (child.has("title") && pageName.equals(child.get("title").asText())) {
                found = true;
                assertTrue(child.has("id"));
                assertTrue(child.has("has_children"));
                assertFalse(child.get("has_children").asBoolean());
                break;
            }
        }
        assertTrue(found, "Родительский индекс (section1) должен содержать запись о новой странице");
    }


    @Test
    void createPage_success_puml_and_yaml_extensions() throws Exception {
        Files.createDirectories(tempDir.resolve(".git"));
        ReflectionTestUtils.setField(service, "baseDir", tempDir);

        String baseTarget = "documentation/diagrams";
        Path targetDir = tempDir.resolve(baseTarget);
        Files.createDirectories(targetDir);

        String diagramsId = UUID.randomUUID().toString();
        String docId = UUID.randomUUID().toString();

        String rootIndexJson = String.format(
                "{\n" +
                        "  \"child_pages\": [\n" +
                        "    {\n" +
                        "      \"id\": \"%s\",\n" +
                        "      \"title\": \"documentation\",\n" +
                        "      \"dir_name\": \"documentation\",\n" +
                        "      \"child_pages\": [\n" +
                        "        {\n" +
                        "          \"id\": \"%s\",\n" +
                        "          \"title\": \"diagrams\",\n" +
                        "          \"dir_name\": \"diagrams\",\n" +
                        "          \"child_pages\": []\n" +
                        "        }\n" +
                        "      ]\n" +
                        "    }\n" +
                        "  ]\n" +
                        "}",
                docId, diagramsId
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndexJson);

        // PlantUML
        CreateDocumentPageRequest req1 = new CreateDocumentPageRequest();
        req1.setTargetDirectory(baseTarget);
        req1.setPageName("Diagram1");
        req1.setKind(DocumentPageKind.PLANTUML);
        CreateDocumentPageResponse r1 = service.createPage(req1);
        assertTrue(r1.getRelativePath().endsWith("/Diagram1/Diagram1.puml"));

        // OpenAPI
        CreateDocumentPageRequest req2 = new CreateDocumentPageRequest();
        req2.setTargetDirectory(baseTarget);
        req2.setPageName("Spec1");
        req2.setKind(DocumentPageKind.OPENAPI);
        CreateDocumentPageResponse r2 = service.createPage(req2);
        assertTrue(r2.getRelativePath().endsWith("/Spec1/Spec1.yaml"));
    }

    @Test
    void createPage_conflict_when_dir_exists() throws Exception {
        String target = "documentation/section";
        Path targetDir = tempDir.resolve(target).resolve("qqq");
        Files.createDirectories(targetDir);

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory(target);
        req.setPageName("qqq");
        req.setKind(DocumentPageKind.MARKDOWN);

        assertThrows(PageConflictException.class, () -> service.createPage(req));
    }

    @Test
    void createPage_invalid_path_rejected() {
        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("../bad");
        req.setPageName("qqq");
        req.setKind(DocumentPageKind.MARKDOWN);

        assertThrows(InvalidRequestException.class, () -> service.createPage(req));
    }

    @Test
    void createPage_repo_not_found() throws Exception {
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(null);

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("documentation/a");
        req.setPageName("b");
        req.setKind(DocumentPageKind.MARKDOWN);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.createPage(req));
        assertEquals("axenapi.resp.error.repository.not_found", ex.getAppCodeMessageKey().getMessageKey());
    }

    @Test
    void createPage_repo_not_enabled() throws Exception {
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(
                GitRepo.builder()
                        .id(UUID.randomUUID().toString())
                        .url("https://example.com/group/repo.git")
                        .enabled(false)
                        .type(GitRepoType.DOCUMENTATION)
                        .build()
        );

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("documentation/a");
        req.setPageName("b");
        req.setKind(DocumentPageKind.MARKDOWN);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.createPage(req));
        assertEquals("axenapi.resp.error.repository.not_enabled", ex.getAppCodeMessageKey().getMessageKey());
    }

    @Test
    void createPage_repo_not_cloned() throws Exception {
        when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);
        doThrow(new IOException("Failed to clone repository")).when(localGitRepositoryService).recloneRepository();

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("documentation/a");
        req.setPageName("b");
        req.setKind(DocumentPageKind.MARKDOWN);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.createPage(req));
        assertEquals("axenapi.resp.error.repository.not_cloned", ex.getAppCodeMessageKey().getMessageKey());
    }

    @Test
    void createPage_converts_parent_file_into_section() throws Exception {
        // === 1. Настройка моков ===
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        // === 2. IndexJsonService с baseDir ===
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        // === 3. Создание сервиса ===
        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );
        String articleId = UUID.randomUUID().toString();
        String docId = UUID.randomUUID().toString();
        String rootIndexJson = String.format(
                "{\n" +
                        "  \"child_pages\": [\n" +
                        "    {\n" +
                        "      \"id\": \"%s\",\n" +
                        "      \"title\": \"documentation\",\n" +
                        "      \"dir_name\": \"documentation\",\n" +
                        "      \"child_pages\": [\n" +
                        "        {\n" +
                        "          \"id\": \"%s\",\n" +
                        "          \"title\": \"article\",\n" +
                        "          \"dir_name\": \"article\",\n" +
                        "          \"child_pages\": []\n" +
                        "        }\n" +
                        "      ]\n" +
                        "    }\n" +
                        "  ]\n" +
                        "}",
                docId, articleId
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndexJson);

        Path grandParent = tempDir.resolve("documentation/article");
        Files.createDirectories(grandParent);
        Path parentFile = grandParent.resolve("Parent.md");
        Files.writeString(parentFile, "# Parent\n\ncontent\n");

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("documentation/article/Parent");
        req.setPageName("NewChild");
        req.setKind(DocumentPageKind.MARKDOWN);

        CreateDocumentPageResponse resp = service.createPage(req);

        Path responsePath = Paths.get(resp.getRelativePath());
        assertTrue(responsePath.getNameCount() >= 3, "Path should have at least 3 parts");
        assertEquals("NewChild", responsePath.getName(responsePath.getNameCount() - 2).toString());
        assertEquals("NewChild.md", responsePath.getName(responsePath.getNameCount() - 1).toString());

        Path createdFile = tempDir.resolve(resp.getRelativePath());
        assertTrue(Files.exists(createdFile));
        assertTrue(createdFile.getFileName().toString().equals("NewChild.md"));
        assertTrue(createdFile.getParent().getFileName().toString().equals("NewChild"));
        String updatedRootJson = Files.readString(tempDir.resolve("_index.json"));
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(updatedRootJson);

        JsonNode documentation = null;
        for (JsonNode child : root.get("child_pages")) {
            if ("documentation".equals(child.get("dir_name").asText())) {
                documentation = child;
                break;
            }
        }
        assertNotNull(documentation);

        JsonNode article = null;
        for (JsonNode child : documentation.get("child_pages")) {
            if ("article".equals(child.get("dir_name").asText())) {
                article = child;
                break;
            }
        }
        assertNotNull(article);

        boolean foundParent = false;
        for (JsonNode child : article.get("child_pages")) {
            if ("Parent".equals(child.get("title").asText())) {
                foundParent = true;
                break;
            }
        }
        assertTrue(foundParent, "Узел 'article' должен содержать 'Parent'");
    }

    @Test
    void renamePage_success(@TempDir Path tempDir) throws IOException {
        // === 1. Настройка моков ===
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        // === 2. IndexJsonService с baseDir ===
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        // === 3. Создание сервиса ===
        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );

        String oldName = "oldPage";
        String newName = "newPage";
        String pageId = UUID.randomUUID().toString();

        Path oldPageDir = tempDir.resolve(oldName);
        Path oldMdFile = oldPageDir.resolve(oldName + ".md");
        Files.createDirectories(oldPageDir);
        Files.createFile(oldMdFile);

        String rootIndexJson = String.format(
                "{\"child_pages\":[" +
                        "{\"id\":\"%s\",\"title\":\"%s\",\"dir_name\":\"%s\"}" +
                        "]}", pageId, oldName, oldName
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndexJson, StandardOpenOption.CREATE);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        RenameDocumentPageResponse response = service.renamePage(request);

        // При новой логике директория не переименовывается
        assertThat(response.getRelativePath()).isEqualTo(oldName); // Относительный путь не меняется
        assertThat(Files.exists(oldPageDir)).isTrue(); // Директория остается с прежним именем

        // Файл также не переименовывается
        Path expectedMdFile = oldPageDir.resolve(oldName + ".md");
        assertThat(Files.exists(expectedMdFile)).isTrue();

        String updatedRoot = Files.readString(tempDir.resolve("_index.json"));
        assertThat(updatedRoot).contains("\"title\":\"" + newName + "\""); // Заголовок обновляется
        assertThat(updatedRoot).contains("\"dir_name\":\"" + oldName + "\""); // Имя директории не меняется
        assertThat(updatedRoot).contains("\"id\":\"" + pageId + "\"");
    }

    @Test
    void renamePage_throwsPageNotFound_whenPageDirDoesNotExist(@TempDir Path tempDir) {

        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.randomUUID());
        pageRef.setRelativePath("nonExistent");

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, "newName");

        assertThatThrownBy(() -> service.renamePage(request))
                .isInstanceOf(pro.axenix_innovation.axenapi.web.exception.PageNotFoundException.class);
    }

    @Test
    void renamePage_throwsConflict_whenTargetDirExists(@TempDir Path tempDir) throws IOException {
        // === 1. Настройка моков ===
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        // === 2. IndexJsonService с baseDir ===
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        // === 3. Создание сервиса ===
        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );
        ObjectMapper objectMapper = new ObjectMapper();
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", objectMapper);

        String oldName = "page1";
        String newName = "page2";
        String pageId = UUID.randomUUID().toString();

        Files.createDirectories(tempDir.resolve(oldName));
        Files.createDirectories(tempDir.resolve(newName));

        // Создаем родительский _index.json с информацией о дочерней странице
        String rootIndexJson = String.format(
                "{\"child_pages\":[" +
                        "{\"id\":\"%s\",\"title\":\"%s\",\"dir_name\":\"%s\"}" +
                        "]}", pageId, oldName, oldName
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndexJson, StandardOpenOption.CREATE);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        // При новой логике переименование проходит успешно, так как директория не переименовывается
        RenameDocumentPageResponse response = service.renamePage(request);

        // Проверяем, что заголовок обновился, но директория осталась с прежним именем
        assertThat(response.getRelativePath()).isEqualTo(oldName);
        assertThat(Files.exists(tempDir.resolve(oldName))).isTrue();
        assertThat(Files.exists(tempDir.resolve(newName))).isTrue(); // Целевая директория остается как была
    }

    @Test
    void renamePage_throwsPageNotFound_whenIndexJsonMissing(@TempDir Path tempDir) throws IOException {
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());

        String oldName = "page";
        String newName = "newPage";
        String pageId = UUID.randomUUID().toString();

        Path oldPageDir = tempDir.resolve(oldName);
        Files.createDirectories(oldPageDir);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        assertThatThrownBy(() -> service.renamePage(request))
                .isInstanceOf(pro.axenix_innovation.axenapi.web.exception.PageNotFoundException.class);
    }

    @Test
    void renamePage_throwsPageNotFound_whenIdMismatch(@TempDir Path tempDir) throws IOException {
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());

        String oldName = "page";
        String newName = "newPage";
        String actualId = UUID.randomUUID().toString();
        String requestedId = UUID.randomUUID().toString();

        Path oldPageDir = tempDir.resolve(oldName);
        Path indexPath = oldPageDir.resolve("_index.json");
        Files.createDirectories(oldPageDir);
        Files.writeString(indexPath, String.format("{\"id\":\"%s\"}", actualId));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(requestedId));
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        assertThatThrownBy(() -> service.renamePage(request))
                .isInstanceOf(pro.axenix_innovation.axenapi.web.exception.PageNotFoundException.class);
    }

    @Test
    void renamePage_throwsInvalidRequest_whenNewNameContainsPathTraversal(@TempDir Path tempDir) throws IOException {
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());

        String oldName = "page";
        String newName = "../hacked";

        Path oldPageDir = tempDir.resolve(oldName);
        Path indexPath = oldPageDir.resolve("_index.json");
        Files.createDirectories(oldPageDir);
        String pageId = UUID.randomUUID().toString();
        Files.writeString(indexPath, String.format("{\"id\":\"%s\"}", pageId));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        assertThatThrownBy(() -> service.renamePage(request))
                .isInstanceOf(pro.axenix_innovation.axenapi.web.exception.InvalidRequestException.class);
    }

    @Test
    void renamePage_worksWhenMdFileDoesNotExist(@TempDir Path tempDir) throws IOException {
        // === 1. Настройка моков ===
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        // === 2. IndexJsonService с baseDir ===
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        // === 3. Создание сервиса ===
        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());

        String oldName = "page";
        String newName = "renamed";
        String pageId = UUID.randomUUID().toString();

        Path oldPageDir = tempDir.resolve(oldName);
        Files.createDirectories(oldPageDir);

        String rootIndexJson = String.format(
                "{\"child_pages\":[{\"id\":\"%s\",\"title\":\"%s\",\"dir_name\":\"%s\"}]}",
                pageId, oldName, oldName
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndexJson, StandardOpenOption.CREATE);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);
        RenameDocumentPageResponse response = service.renamePage(request);

        // При новой логике директория не переименовывается
        assertThat(response.getRelativePath()).isEqualTo(oldName); // Относительный путь не меняется
        assertThat(Files.exists(tempDir.resolve(oldName))).isTrue(); // Старая директория остается
        assertThat(Files.exists(tempDir.resolve(newName))).isFalse(); // Новая директория не создается
        assertThat(Files.exists(tempDir.resolve(oldName + ".md"))).isFalse(); // .md не создавался

        String updatedRoot = Files.readString(tempDir.resolve("_index.json"));
        assertThat(updatedRoot).contains("\"title\":\"" + newName + "\""); // Заголовок обновляется
        assertThat(updatedRoot).contains("\"dir_name\":\"" + oldName + "\""); // Имя директории не меняется
        assertThat(updatedRoot).contains("\"id\":\"" + pageId + "\"");
    }

    @Test
    void renamePage_throwsInvalidRequest_whenRenamingBaseDirItself(@TempDir Path tempDir) {

        ReflectionTestUtils.setField(service, "baseDir", tempDir);

        Path indexPath = tempDir.resolve("_index.json");
        String pageId = UUID.randomUUID().toString();
        try {
            Files.writeString(indexPath, String.format("{\"id\":\"%s\"}", pageId));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath("");

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, "newRoot");

        assertThatThrownBy(() -> service.renamePage(request))
                .isInstanceOf(pro.axenix_innovation.axenapi.web.exception.InvalidRequestException.class);
    }

    @Test
    void movePage_success(@TempDir Path tempDir) throws IOException {
        // === 1. Настройка моков ===
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        // === 2. IndexJsonService с baseDir ===
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        // === 3. Создание сервиса ===
        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );

        // === 4. Подготовка данных ===
        String sourceName = "sourcePage";
        String targetParent = "targetDir";
        String pageId = UUID.randomUUID().toString();
        String targetId = UUID.randomUUID().toString();

        String rootIndexJson = String.format(
                "{\"child_pages\":[" +
                        "{\"id\":\"%s\",\"title\":\"%s\",\"dir_name\":\"%s\",\"child_pages\":[]}," +
                        "{\"id\":\"%s\",\"title\":\"%s\",\"dir_name\":\"%s\",\"child_pages\":[]}" +
                        "]}",
                pageId, sourceName, sourceName,
                targetId, targetParent, targetParent
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndexJson);

        Path sourceDir = tempDir.resolve(sourceName);
        Files.createDirectories(sourceDir);
        Path sourceMd = sourceDir.resolve(sourceName + ".md");
        Files.writeString(sourceMd, "# Source Page");

        Path targetParentDir = tempDir.resolve(targetParent);
        Files.createDirectories(targetParentDir);

        // === 5. Выполнение операции ===
        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setRelativePath(sourceName);

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory(targetParent);

        MoveDocumentPageResponse response = service.movePage(request);

        // === 6. Проверки ===
        assertThat(response.getRelativePath()).isEqualTo(targetParent + "/" + sourceName);
        assertThat(Files.exists(tempDir.resolve(targetParent).resolve(sourceName))).isTrue();
        assertThat(Files.exists(sourceDir)).isFalse();
        assertThat(Files.exists(tempDir.resolve(targetParent).resolve(sourceName).resolve(sourceName + ".md"))).isTrue();
        assertThat(Files.exists(sourceMd)).isFalse();

        // === 7. Проверка обновления _index.json ===
        String updatedJson = Files.readString(tempDir.resolve("_index.json"));
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(updatedJson);

        // Источник должен исчезнуть из корня
        boolean sourceInRoot = false;
        for (JsonNode child : root.get("child_pages")) {
            if ("sourcePage".equals(child.get("dir_name").asText())) {
                sourceInRoot = true;
                break;
            }
        }
        assertThat(sourceInRoot).isFalse();

        // Целевой каталог должен содержать страницу
        JsonNode targetNode = null;
        for (JsonNode child : root.get("child_pages")) {
            if ("targetDir".equals(child.get("dir_name").asText())) {
                targetNode = child;
                break;
            }
        }
        assertThat(targetNode).isNotNull();
        assertThat(targetNode.get("child_pages").isArray()).isTrue();

        boolean pageInTarget = false;
        for (JsonNode child : targetNode.get("child_pages")) {
            if (pageId.equals(child.get("id").asText())) {
                pageInTarget = true;
                break;
            }
        }
        assertThat(pageInTarget).isTrue();
    }

    @Test
    void movePage_throwsPageNotFound_whenSourcePageDoesNotExist(@TempDir Path tempDir) throws IOException {
        LocalDocumentationProvider service = createServiceWithTempDir(tempDir);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.randomUUID());
        pageRef.setRelativePath("nonExistent");

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory("target");

        assertThatThrownBy(() -> service.movePage(request))
                .isInstanceOf(PageNotFoundException.class);
    }

    @Test
    void movePage_throwsPageNotFound_whenTargetParentDoesNotExist(@TempDir Path tempDir) throws IOException {
        LocalDocumentationProvider service = createServiceWithTempDir(tempDir);

        String sourceName = "source";
        String pageId = UUID.randomUUID().toString();

        Path sourceDir = tempDir.resolve(sourceName);
        Files.createDirectories(sourceDir);
        Files.writeString(sourceDir.resolve("_index.json"), String.format("{\"id\":\"%s\"}", pageId));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(sourceName);

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory("nonExistentParent");

        assertThatThrownBy(() -> service.movePage(request))
                .isInstanceOf(PageNotFoundException.class);
    }

    @Test
    void movePage_throwsConflict_whenTargetPageAlreadyExists(@TempDir Path tempDir) throws IOException {
        Files.createDirectories(tempDir.resolve(".git"));
        LocalDocumentationProvider service = createServiceWithTempDir(tempDir);

        String sourceName = "page";
        String targetParent = "target";
        String pageId = UUID.randomUUID().toString();

        Path sourceDir = tempDir.resolve(sourceName);
        Files.createDirectories(sourceDir);
        Files.writeString(sourceDir.resolve("_index.json"), String.format("{\"id\":\"%s\"}", pageId));

        Path targetParentDir = tempDir.resolve(targetParent);
        Files.createDirectories(targetParentDir);
        Files.writeString(targetParentDir.resolve("_index.json"), "{\"child_pages\":[]}");

        Path conflictDir = targetParentDir.resolve(sourceName);
        Files.createDirectories(conflictDir);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(sourceName);

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory(targetParent);

        assertThatThrownBy(() -> service.movePage(request))
                .isInstanceOf(PageConflictException.class);
    }

    @Test
    void movePage_throwsInvalidRequest_whenDestinationContainsPathTraversal(@TempDir Path tempDir) throws IOException {
        LocalDocumentationProvider service = createServiceWithTempDir(tempDir);

        String sourceName = "page";
        String pageId = UUID.randomUUID().toString();

        Path sourceDir = tempDir.resolve(sourceName);
        Files.createDirectories(sourceDir);
        Files.writeString(sourceDir.resolve("_index.json"), String.format("{\"id\":\"%s\"}", pageId));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(sourceName);

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory("../hacked");

        assertThatThrownBy(() -> service.movePage(request))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void movePage_worksWhenMdFileDoesNotExist(@TempDir Path tempDir) throws IOException {
        // === 1. Настройка моков ===
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        // === 2. IndexJsonService с baseDir ===
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        // === 3. Создание сервиса ===
        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );

        String sourceName = "page";
        String targetParent = "target";
        String pageId = UUID.randomUUID().toString();
        String targetId = UUID.randomUUID().toString();

        String rootIndex = String.format(
                "{\"child_pages\":[" +
                        "{\"id\":\"%s\",\"title\":\"%s\",\"dir_name\":\"%s\",\"child_pages\":[]}," +
                        "{\"id\":\"%s\",\"title\":\"%s\",\"dir_name\":\"%s\",\"child_pages\":[]}" +
                        "]}",
                pageId, sourceName, sourceName,
                targetId, targetParent, targetParent
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndex);

        Files.createDirectories(tempDir.resolve(sourceName));
        Files.createDirectories(tempDir.resolve(targetParent));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setRelativePath(sourceName);

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory(targetParent);

        MoveDocumentPageResponse response = service.movePage(request);

        assertThat(response.getRelativePath()).isEqualTo(targetParent + "/" + sourceName);
        assertThat(Files.exists(tempDir.resolve(targetParent).resolve(sourceName + ".md"))).isFalse();

        String updatedJson = Files.readString(tempDir.resolve("_index.json"));
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(updatedJson);

        boolean pageInRoot = false;
        for (JsonNode child : root.get("child_pages")) {
            if (child.has("dir_name") && "page".equals(child.get("dir_name").asText())) {
                pageInRoot = true;
                break;
            }
        }
        assertThat(pageInRoot).isFalse();

        JsonNode targetNode = null;
        for (JsonNode child : root.get("child_pages")) {
            if ("target".equals(child.get("dir_name").asText())) {
                targetNode = child;
                break;
            }
        }
        assertThat(targetNode).isNotNull();
        assertThat(targetNode.has("child_pages")).isTrue();

        boolean pageInTarget = false;
        for (JsonNode child : targetNode.get("child_pages")) {
            if (child.has("id") && pageId.equals(child.get("id").asText())) {
                pageInTarget = true;
                break;
            }
        }
        assertThat(pageInTarget).isTrue();
    }

    @Test
    void deletePage_success(@TempDir Path tempDir) throws IOException {
// === 1. Настройка моков ===
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        // === 2. IndexJsonService с baseDir ===
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        // === 3. Создание сервиса ===
        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );
        String pageName = "pageToDelete";
        String pageId = UUID.randomUUID().toString();

        Path pageDir = tempDir.resolve(pageName);
        Path mdFile = pageDir.resolve(pageName + ".md");
        Files.createDirectories(pageDir);
        Files.createFile(mdFile);


        String rootIndexJson = String.format(
                "{\"child_pages\":[{\"id\":\"%s\",\"title\":\"%s\",\"dir_name\":\"%s\"}]}",
                pageId, pageName, pageName
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndexJson, StandardOpenOption.CREATE);

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath(pageName);

        DeleteDocumentPageResponse response = service.deletePage(request);

        assertThat(Files.exists(pageDir)).isFalse();
        assertThat(Files.exists(mdFile)).isFalse();

        String parentJson = Files.readString(tempDir.resolve("_index.json"));
        assertThat(parentJson).doesNotContain(pageId);
        assertThat(response.getParentHasChildren()).isFalse();
    }

    @Test
    void deletePage_throwsPageNotFound_whenPageDoesNotExist(@TempDir Path tempDir) throws IOException {
        LocalDocumentationProvider service = createServiceWithTempDir(tempDir);

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath("nonExistent");

        assertThatThrownBy(() -> service.deletePage(request))
                .isInstanceOf(PageNotFoundException.class);
    }

    @Test
    void deletePage_worksWhenMdFileDoesNotExist(@TempDir Path tempDir) throws IOException {
        // === 1. Настройка моков ===
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        // === 2. IndexJsonService с baseDir ===
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        // === 3. Создание сервиса ===
        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );
        String pageName = "page";
        String pageId = UUID.randomUUID().toString();

        Path pageDir = tempDir.resolve(pageName);
        Files.createDirectories(pageDir);
        Files.writeString(pageDir.resolve("_index.json"), String.format("{\"id\":\"%s\"}", pageId));

        Files.writeString(tempDir.resolve("_index.json"), String.format(
                "{\"child_pages\":[{\"id\":\"%s\",\"dir_name\":\"%s\"}]}", pageId, pageName
        ));

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath(pageName);

        DeleteDocumentPageResponse response = service.deletePage(request);

        assertThat(Files.exists(pageDir)).isFalse();
        assertThat(response.getParentHasChildren()).isFalse();
    }

    @Test
    void deletePage_parentHasChildren_remainsTrue(@TempDir Path tempDir) throws IOException {
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );

        String page1 = "page1", page2 = "page2";
        String id1 = UUID.randomUUID().toString(), id2 = UUID.randomUUID().toString();

        Files.createDirectories(tempDir.resolve(page1));
        Files.writeString(tempDir.resolve(page1).resolve("_index.json"), String.format("{\"id\":\"%s\"}", id1));
        Files.createFile(tempDir.resolve(page1 + ".md"));

        Files.createDirectories(tempDir.resolve(page2));
        Files.writeString(tempDir.resolve(page2).resolve("_index.json"), String.format("{\"id\":\"%s\"}", id2));
        Files.createFile(tempDir.resolve(page2 + ".md"));

        Files.writeString(tempDir.resolve("_index.json"), String.format(
                "{\"child_pages\":[{\"id\":\"%s\",\"dir_name\":\"%s\"},{\"id\":\"%s\",\"dir_name\":\"%s\"}]}",
                id1, page1, id2, page2));

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath(page1);
        DeleteDocumentPageResponse response = service.deletePage(request);

        assertThat(response.getParentHasChildren()).isTrue();

        assertThat(Files.exists(tempDir.resolve(page2))).isTrue();
        String parentJson = Files.readString(tempDir.resolve("_index.json"));
        assertThat(parentJson).contains(id2);
        assertThat(parentJson).doesNotContain(id1);
    }

    @Test
    void deletePage_throwsInvalidRequest_whenPathContainsTraversal(@TempDir Path tempDir) throws IOException {
        LocalDocumentationProvider service = createServiceWithTempDir(tempDir);

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath("../hacked");

        assertThatThrownBy(() -> service.deletePage(request))
                .isInstanceOf(InvalidRequestException.class);
    }

    private LocalDocumentationProvider createServiceWithTempDir(Path tempDir) {
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );

        return service;
    }

    @Test
    void renamePage_acceptsPathWithLeadingSlash(@TempDir Path tempDir) throws IOException {
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        // === 2. IndexJsonService с baseDir ===
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        // === 3. Создание сервиса ===
        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );
        IndexJsonService mockIndexService = mock(IndexJsonService.class);
        ReflectionTestUtils.setField(service, "indexJsonService", mockIndexService);
        ReflectionTestUtils.setField(service, "baseDir", tempDir);

        String oldName = "oldPage";
        String newName = "newPage";
        String pageId = UUID.randomUUID().toString();

        Path oldPageDir = tempDir.resolve(oldName);
        Path oldMdFile = oldPageDir.resolve(oldName + ".md");
        Files.createDirectories(oldPageDir);
        Files.createFile(oldMdFile);

        ObjectNode rootNode = JsonNodeFactory.instance.objectNode();
        ArrayNode children = rootNode.putArray("child_pages");
        ObjectNode pageNode = children.addObject();
        pageNode.put("id", pageId);
        pageNode.put("title", oldName);
        pageNode.put("dir_name", oldName);

        when(mockIndexService.read(eq(tempDir))).thenReturn(rootNode);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setRelativePath("/" + oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        RenameDocumentPageResponse response = service.renamePage(request);

        // При новой логике директория не переименовывается
        assertThat(response.getRelativePath()).isEqualTo(oldName); // Относительный путь не меняется
        assertThat(Files.exists(oldPageDir)).isTrue(); // Директория остается с прежним именем

        // Файл также не переименовывается
        Path expectedMdFile = oldPageDir.resolve(oldName + ".md");
        assertThat(Files.exists(expectedMdFile)).isTrue();

        ArgumentCaptor<ObjectNode> captor = ArgumentCaptor.forClass(ObjectNode.class);
        verify(mockIndexService).write(eq(tempDir), captor.capture());

        ObjectNode updatedRoot = captor.getValue();
        JsonNode updatedPage = updatedRoot.get("child_pages").get(0);
        assertThat(updatedPage.get("title").asText()).isEqualTo(newName); // Заголовок обновляется
        assertThat(updatedPage.get("dir_name").asText()).isEqualTo(oldName); // Имя директории не меняется
        assertThat(updatedPage.get("id").asText()).isEqualTo(pageId);
    }

    @Test
    void renamePage_createsDirectoryWithNameAsIsEvenIfEndsWithMd(@TempDir Path tempDir) throws IOException {
        // === 1. Настройка моков ===
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        // === 2. IndexJsonService с baseDir ===
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        // === 3. Создание сервиса ===
        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );
        IndexJsonService mockIndexService = mock(IndexJsonService.class);
        ReflectionTestUtils.setField(service, "indexJsonService", mockIndexService);
        ReflectionTestUtils.setField(service, "baseDir", tempDir);

        String oldName = "oldPage";
        String newNameWithExtension = "newPage.md";
        String pageId = UUID.randomUUID().toString();

        Path oldPageDir = tempDir.resolve(oldName);
        Path oldMdFile = oldPageDir.resolve(oldName + ".md");
        Files.createDirectories(oldPageDir);
        Files.createFile(oldMdFile);

        ObjectNode rootNode = JsonNodeFactory.instance.objectNode();
        ArrayNode children = rootNode.putArray("child_pages");
        children.addObject()
                .put("id", pageId)
                .put("title", oldName)
                .put("dir_name", oldName);
        when(mockIndexService.read(eq(tempDir))).thenReturn(rootNode);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setRelativePath(oldName); // без ID!
        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newNameWithExtension);

        RenameDocumentPageResponse response = service.renamePage(request);

        // При новой логике директория не переименовывается
        assertThat(response.getRelativePath()).isEqualTo(oldName); // Относительный путь не меняется
        assertThat(Files.exists(oldPageDir)).isTrue(); // Директория остается с прежним именем

        // Файл также не переименовывается
        Path expectedMdFile = oldPageDir.resolve(oldName + ".md");
        assertThat(Files.exists(expectedMdFile)).isTrue();

        ArgumentCaptor<ObjectNode> captor = ArgumentCaptor.forClass(ObjectNode.class);
        verify(mockIndexService).write(eq(tempDir), captor.capture());
        ObjectNode updated = captor.getValue();
        JsonNode page = updated.get("child_pages").get(0);
        assertThat(page.get("title").asText()).isEqualTo(newNameWithExtension); // Заголовок обновляется
        assertThat(page.get("dir_name").asText()).isEqualTo(oldName); // Имя директории не меняется
    }

    @Test
    void renamePage_renamesMarkdownFileToMatchNewDirectoryName(@TempDir Path tempDir) throws IOException {
// === 1. Настройка моков ===
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        // === 2. IndexJsonService с baseDir ===
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        // === 3. Создание сервиса ===
        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );
        IndexJsonService mockIndexService = mock(IndexJsonService.class);
        ReflectionTestUtils.setField(service, "indexJsonService", mockIndexService);
        ReflectionTestUtils.setField(service, "baseDir", tempDir);

        String oldName = "old-dir-name";
        String oldTitle = "Old Title";
        String newName = "new-dir-name";
        String pageId = UUID.randomUUID().toString();

        Path oldPageDir = tempDir.resolve(oldName);
        Path oldMdFile = oldPageDir.resolve(oldTitle + ".md");
        Files.createDirectories(oldPageDir);
        Files.writeString(oldMdFile, "# " + oldTitle + "\n\nContent", StandardOpenOption.CREATE);

        ObjectNode rootNode = JsonNodeFactory.instance.objectNode();
        ArrayNode children = rootNode.putArray("child_pages");
        children.addObject()
                .put("id", pageId)
                .put("title", oldTitle)
                .put("dir_name", oldName);
        when(mockIndexService.read(eq(tempDir))).thenReturn(rootNode);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setRelativePath(oldName);
        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        RenameDocumentPageResponse response = service.renamePage(request);

        // При новой логике директория не переименовывается
        assertThat(response.getRelativePath()).isEqualTo(oldName); // Относительный путь не меняется
        assertThat(Files.exists(tempDir.resolve(oldName))).isTrue(); // Старая директория остается

        // Файл не переименовывается
        Path expectedMdFile = oldPageDir.resolve(oldTitle + ".md");
        assertThat(Files.exists(expectedMdFile)).isTrue(); // Старый файл остается
        Path newMdFile = oldPageDir.resolve(newName + ".md"); // Новый файл не создается
        assertThat(Files.exists(newMdFile)).isFalse();

        ArgumentCaptor<ObjectNode> captor = ArgumentCaptor.forClass(ObjectNode.class);
        verify(mockIndexService).write(eq(tempDir), captor.capture());
        ObjectNode updated = captor.getValue();
        JsonNode page = updated.get("child_pages").get(0);
        assertThat(page.get("title").asText()).isEqualTo(newName); // Заголовок обновляется
        assertThat(page.get("dir_name").asText()).isEqualTo(oldName); // Имя директории не меняется
    }

    @Test
    void buildLevel_ignoresDirectoriesNotListedInChildPages(@TempDir Path tempDir) throws IOException {
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        LocalDocumentationProvider service = new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );

        String childId1 = UUID.randomUUID().toString();
        String childId2 = UUID.randomUUID().toString();
        String rootIndexJson = String.format(
                "{\"id\":\"%s\",\"title\":\"Root\",\"tags\":[],\"linked_objects\":[],\"child_pages\":[" +
                        "{\"id\":\"%s\",\"title\":\"API\",\"dir_name\":\"API\",\"order\":1,\"has_children\":false}," +  // ← добавлено dir_name
                        "{\"id\":\"%s\",\"title\":\"Guides\",\"dir_name\":\"Guides\",\"order\":2,\"has_children\":false}" +
                        "]}",
                UUID.randomUUID().toString(), childId1, childId2
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndexJson);

        // Create API directory with _index.json (listed in child_pages)
        Path apiDir = tempDir.resolve("API");
        Files.createDirectories(apiDir);
        Files.writeString(apiDir.resolve("_index.json"),
                String.format("{\"id\":\"%s\",\"title\":\"API\",\"tags\":[],\"linked_objects\":[],\"child_pages\":[]}", childId1));
        Files.writeString(apiDir.resolve("API.md"), "# API\n\nContent");

        // Create Guides directory with _index.json (listed in child_pages)
        Path guidesDir = tempDir.resolve("Guides");
        Files.createDirectories(guidesDir);
        Files.writeString(guidesDir.resolve("_index.json"),
                String.format("{\"id\":\"%s\",\"title\":\"Guides\",\"tags\":[],\"linked_objects\":[],\"child_pages\":[]}", childId2));
        Files.writeString(guidesDir.resolve("Guides.md"), "# Guides\n\nContent");

        // Create .git directory WITH _index.json but NOT listed in root's child_pages (should be ignored)
        Path gitDir = tempDir.resolve(".git");
        Files.createDirectories(gitDir);
        String gitId = UUID.randomUUID().toString();
        Files.writeString(gitDir.resolve("_index.json"),
                String.format("{\"id\":\"%s\",\"title\":\".git\",\"tags\":[],\"linked_objects\":[],\"child_pages\":[]}", gitId));
        Files.writeString(gitDir.resolve("config"), "[core]\n\trepositoryformatversion = 0");

        // Create .idea directory WITH _index.json but NOT listed in root's child_pages (should be ignored)
        Path ideaDir = tempDir.resolve(".idea");
        Files.createDirectories(ideaDir);
        String ideaId = UUID.randomUUID().toString();
        Files.writeString(ideaDir.resolve("_index.json"),
                String.format("{\"id\":\"%s\",\"title\":\".idea\",\"tags\":[],\"linked_objects\":[],\"child_pages\":[]}", ideaId));
        Files.writeString(ideaDir.resolve("workspace.xml"), "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<project version=\"4\"></project>");

        // Call getTreeByPath for root (level 0)
        DocumentationTreeResponse treeResponse = service.getTreeByPath(null);

        // Verify response structure
        assertNotNull(treeResponse);
        assertNotNull(treeResponse.getLevels());
        assertEquals(1, treeResponse.getLevels().size(), "Should return 1 level for root");

        DocumentationTreeLevel level = treeResponse.getLevels().get(0);
        assertNotNull(level);
        assertNotNull(level.getPages());
        assertEquals(2, level.getPages().size(), "Only 2 pages should be returned (.git and .idea should be ignored)");

        // Verify the returned pages are API and Guides
        boolean foundAPI = false;
        boolean foundGuides = false;
        boolean foundGit = false;
        boolean foundIdea = false;

        for (DocumentationPageInfo page : level.getPages()) {
            if (page.getTitle().equals("API") && page.getId().toString().equals(childId1)) {
                foundAPI = true;
            } else if (page.getTitle().equals("Guides") && page.getId().toString().equals(childId2)) {
                foundGuides = true;
            } else if (page.getTitle().equals(".git")) {
                foundGit = true;
            } else if (page.getTitle().equals(".idea")) {
                foundIdea = true;
            }
        }

        assertTrue(foundAPI, "API should be included");
        assertTrue(foundGuides, "Guides should be included");
        assertFalse(foundGit, ".git should be ignored (not in child_pages)");
        assertFalse(foundIdea, ".idea should be ignored (not in child_pages)");

        // Verify order
        assertEquals("API", level.getPages().get(0).getTitle());
        assertEquals("Guides", level.getPages().get(1).getTitle());
    }
}
