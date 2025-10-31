package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.PageNotFoundException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.repository.DocPageGraphLinkRepository;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class LocalDocumentationProviderLinksTest {

    @TempDir
    Path tempDir;

    private LocalGitRepositoryService localGitRepositoryService;
    private GitRepositoryService gitRepositoryService;
    private IndexJsonService indexJsonService;

    private DocPageGraphLinkRepository docPageGraphLinkRepository;
    private DocPageIndexService docPageIndexService;
    private ApplicationEventPublisher applicationEventPublisher;
    private LocalDocumentationProvider service;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        localGitRepositoryService = mock(LocalGitRepositoryService.class);
        gitRepositoryService = mock(GitRepositoryService.class);

        indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        docPageIndexService = mock(DocPageIndexService.class);
        applicationEventPublisher = mock(ApplicationEventPublisher.class);
        docPageGraphLinkRepository = mock(DocPageGraphLinkRepository.class);
        service = new LocalDocumentationProvider(
                localGitRepositoryService,
                gitRepositoryService,
                indexJsonService,
                applicationEventPublisher,
                docPageGraphLinkRepository
        );

        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());

        when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);
        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
    }

    @Test
    void validateLinks_countsInvalidUuidsAndFormatErrors() throws Exception {
        LocalDocumentationProvider service = createDocumentationService(tempDir);
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        String validUuid = "a1b2c3d4-e5f6-7890-1234-567890123456";

        String jsonContent = "{\n" +
                "  \"11111111-1111-1111-1111-111111111111\": [\"not-a-uuid\", \"\", \"   \"],\n" +
                "  \"22222222-2222-2222-2222-222222222222\": \"not-an-array\",\n" +
                "  \"33333333-3333-3333-3333-333333333333\": [\"" + validUuid + "\"]\n" +
                "}";

        Path linksFile = tempDir.resolve("_page_links.json");
        Files.write(linksFile, jsonContent.getBytes(StandardCharsets.UTF_8));

        ValidateLinksResponse resp = service.validateLinks();

        assertEquals(4, resp.getTotalLinks());
        assertEquals(4, resp.getBrokenLinks());

        List<ValidateLinksResponseIssuesInner> issues = resp.getIssues();
        assertEquals(4, issues.size());

        assertEquals(1, countIssuesByType(issues, "INVALID_UUID"));
        assertEquals(2, countIssuesByType(issues, "EMPTY"));
        assertEquals(1, countIssuesByType(issues, "INVALID_FORMAT"));
    }

    private long countIssuesByType(List<ValidateLinksResponseIssuesInner> issues, String type) {
        return issues.stream().filter(i -> type.equals(i.getType())).count();
    }

    @Test
    void linkPageToGraph_addsPageToEventRelatedPages_andUpdatesIndex() throws Exception {
        LocalDocumentationProvider service = createDocumentationService(tempDir);
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        ObjectNode root = indexJsonService.newIndex("root-id", "Root");
        indexJsonService.write(tempDir, root);

        Path docsDir = tempDir.resolve("docs");
        String pageDirName = "service-page";
        Path pageDir = docsDir.resolve(pageDirName);
        Files.createDirectories(pageDir);

        UUID docsId = UUID.randomUUID();
        ObjectNode rootIndex = indexJsonService.read(tempDir);
        indexJsonService.addOrUpdateChild(rootIndex, docsId.toString(), "docs", true);
        indexJsonService.write(tempDir, rootIndex);

        UUID pageId = UUID.randomUUID();
        ObjectNode pageNode = indexJsonService.newIndex(pageId.toString(), "Service Page");
        pageNode.put("dir_name", pageDirName);
        pageNode.put("has_children", false);
        ObjectNode docsIndex = indexJsonService.read(docsDir);
        ((ArrayNode) docsIndex.get("child_pages")).add(pageNode);
        indexJsonService.write(docsDir, docsIndex);

        UUID eventId = UUID.randomUUID();
        EventDTO event = new EventDTO().id(eventId).name("evt").schema("{\"type\":\"object\"}");
        EventGraphDTO graph = new EventGraphDTO();
        graph.setEvents(List.of(event));

        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(eventId.toString());
        req.setObjectType("event");
        req.setPagePath("docs/service-page");
        req.setEventGraph(graph);

        EventGraphDTO updated = service.linkPageToGraph(req);

        EventDTO updatedEvent = updated.getEvents().get(0);
        assertNotNull(updatedEvent.getRelatedPages());
        assertTrue(updatedEvent.getRelatedPages().contains(pageId));

        Path linksFile = tempDir.resolve("_page_links.json");
        assertTrue(Files.exists(linksFile));
    }

    @Test
    void linkPageToGraph_addsPageToNodeRelatedPages_whenObjectTypeService() throws Exception {
        LocalDocumentationProvider service = createDocumentationService(tempDir);
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        ObjectNode root = indexJsonService.newIndex("root-id", "Root");
        indexJsonService.write(tempDir, root);

        Path docsDir = tempDir.resolve("docs");
        String pageDirName = "service-page2";
        Path pageDir = docsDir.resolve(pageDirName);
        Files.createDirectories(pageDir);
        Files.write(pageDir.resolve("Service1.md"), "# Service1".getBytes(StandardCharsets.UTF_8));

        UUID docsId = UUID.randomUUID();
        ObjectNode rootIndex = indexJsonService.read(tempDir);
        indexJsonService.addOrUpdateChild(rootIndex, docsId.toString(), "docs", true);
        indexJsonService.write(tempDir, rootIndex);

        UUID pageId = UUID.randomUUID();
        ObjectNode pageNode = indexJsonService.newIndex(pageId.toString(), "Service1");
        pageNode.put("dir_name", pageDirName);
        pageNode.put("has_children", false);

        ObjectNode docsIndex = indexJsonService.read(docsDir);
        ArrayNode children = (ArrayNode) docsIndex.get("child_pages");
        children.add(pageNode);
        indexJsonService.write(docsDir, docsIndex);

        UUID nodeId = UUID.randomUUID();
        NodeDTO node = new NodeDTO().id(nodeId).name("Service1").type(NodeDTO.TypeEnum.SERVICE);
        EventGraphDTO graph = new EventGraphDTO();
        graph.setNodes(List.of(node));

        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(nodeId.toString());
        req.setObjectType("service");
        req.setPagePath("docs/service-page2");
        req.setEventGraph(graph);

        EventGraphDTO updated = service.linkPageToGraph(req);

        assertTrue(updated.getNodes().get(0).getRelatedPages().contains(pageId));

        Path linksFile = tempDir.resolve("_page_links.json");
        assertTrue(Files.exists(linksFile));
        ObjectNode links = (ObjectNode) new ObjectMapper().readTree(linksFile.toFile());
        assertTrue(links.has(pageId.toString()));
        ArrayNode arr = (ArrayNode) links.get(pageId.toString());
        boolean found = false;
        for (JsonNode link : arr) {
            if (link.isTextual() && nodeId.toString().equals(link.asText())) {
                found = true;
                break;
            }
        }
        assertTrue(found);
    }

    @Test
    void linkPageToGraph_addsDocumentationFileLinks_forEvent() throws Exception {
        LocalDocumentationProvider service = createDocumentationService(tempDir);
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        ObjectNode root = indexJsonService.newIndex("root-id", "Root");
        indexJsonService.write(tempDir, root);

        Path docsDir = tempDir.resolve("docs");
        String pageDirName = "event-page";
        Path pageDir = docsDir.resolve(pageDirName);
        Files.createDirectories(pageDir);

        Path md = pageDir.resolve("EventDoc.md");
        Files.write(md, "# EventDoc".getBytes(StandardCharsets.UTF_8));

        UUID docsId = UUID.randomUUID();
        ObjectNode rootIndex = indexJsonService.read(tempDir);
        indexJsonService.addOrUpdateChild(rootIndex, docsId.toString(), "docs", true);
        indexJsonService.write(tempDir, rootIndex);

        UUID pageId = UUID.randomUUID();
        ObjectNode pageNode = indexJsonService.newIndex(pageId.toString(), "EventDoc");
        pageNode.put("dir_name", pageDirName);
        pageNode.put("has_children", false);

        ObjectNode docsIndex = indexJsonService.read(docsDir);
        ((ArrayNode) docsIndex.get("child_pages")).add(pageNode);
        indexJsonService.write(docsDir, docsIndex);

        UUID eventId = UUID.randomUUID();
        EventDTO event = new EventDTO().id(eventId).name("evt").schema("{\"type\":\"object\"}");
        EventGraphDTO graph = new EventGraphDTO();
        graph.setEvents(List.of(event));

        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(eventId.toString());
        req.setObjectType("event");
        req.setPagePath("docs/event-page");
        req.setEventGraph(graph);

        EventGraphDTO updated = service.linkPageToGraph(req);

        EventDTO updatedEvent = updated.getEvents().get(0);
        assertNotNull(updatedEvent.getDocumentationFileLinks(), "documentationFileLinks should be initialized");

        String expectedPath = "docs/event-page/EventDoc.md";
        assertTrue(
                updatedEvent.getDocumentationFileLinks().contains(expectedPath),
                "documentationFileLinks should contain: " + expectedPath
        );
    }

    private LocalDocumentationProvider createDocumentationService(Path baseDir) {
        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);

        when(localGitMock.isRepositoryExists()).thenReturn(true);
        when(localGitMock.getRepositoryLocalPath()).thenReturn(baseDir.toString());

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(repo);

        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(baseDir);

        return new LocalDocumentationProvider(
                localGitMock,
                gitRepoMock,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );
    }

    @Test
    void linkPageToGraph_addsDocumentationFileLinks_forEvent_whenFilePathProvided() throws Exception {
        LocalDocumentationProvider service = createDocumentationService(tempDir);
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        ObjectNode root = indexJsonService.newIndex("root-id", "Root");
        indexJsonService.write(tempDir, root);

        Path docsDir = tempDir.resolve("docs");
        String pageDirName = "event-page2";
        Path pageDir = docsDir.resolve(pageDirName);
        Files.createDirectories(pageDir);

        Path md = pageDir.resolve("Orders.md");
        Files.write(md, "# Orders".getBytes(StandardCharsets.UTF_8));

        UUID docsId = UUID.randomUUID();
        ObjectNode rootIndex = indexJsonService.read(tempDir);
        indexJsonService.addOrUpdateChild(rootIndex, docsId.toString(), "docs", true);
        indexJsonService.write(tempDir, rootIndex);

        UUID pageId = UUID.randomUUID();
        ObjectNode pageNode = indexJsonService.newIndex(pageId.toString(), "Orders");
        pageNode.put("dir_name", pageDirName);
        pageNode.put("has_children", false);

        ObjectNode docsIndex = indexJsonService.read(docsDir);
        ((ArrayNode) docsIndex.get("child_pages")).add(pageNode);
        indexJsonService.write(docsDir, docsIndex);

        UUID eventId = UUID.randomUUID();
        EventDTO event = new EventDTO().id(eventId).name("evt").schema("{\"type\":\"object\"}");
        EventGraphDTO graph = new EventGraphDTO();
        graph.setEvents(List.of(event));

        String relFilePath = "docs/event-page2/Orders.md";
        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(eventId.toString());
        req.setObjectType("event");
        req.setPagePath(relFilePath);
        req.setEventGraph(graph);

        EventGraphDTO updated = service.linkPageToGraph(req);

        EventDTO updatedEvent = updated.getEvents().get(0);
        assertNotNull(updatedEvent.getDocumentationFileLinks());

        String expectedPath = relFilePath;
        assertTrue(
                updatedEvent.getDocumentationFileLinks().contains(expectedPath),
                "Ожидался путь: " + expectedPath
        );
    }

    @Test
    void linkPageToGraph_invalidPageIdFormat_throwsBadRequest() {
        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(UUID.randomUUID().toString());
        req.setObjectType("event");
        req.setPageId("not-uuid");
        req.setEventGraph(new EventGraphDTO());

        assertThrows(BadRequestException.class, () -> service.linkPageToGraph(req));
    }

    @Test
    void linkPageToGraph_missingObjectId_throwsBadRequest() {
        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId("");
        req.setObjectType("event");
        req.setPagePath("docs/page");
        req.setEventGraph(new EventGraphDTO());

        assertThrows(BadRequestException.class, () -> service.linkPageToGraph(req));
    }

    @Test
    void linkPageToGraph_missingPage_throwsNotFound() {
        LocalDocumentationProvider service = createDocumentationService(tempDir);
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(UUID.randomUUID().toString());
        req.setObjectType("event");
        req.setPagePath("docs/missing");
        req.setEventGraph(new EventGraphDTO());

        assertThrows(PageNotFoundException.class, () -> service.linkPageToGraph(req));
    }

    @Test
    void linkPageToGraph_acceptsFileRelativePath_usesParentDirectory() throws Exception {
        LocalDocumentationProvider service = createDocumentationService(tempDir);
        IndexJsonService indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        ObjectNode root = indexJsonService.newIndex("root-id", "Root");
        indexJsonService.write(tempDir, root);

        Path docsDir = tempDir.resolve("docs");
        String pageDirName = "Orders";
        Path pageDir = docsDir.resolve(pageDirName);
        Files.createDirectories(pageDir);
        Path mdFile = pageDir.resolve("Orders.md");
        Files.write(mdFile, "# Orders".getBytes(StandardCharsets.UTF_8));

        UUID docsId = UUID.randomUUID();
        ObjectNode rootIndex = indexJsonService.read(tempDir);
        indexJsonService.addOrUpdateChild(rootIndex, docsId.toString(), "docs", true);
        indexJsonService.write(tempDir, rootIndex);

        UUID pageId = UUID.randomUUID();
        ObjectNode pageNode = indexJsonService.newIndex(pageId.toString(), "Orders");
        pageNode.put("dir_name", pageDirName);
        pageNode.put("has_children", false);
        ObjectNode docsIndex = indexJsonService.read(docsDir);
        ((ArrayNode) docsIndex.get("child_pages")).add(pageNode);
        indexJsonService.write(docsDir, docsIndex);

        UUID eventId = UUID.randomUUID();
        EventDTO event = new EventDTO().id(eventId).name("evt").schema("{\"type\":\"object\"}");
        EventGraphDTO graph = new EventGraphDTO();
        graph.setEvents(List.of(event));

        String relFilePath = "docs/Orders/Orders.md";
        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(eventId.toString());
        req.setObjectType("event");
        req.setPagePath(relFilePath);
        req.setEventGraph(graph);

        EventGraphDTO updated = service.linkPageToGraph(req);

        EventDTO updatedEvent = updated.getEvents().get(0);
        assertNotNull(updatedEvent.getRelatedPages());
        assertTrue(updatedEvent.getRelatedPages().contains(pageId));
    }
}
