//package pro.axenix_innovation.axenapi.web.service.mcp;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.junit.jupiter.api.BeforeEach;
//import org.junit.jupiter.api.Test;
//import pro.axenix_innovation.axenapi.web.model.*;
//import pro.axenix_innovation.axenapi.web.util.EventGraphStorage;
//import org.springframework.context.support.ResourceBundleMessageSource;
//import pro.axenix_innovation.axenapi.web.service.MessageHelper;
//
//import java.nio.charset.StandardCharsets;
//import java.nio.file.Files;
//import java.nio.file.Path;
//import java.nio.file.Paths;
//import java.util.*;
//
//import static org.junit.jupiter.api.Assertions.*;
//import static pro.axenix_innovation.axenapi.web.model.HttpStatusCodeEnum._201;
//
///**
// * Tests for DocToolServiceImpl. Covers:
// * - documentation files referenced in examples/graph/graph_with_docs.json exist in axenapidoc_new_flow
// * - getMethodInfo builds OpenAPI operation from a minimal EventGraph and resolves documentation via a linked doc node
// */
//public class DocToolServiceImplTest {
//
//    private static final Path DOC_ROOT = Path.of("axenapidoc_new_flow");
//    private static final Path GRAPH_FILE = Path.of("examples/graph/graph_with_docs.json");
//
//    @BeforeEach
//    void ensureSampleDocsExist() {
//        assertTrue(Files.exists(DOC_ROOT), "Sample documentation folder not found: " + DOC_ROOT.toAbsolutePath());
//        // Initialize static MessageSource for tests (used by MessageHelper.getStaticMessage in generation)
//        ResourceBundleMessageSource ms = new ResourceBundleMessageSource();
//        ms.setBasenames("messages", "messages_ru");
//        ms.setDefaultEncoding("UTF-8");
//        MessageHelper.setStaticMessageSource(ms);
//    }
//
//    @Test
//    void allDocumentationFilesMustExist() throws Exception {
//        assertTrue(Files.exists(GRAPH_FILE), "Graph JSON not found: " + GRAPH_FILE);
//
//        ObjectMapper mapper = new ObjectMapper();
//        Map<?, ?> graph = mapper.readValue(GRAPH_FILE.toFile(), Map.class);
//        List<Map<String, Object>> nodes = (List<Map<String, Object>>) graph.get("nodes");
//        assertNotNull(nodes, "Graph has no nodes");
//
//        boolean missingFiles = false;
//
//        for (Map<String, Object> node : nodes) {
//            String nodeName = (String) node.get("name");
//            List<Map<String, String>> docs = (List<Map<String, String>>) node.get("documentationFileLinks");
//            if (docs == null) continue;
//
//            for (Map<String, String> doc : docs) {
//                String relPath = doc.get("path");
//                if (relPath == null || relPath.isBlank()) continue;
//
//                String normalized = relPath.replaceFirst("^axenapidoc_new_flow/", "");
//                Path fullPath = DOC_ROOT.resolve(normalized);
//
//                if (!Files.exists(fullPath)) {
//                    System.err.printf("Missing .md file for node '%s': %s%n", nodeName, fullPath);
//                    missingFiles = true;
//                } else if (!fullPath.toString().endsWith(".md")) {
//                    System.err.printf("File for node '%s' is not Markdown: %s%n", nodeName, fullPath);
//                    missingFiles = true;
//                }
//            }
//        }
//
//        assertFalse(missingFiles, "Some .md documentation files are missing or invalid.");
//    }
//
//    @Test
//    void getMethodInfo_buildsSpecAndFindsDocFromGraph() throws Exception {
//        // Build minimal EventGraph with Service + HTTP and a linked doc node
//        UUID serviceId = UUID.randomUUID();
//        UUID httpId = UUID.randomUUID();
//        UUID docNodeId = UUID.randomUUID();
//
//        NodeDTO service = NodeDTO.builder()
//                .id(serviceId)
//                .name("OrderService")
//                .type(NodeDTO.TypeEnum.SERVICE)
//                .belongsToGraph(new ArrayList<>(List.of(serviceId)))
//                .tags(new HashSet<>())
//                .build();
//
//        NodeDTO http = NodeDTO.builder()
//                .id(httpId)
//                .name("POST /v1/orders") // name convention used by finder
//                .type(NodeDTO.TypeEnum.HTTP)
//                .methodType(NodeDTO.MethodTypeEnum.POST)
//                .nodeUrl("/v1/orders")
//                .tags(new HashSet<>())
//                .httpParameters(new HttpParametersDTO()
//                        .pathParameters(new ArrayList<>())
//                        .queryParameters(new ArrayList<>())
//                        .headerParameters(new ArrayList<>()))
//                .httpRequestBody(new HttpRequestBodyDTO()
//                        .description(null)
//                        .required(false)
//                        .content(new ArrayList<>()))
//                .httpResponses(new ArrayList<>(List.of(
//                        new HttpResponseDTO()
//                                .statusCode(_201)
//                                .description("")
//                                .headers(new ArrayList<>())
//                                .content(new ArrayList<>())
//                )))
//                .build();
//
//        // A simple "doc" node: any type is fine, name must end with .md, and be linked to the HTTP node
//        // We point it to an existing sample page: API/Заказы/Заказы.md
//        NodeDTO docNode = NodeDTO.builder()
//                .id(docNodeId)
//                .name("API/Заказы/Заказы.md")
//                .type(NodeDTO.TypeEnum.SERVICE)
//                .tags(new HashSet<>())
//                .belongsToGraph(new ArrayList<>(List.of(docNodeId)))
//                .build();
//
//        LinkDTO httpToService = new LinkDTO(UUID.randomUUID(), httpId, serviceId, null, null, new HashSet<>());
//        LinkDTO httpToDoc = new LinkDTO(UUID.randomUUID(), httpId, docNodeId, null, null, new HashSet<>());
//
//        EventGraphDTO graph = new EventGraphDTO();
//        graph.setName("TestGraph");
//        graph.setNodes(new ArrayList<>());
//        graph.setLinks(new ArrayList<>());
//        graph.setEvents(new ArrayList<>());
//        graph.addNodesItem(service);
//        graph.addNodesItem(http);
//        graph.addNodesItem(docNode);
//        graph.addLinksItem(httpToService);
//        graph.addLinksItem(httpToDoc);
//
//        EventGraphStorage storage = new EventGraphStorage();
//        storage.save(graph);
//
//        // Override getDoc to read from sample documentation tree instead of absolute repository path
//        DocToolServiceImpl tool = new DocToolServiceImpl(storage) {
//            @Override
//            public byte[] getDoc(String path) {
//                try {
//                    // Normalize separators, strip leading slashes and possible repository prefix
//                    String normalized = path.replace('\\', '/');
//                    normalized = normalized.replaceFirst("^/+", "");
//                    normalized = normalized.replaceFirst("^axenapidoc_new_flow/", "");
//
//                    Path root = Paths.get("axenapidoc_new_flow").toAbsolutePath().normalize();
//                    Path full = root.resolve(normalized).normalize();
//                    if (!full.startsWith(root)) {
//                        return "Invalid path".getBytes(StandardCharsets.UTF_8);
//                    }
//                    return Files.readAllBytes(full);
//                } catch (Exception e) {
//                    return ("ERR: " + e.getMessage()).getBytes(StandardCharsets.UTF_8);
//                }
//            }
//        };
//
//        DocToolService.SpecAndDocDTO result = tool.getMethodInfo("OrderService", "/v1/orders", "POST");
//        assertNotNull(result, "Result must not be null");
//        assertTrue(result.isFound(), "Method should be found in generated OpenAPI");
//        assertNull(result.getMessage(), "Error message must be null on success");
//
//        assertNotNull(result.getSpec(), "Spec must be present");
//        assertTrue(result.getSpec().containsKey("responses"), "Spec should contain responses");
//
//        assertNotNull(result.getDocumentation(), "Documentation markdown should be returned");
//        // Ensure documentation was read successfully
//        assertFalse(result.getDocumentation().startsWith("ERR:"), "Documentation read failed: " + result.getDocumentation());
//        assertFalse(result.getDocumentation().startsWith("Invalid path"), "Documentation path resolution failed: " + result.getDocumentation());
//        // Be tolerant to BOM and formatting differences
//        String docText = result.getDocumentation().replace("\uFEFF", "");
//        assertTrue(docText.contains("# Заказы") || docText.contains("Заказы"), "Documentation content should match sample page");
//    }
//}
