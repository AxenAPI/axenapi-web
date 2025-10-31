package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;
import pro.axenix_innovation.axenapi.web.service.docs.MarkdownSpecService;

import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Slf4j
class EventGraphFilterTest {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldSuccessfullyFiltered() throws Exception {
        // given
        var resource = jsonFile();
        var graph = new EventGraphFacade(readGraphFromResource(resource));
        var serviceId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        var linkId = UUID.fromString("c59a2945-7e55-4383-9e84-5d1aeacf03c7");
        var topicId = UUID.fromString("71e58b8e-fa0d-4aad-93a4-ee71b6b7a1ff");
        var eventId = UUID.fromString("718afd8e-85a6-4539-9316-e986f0e96fbb");
        var services = List.of(serviceId);

        // when
        var filteredGraph = graph.filterByServices(services);

        // then
        var found = filteredGraph.eventGraph().getNodes()
            .stream()
            .filter(n -> NodeDTO.TypeEnum.SERVICE.equals(n.getType()))
            .toList();

        var original = filteredGraph.eventGraph().getNodes()
            .stream()
            .filter(n -> serviceId.equals(n.getId()))
            .findFirst()
            .get();

        var topics = filteredGraph.eventGraph().getNodes()
            .stream()
            .filter(n -> NodeDTO.TypeEnum.TOPIC.equals(n.getType()))
            .toList();



        assertEquals(services.size(), found.size());
        assertEquals(found.get(0).getId(), serviceId);
        assertEquals(found.get(0).getName(), original.getName());

        assertEquals(1, topics.size());
        assertEquals(topicId, topics.get(0).getId());

        assertEquals(1, filteredGraph.eventGraph().getLinks().size());
        assertEquals(linkId, filteredGraph.eventGraph().getLinks().get(0).getId());

        assertEquals(1, filteredGraph.eventGraph().getEvents().size());
        assertEquals(eventId, filteredGraph.eventGraph().getEvents().get(0).getId());
    }

    @ParameterizedTest
    @MethodSource("jsonFilesProvider")
    void testFilterByServiceUUIDs_readsFromFile_returnsSameGraphExceptName(Resource resource) throws Exception {
        log.info("Тестируем файл: {}", resource.getFilename());

        EventGraphDTO graph = readGraphFromResource(resource);
        EventGraphDTO filteredGraph = filterGraphByAllServiceUUIDs(graph);
        assertNameIsFiltered(graph, filteredGraph);
        assertGraphsEqualIgnoringName(graph, filteredGraph);
    }

    static Stream<Resource> jsonFilesProvider() throws Exception {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        return Stream.of(resolver.getResources("classpath:results/*.json"));
    }

    static Resource jsonFile() {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        return resolver.getResource("classpath:results/many-services.json");
    }

    private EventGraphDTO readGraphFromResource(Resource resource) throws IOException {
        return objectMapper.readValue(resource.getInputStream(), EventGraphDTO.class);
    }

    private EventGraphDTO filterGraphByAllServiceUUIDs(EventGraphDTO graph) {
        var services = prepareServicesForFiltering(graph);
        return MarkdownSpecService.filterByServiceUUIDs(graph, new HashSet<>(services));
    }

    private Collection<UUID> prepareServicesForFiltering(EventGraphDTO graph) {
        return graph.getNodes().stream()
            .filter(node -> "SERVICE".equalsIgnoreCase(node.getType().toString()))
            .map(NodeDTO::getId)
            .collect(Collectors.toSet());
    }

    private void assertNameIsFiltered(EventGraphFacade original, EventGraphFacade filtered) {
        assertNameIsFiltered(original.eventGraph(), filtered.eventGraph());
    }

    private void assertNameIsFiltered(EventGraphDTO original, EventGraphDTO filtered) {
        assertEquals(original.getName() + "_filtered", filtered.getName());
    }

    private void assertGraphsEqualIgnoringName(EventGraphDTO expected, EventGraphDTO actual) throws Exception {
        String expectedJson = objectMapper.writeValueAsString(expected);
        String actualJson = objectMapper.writeValueAsString(actual);

        JsonNode expectedNode = objectMapper.readTree(expectedJson);
        JsonNode actualNode = objectMapper.readTree(actualJson);

        ((ObjectNode) expectedNode).remove("name");
        ((ObjectNode) actualNode).remove("name");

        JSONAssert.assertEquals(expectedNode.toString(), actualNode.toString(), JSONCompareMode.LENIENT);
    }
}
