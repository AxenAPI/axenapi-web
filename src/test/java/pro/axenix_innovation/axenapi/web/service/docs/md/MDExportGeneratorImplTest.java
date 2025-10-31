package pro.axenix_innovation.axenapi.web.service.docs.md;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import pro.axenix_innovation.axenapi.web.config.ExportConfig;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.DocumentationProvider;
import pro.axenix_innovation.axenapi.web.service.docs.ExportConstants;
import pro.axenix_innovation.axenapi.web.service.docs.data.DocumentationDataService;
import pro.axenix_innovation.axenapi.web.service.docs.data.PreparedDocData;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MDExportGeneratorImplTest {

    @InjectMocks
    private MDExportGeneratorImpl mdExportGenerator;

    @Mock
    private DocumentationProvider documentationService;

    @Mock
    private LocalGitRepositoryService localGitRepositoryService;

    @Mock
    private DocumentationDataService documentationDataService;

    @Mock
    private ExportConfig exportConfig;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() throws IOException {
        lenient().when(exportConfig.getBasePath()).thenReturn(tempDir.toAbsolutePath().toString() + "/");

        // Mocking Git chain
        Git mockGit = mock(Git.class);
        Repository mockRepo = mock(Repository.class);
        Ref mockRef = mock(Ref.class);
        ObjectId mockObjectId = mock(ObjectId.class);

        lenient().when(localGitRepositoryService.getClonedLocalGit()).thenReturn(mockGit);
        lenient().when(mockGit.getRepository()).thenReturn(mockRepo);
        lenient().when(mockRepo.getBranch()).thenReturn("test-branch");
        lenient().when(mockRepo.getFullBranch()).thenReturn("refs/heads/test-branch");
        lenient().when(mockRepo.findRef(anyString())).thenReturn(mockRef);
        lenient().when(mockRef.getObjectId()).thenReturn(mockObjectId);
    }

    private EventGraphFacade createEventGraphFixture(String projectName) {
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        eventGraphDTO.setName(projectName);
        eventGraphDTO.setNodes(new ArrayList<>());
        eventGraphDTO.setLinks(new ArrayList<>());
        eventGraphDTO.setEvents(new ArrayList<>());
        eventGraphDTO.setTags(new HashSet<>());
        return new EventGraphFacade(eventGraphDTO);
    }

    private PreparedDocData createPreparedDocDataFixture(EventGraphFacade eventGraphFacade) {
        PreparedDocData.EventGraphProjection projection = new PreparedDocData.EventGraphProjection(eventGraphFacade);
        
        Map<UUID, DocumentationPageInfo> docPagesById = new HashMap<>();
        Map<String, DocumentationPageInfo> docPagesByPath = new HashMap<>();
        
        // Create a root node for the page tree
        PreparedDocData.PageTreeNode rootNode = new PreparedDocData.PageTreeNode("Root", null);
        
        return new PreparedDocData(
            projection,
            new HashMap<>(),
            new ArrayList<>(),
            docPagesById,
            docPagesByPath,
            rootNode
        );
    }

    @Test
    @DisplayName("Should return existing file path if it exists for the given taskId")
    void generate_shouldReturnExistingFile_whenFileExists() throws IOException {
        // Arrange
        String taskId = "test-task-id";
        Path generatedDir = tempDir.resolve(taskId);
        Files.createDirectories(generatedDir);
        Path existingFile = generatedDir.resolve(ExportConstants.DOC_MD);
        Files.writeString(existingFile, "Existing Content");

        EventGraphFacade eventGraph = createEventGraphFixture("Test Project");

        // Act
        String resultPath = mdExportGenerator.generate(taskId, eventGraph, Collections.emptyList());

        // Assert
        assertEquals(existingFile.toAbsolutePath().toString(), resultPath);
        verifyNoInteractions(documentationDataService);
    }

    @Test
    @DisplayName("Should generate new file if it does not exist for the given taskId")
    void generate_shouldGenerateNewFile_whenFileDoesNotExist() throws IOException {
        // Arrange
        String taskId = "new-task-id-" + UUID.randomUUID();
        EventGraphFacade eventGraphFacade = createEventGraphFixture("Test Project");
        PreparedDocData preparedDocData = createPreparedDocDataFixture(eventGraphFacade);

        when(documentationDataService.prepare(any(), any())).thenReturn(preparedDocData);

        // Mock RevWalk and RevCommit
        try (MockedConstruction<RevWalk> ignored = mockConstruction(RevWalk.class, (mock, context) -> {
            RevCommit mockCommit = mock(RevCommit.class);
            PersonIdent mockIdent = new PersonIdent("author", "email", new Date(), TimeZone.getDefault());
            when(mock.parseCommit(any())).thenReturn(mockCommit);
            when(mockCommit.getAuthorIdent()).thenReturn(mockIdent);
        })) {
            // Act
            String resultPath = mdExportGenerator.generate(taskId, eventGraphFacade, Collections.emptyList());

            // Assert
            Path resultFile = Path.of(resultPath);
            assertTrue(Files.exists(resultFile));
            assertTrue(resultPath.contains(taskId));
            assertTrue(resultPath.startsWith(tempDir.toAbsolutePath().toString()));
            verify(documentationDataService, times(1)).prepare(eq(eventGraphFacade), any());
        }
    }

    @Test
    @DisplayName("Should correctly generate Markdown content with headers and TOC")
    void generate_shouldCreateCorrectStructure() throws IOException {
        // Arrange
        String taskId = "structure-task-id-" + UUID.randomUUID();
        String projectName = "водная документация";
        EventGraphFacade eventGraphFacade = createEventGraphFixture(projectName);
        
        // Add a service node
        UUID serviceId = UUID.randomUUID();
        NodeDTO serviceNode = NodeDTO.builder()
                .id(serviceId)
                .name("TestService")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>())
                .tags(new HashSet<>())
                .build();
        eventGraphFacade.eventGraph().getNodes().add(serviceNode);

        PreparedDocData preparedDocData = createPreparedDocDataFixture(eventGraphFacade);
        
        // Add a child page to the tree
        DocumentationPageInfo pageInfo = new DocumentationPageInfo();
        pageInfo.setId(UUID.randomUUID());
        pageInfo.setTitle("Section 1");
        pageInfo.setOrder(1);
        pageInfo.setPagePath("/Section 1/page1.md");
        
        Path tempPage = tempDir.resolve("page1.md");
        Files.writeString(tempPage, "# Content of Page 1");
        pageInfo.setAbsolutePath(tempPage.toAbsolutePath().toString());
        
        preparedDocData.pageTreeNode().getOrCreateChild("Section 1", pageInfo);
        preparedDocData.docPagesById().put(pageInfo.getId(), pageInfo);

        when(documentationDataService.prepare(any(), any())).thenReturn(preparedDocData);

        // Mock RevWalk and RevCommit
        try (MockedConstruction<RevWalk> ignored = mockConstruction(RevWalk.class, (mock, context) -> {
            RevCommit mockCommit = mock(RevCommit.class);
            PersonIdent mockIdent = new PersonIdent("author", "email", new Date(), TimeZone.getDefault());
            when(mock.parseCommit(any())).thenReturn(mockCommit);
            when(mockCommit.getAuthorIdent()).thenReturn(mockIdent);
        })) {
            // Act
            String resultPath = mdExportGenerator.generate(taskId, eventGraphFacade, Collections.emptyList());

            // Assert
            String content = Files.readString(Path.of(resultPath));
            assertTrue(content.contains(projectName));
            assertTrue(content.contains("## " + ExportConstants.TOC_TITLE));
            assertTrue(content.contains("- [Section 1]"));
            assertTrue(content.contains("## Section 1"));
            assertTrue(content.contains("# Content of Page 1"));
        }
    }

    @Test
    @DisplayName("Should correctly handle Cyrillic characters and anchors")
    void generate_shouldCorrectlyHandleAnchors() throws IOException {
        // Arrange
        String taskId = "anchor-task-id";
        EventGraphFacade eventGraphFacade = createEventGraphFixture("Anchor Project");
        PreparedDocData preparedDocData = createPreparedDocDataFixture(eventGraphFacade);
        
        UUID pageId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        DocumentationPageInfo pageInfo = new DocumentationPageInfo();
        pageInfo.setId(pageId);
        pageInfo.setTitle("Кириллическая страница");
        pageInfo.setOrder(1);
        pageInfo.setPagePath("/Кириллическая страница/page.md");
        
        Path tempPage = tempDir.resolve("page_cyr.md");
        Files.writeString(tempPage, "# Контент");
        pageInfo.setAbsolutePath(tempPage.toAbsolutePath().toString());
        
        preparedDocData.pageTreeNode().getOrCreateChild("Кириллическая страница", pageInfo);
        preparedDocData.docPagesById().put(pageInfo.getId(), pageInfo);

        when(documentationDataService.prepare(any(), any())).thenReturn(preparedDocData);

        // Mock RevWalk and RevCommit
        try (MockedConstruction<RevWalk> ignored = mockConstruction(RevWalk.class, (mock, context) -> {
            RevCommit mockCommit = mock(RevCommit.class);
            PersonIdent mockIdent = new PersonIdent("author", "email", new Date(), TimeZone.getDefault());
            when(mock.parseCommit(any())).thenReturn(mockCommit);
            when(mockCommit.getAuthorIdent()).thenReturn(mockIdent);
        })) {
            // Act
            String resultPath = mdExportGenerator.generate(taskId, eventGraphFacade, Collections.emptyList());

            // Assert
            String content = Files.readString(Path.of(resultPath));
            String expectedAnchor = "id_00000000000000000000000000000001";
            assertTrue(content.contains("- [Кириллическая страница](#" + expectedAnchor + ")"));
            assertTrue(content.contains("## Кириллическая страница <a id=\"" + expectedAnchor + "\" name=\"" + expectedAnchor + "\"></a>"));
        }
    }

    @Test
    @DisplayName("Should correctly generate Appendix section with HTTP methods, topics and models")
    void generate_shouldCreateAppendixSection() throws IOException {
        // Arrange
        String taskId = "appendix-task-id";
        String projectName = "Appendix Project";
        EventGraphFacade eventGraphFacade = createEventGraphFixture(projectName);

        // 1. Setup Service Node
        UUID serviceId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        NodeDTO serviceNode = NodeDTO.builder()
                .id(serviceId)
                .name("OrderService")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>())
                .tags(new HashSet<>())
                .build();
        eventGraphFacade.eventGraph().getNodes().add(serviceNode);

        // 2. Setup HTTP Endpoint Node
        UUID httpNodeId = UUID.fromString("00000000-0000-0000-0000-000000000003");
        NodeDTO httpNode = NodeDTO.builder()
                .id(httpNodeId)
                .name("Create Order")
                .type(NodeDTO.TypeEnum.HTTP)
                .methodType(NodeDTO.MethodTypeEnum.POST)
                .nodeUrl("/api/v1/orders")
                .nodeDescription("Creates a new order")
                .belongsToGraph(List.of(serviceId))
                .tags(new HashSet<>())
                .build();
        eventGraphFacade.eventGraph().getNodes().add(httpNode);

        // Link HTTP -> Service
        LinkDTO httpToService = new LinkDTO(UUID.randomUUID(), httpNodeId, serviceId, null, null, new HashSet<>());
        eventGraphFacade.eventGraph().getLinks().add(httpToService);

        // 3. Setup Topic Node and Event
        UUID topicNodeId = UUID.fromString("00000000-0000-0000-0000-000000000004");
        NodeDTO topicNode = NodeDTO.builder()
                .id(topicNodeId)
                .name("orders-topic")
                .type(NodeDTO.TypeEnum.TOPIC)
                .brokerType(NodeDTO.BrokerTypeEnum.KAFKA)
                .nodeDescription("Topic for order events")
                .belongsToGraph(List.of(serviceId))
                .tags(new HashSet<>())
                .build();
        eventGraphFacade.eventGraph().getNodes().add(topicNode);

        UUID eventId = UUID.fromString("00000000-0000-0000-0000-000000000005");
        EventDTO event = EventDTO.builder()
                .id(eventId)
                .name("OrderCreatedEvent")
                .eventDescription("Triggered when order is created")
                .tags(new HashSet<>())
                .build();
        eventGraphFacade.eventGraph().getEvents().add(event);

        // Link Topic -> Service with Event
        LinkDTO topicToService = new LinkDTO(UUID.randomUUID(), topicNodeId, serviceId, null, eventId, new HashSet<>());
        eventGraphFacade.eventGraph().getLinks().add(topicToService);

        // 4. Setup OpenAPI Spec
        OpenAPI openAPI = new OpenAPI();
        io.swagger.v3.oas.models.Paths paths = new io.swagger.v3.oas.models.Paths();
        PathItem pathItem = new PathItem();
        Operation operation = new Operation();
        operation.setSummary("Create Order Summary");
        
        io.swagger.v3.oas.models.parameters.Parameter pathParam = new io.swagger.v3.oas.models.parameters.Parameter();
        pathParam.setName("orderId");
        pathParam.setIn("path");
        pathParam.setRequired(true);
        pathParam.setSchema(new StringSchema());
        operation.addParametersItem(pathParam);

        pathItem.setPost(operation);
        paths.addPathItem("/api/v1/orders", pathItem);
        openAPI.setPaths(paths);
        
        Schema modelSchema = new StringSchema();
        modelSchema.setDescription("Order model description");
        openAPI.setComponents(new io.swagger.v3.oas.models.Components().addSchemas("OrderCreatedEvent", modelSchema));

        // 5. Setup PreparedDocData
        PreparedDocData.EventGraphProjection projection = new PreparedDocData.EventGraphProjection(eventGraphFacade);
        PreparedDocData.ServiceNode serviceNodeWrapper = new PreparedDocData.ServiceNode(serviceId, projection);
        
        PreparedDocData preparedDocData = new PreparedDocData(
            projection,
            Map.of("OrderService", openAPI),
            List.of(serviceNodeWrapper),
            new HashMap<>(),
            new HashMap<>(),
            new PreparedDocData.PageTreeNode("Root", null)
        );

        when(documentationDataService.prepare(any(), any())).thenReturn(preparedDocData);

        try (MockedConstruction<RevWalk> ignored = mockConstruction(RevWalk.class, (mock, context) -> {
            RevCommit mockCommit = mock(RevCommit.class);
            PersonIdent mockIdent = new PersonIdent("author", "email", new Date(), TimeZone.getDefault());
            when(mock.parseCommit(any())).thenReturn(mockCommit);
            when(mockCommit.getAuthorIdent()).thenReturn(mockIdent);
        })) {
            // Act
            String resultPath = mdExportGenerator.generate(taskId, eventGraphFacade, Collections.emptyList());

            // Assert
            String content = Files.readString(Path.of(resultPath));
            
            String appendixAnchorId = "api";
            String serviceAnchorId = "service_00000000000000000000000000000002";
            String httpAnchorId = "id_7b9b489b";
            String endpointAnchorId = "id_59dff8ad";
            String topicsAnchorId = "id_161d6077";
            String modelAnchorId = "id_a25f1bd";
            String topicAnchorId = "topic_00000000000000000000000000000004";
            String eventAnchorId = "model_00000000000000000000000000000005";

            assertTrue(content.contains("# Приложение: Спецификации API <a id=\"" + appendixAnchorId + "\" name=\"" + appendixAnchorId + "\"></a>"));
            assertTrue(content.contains("## Сервис: OrderService <a id=\"" + serviceAnchorId + "\" name=\"" + serviceAnchorId + "\"></a>"));
            assertTrue(content.contains("### HTTP-методы <a id=\"" + httpAnchorId + "\" name=\"" + httpAnchorId + "\"></a>"));
            assertTrue(content.contains("### Топики <a id=\"" + topicsAnchorId + "\" name=\"" + topicsAnchorId + "\"></a>"));
            assertTrue(content.contains("### Модели данных <a id=\"" + modelAnchorId + "\" name=\"" + modelAnchorId + "\"></a>"));
            assertTrue(content.contains("#### POST /api/v1/orders <a id=\"" + endpointAnchorId + "\" name=\"" + endpointAnchorId + "\"></a>"));
            assertTrue(content.contains("#### Топик: orders-topic <a id=\"" + topicAnchorId + "\" name=\"" + topicAnchorId + "\"></a>"));
            assertTrue(content.contains("#### Модель: OrderCreatedEvent <a id=\"" + eventAnchorId + "\" name=\"" + eventAnchorId + "\"></a>"));
        }
    }

    @Test
    @DisplayName("Should correctly generate all types of parameters in HTTP section")
    void generate_shouldCreateAllParameterTypes() throws IOException {
        // Arrange
        String taskId = "params-task-id-" + UUID.randomUUID();
        EventGraphFacade eventGraphFacade = createEventGraphFixture("Params Project");

        UUID serviceId = UUID.randomUUID();
        NodeDTO serviceNode = NodeDTO.builder()
                .id(serviceId)
                .name("ParamService")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>())
                .tags(new HashSet<>())
                .build();
        eventGraphFacade.eventGraph().getNodes().add(serviceNode);

        UUID httpNodeId = UUID.randomUUID();
        NodeDTO httpNode = NodeDTO.builder()
                .id(httpNodeId)
                .name("Params Op")
                .type(NodeDTO.TypeEnum.HTTP)
                .methodType(NodeDTO.MethodTypeEnum.GET)
                .nodeUrl("/params")
                .belongsToGraph(List.of(serviceId))
                .tags(new HashSet<>())
                .build();
        eventGraphFacade.eventGraph().getNodes().add(httpNode);

        LinkDTO link = new LinkDTO(UUID.randomUUID(), httpNodeId, serviceId, null, null, new HashSet<>());
        eventGraphFacade.eventGraph().getLinks().add(link);

        OpenAPI openAPI = new OpenAPI();
        io.swagger.v3.oas.models.Paths paths = new io.swagger.v3.oas.models.Paths();
        PathItem pathItem = new PathItem();
        Operation operation = new Operation();
        
        // Add all 4 types of parameters
        List<String> locations = List.of("header", "query", "path", "cookie");
        for (String loc : locations) {
            io.swagger.v3.oas.models.parameters.Parameter p = new io.swagger.v3.oas.models.parameters.Parameter();
            p.setName(loc + "-param");
            p.setIn(loc);
            p.setDescription("Desc for " + loc);
            p.setSchema(new StringSchema());
            operation.addParametersItem(p);
        }

        pathItem.setGet(operation);
        paths.addPathItem("/params", pathItem);
        openAPI.setPaths(paths);

        PreparedDocData.EventGraphProjection projection = new PreparedDocData.EventGraphProjection(eventGraphFacade);
        PreparedDocData.ServiceNode serviceNodeWrapper = new PreparedDocData.ServiceNode(serviceId, projection);
        PreparedDocData preparedDocData = new PreparedDocData(
            projection, Map.of("ParamService", openAPI), List.of(serviceNodeWrapper),
            new HashMap<>(), new HashMap<>(), new PreparedDocData.PageTreeNode("Root", null)
        );

        when(documentationDataService.prepare(any(), any())).thenReturn(preparedDocData);

        try (MockedConstruction<RevWalk> ignored = mockConstruction(RevWalk.class, (mock, context) -> {
            RevCommit mockCommit = mock(RevCommit.class);
            when(mock.parseCommit(any())).thenReturn(mockCommit);
            when(mockCommit.getAuthorIdent()).thenReturn(new PersonIdent("a", "e", new Date(), TimeZone.getDefault()));
        })) {
            // Act
            String resultPath = mdExportGenerator.generate(taskId, eventGraphFacade, Collections.emptyList());

            // Assert
            String content = Files.readString(Path.of(resultPath));
            assertTrue(content.contains("**" + ExportConstants.PARAM_HEADER + ":**"));
            assertTrue(content.contains("| header-param | string | " + ExportConstants.NO + " | Desc for header |"));
            assertTrue(content.contains("**" + ExportConstants.PARAM_QUERY + ":**"));
            assertTrue(content.contains("| query-param | string | " + ExportConstants.NO + " | Desc for query |"));
            assertTrue(content.contains("**" + ExportConstants.PARAM_PATH + ":**"));
            assertTrue(content.contains("| path-param | string | " + ExportConstants.YES + " | Desc for path |"));
            assertTrue(content.contains("**" + ExportConstants.PARAM_COOKIE + ":**"));
            assertTrue(content.contains("| cookie-param | string | " + ExportConstants.NO + " | Desc for cookie |"));
        }
    }

}
