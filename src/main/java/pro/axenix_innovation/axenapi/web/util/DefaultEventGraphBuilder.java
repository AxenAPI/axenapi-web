package pro.axenix_innovation.axenapi.web.util;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import pro.axenix_innovation.axenapi.web.exception.eventGraph.OpenAPISpecParseException;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.EventDTO;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;

import java.util.*;
import java.util.stream.Collectors;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.ERROR_PARSE_OPEN_API_SPEC_FAIL;

/**
 * Default implementation of EventGraphBuilder.
 */
public class DefaultEventGraphBuilder implements EventGraphBuilder {
    @Override
    public EventGraphFacade build(OpenAPI openAPI, UUID serviceNodeId) throws OpenAPISpecParseException {
        if (openAPI == null) {
            throw new OpenAPISpecParseException("Failed to parse OpenAPI specification", ERROR_PARSE_OPEN_API_SPEC_FAIL);
        }

        io.swagger.v3.oas.models.info.Info info = openAPI.getInfo();
        if (info == null || info.getTitle() == null || info.getTitle().trim().isEmpty()) {
            throw new OpenAPISpecParseException("Service name is missing in specification", ERROR_PARSE_OPEN_API_SPEC_FAIL);
        }

        EventGraphFacade eventGraph = new EventGraphFacade(new EventGraphDTO());

        Components components = openAPI.getComponents();
        String title = info.getTitle();
        Map<String, NodeDTO.BrokerTypeEnum> brokers = new HashMap<>();
        Map<String, String> consumerGroup = new HashMap<>();
        Map<String, Set<String>> topicTags = new HashMap<>();
        Set<String> allTags = new HashSet<>();

        List<String> serviceDocumentationLinks = null;
        if (openAPI.getExtensions() != null) {
            Object docs = openAPI.getExtensions().get("x-documentation-file-links");
            if (docs instanceof List<?>) {
                serviceDocumentationLinks = ((List<?>) docs).stream()
                        .map(Object::toString)
                        .collect(Collectors.toList());
            }
        }

        String description = info.getDescription();
        UUID serviceNodeUUID = OpenAPIProcessor.createServiceNode(eventGraph, title, description, serviceDocumentationLinks, serviceNodeId);
        Map<String, EventDTO> createdEvents = new HashMap<>();

        if (openAPI.getPaths() != null) {
            OpenAPIProcessor.processPaths(openAPI.getPaths(), eventGraph, serviceNodeUUID, components,
                    createdEvents, brokers, consumerGroup, topicTags, allTags);
        }

        eventGraph.setName(title);

        if (components != null && components.getSchemas() != null) {
            OpenAPIProcessor.processSchemas(components.getSchemas(), eventGraph, serviceNodeUUID,
                    brokers, consumerGroup, topicTags, allTags, createdEvents);
        }

        if (openAPI.getPaths() != null) {
            OpenAPIProcessor.processPathLinks(openAPI.getPaths(), eventGraph, serviceNodeUUID, brokers, consumerGroup, topicTags);
        }

        eventGraph.addAllTagsInGraph(allTags);

        // Пост-обработка для установки usageContext событий
        OpenAPIProcessor.postProcessUsageContext(eventGraph);

        try {
            String basePathStr = System.getProperty("axenapi.docs.baseDir",
                    pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService.DOC_REPOSITORY_PATH);
            java.nio.file.Path baseDir = java.nio.file.Paths.get(basePathStr).toAbsolutePath().normalize();
            if (java.nio.file.Files.isDirectory(baseDir)) {
                java.util.Map<UUID, java.util.Set<UUID>> objectToPages = new java.util.HashMap<>();
                try (var stream = java.nio.file.Files.walk(baseDir)) {
                    stream.filter(java.nio.file.Files::isDirectory)
                            .filter(dir -> java.nio.file.Files.exists(dir.resolve("_index.json")))
                            .forEach(dir -> {
                                try {
                                    com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                                    com.fasterxml.jackson.databind.JsonNode node = mapper.readTree(dir.resolve("_index.json").toFile());
                                    if (node.has("id") && node.has("related_objects") && node.get("related_objects").isArray()) {
                                        UUID pageId = java.util.UUID.fromString(node.get("id").asText());
                                        for (com.fasterxml.jackson.databind.JsonNode rel : node.get("related_objects")) {
                                            try {
                                                UUID objId = java.util.UUID.fromString(rel.asText());
                                                objectToPages.computeIfAbsent(objId, k -> new java.util.HashSet<>()).add(pageId);
                                            } catch (Exception ignored) {}
                                        }
                                    }
                                } catch (Exception ignored) {}
                            });
                }
                if (!objectToPages.isEmpty()) {
                    if (eventGraph.eventGraph().getEvents() != null) {
                        for (EventDTO e : eventGraph.eventGraph().getEvents()) {
                            java.util.Set<UUID> pages = objectToPages.get(e.getId());
                            if (pages != null && !pages.isEmpty()) {
                                if (e.getRelatedPages() == null) e.setRelatedPages(new java.util.LinkedHashSet<>());
                                e.getRelatedPages().addAll(pages);
                            }
                        }
                    }
                    if (eventGraph.getNodes() != null) {
                        for (NodeDTO n : eventGraph.getNodes()) {
                            java.util.Set<UUID> pages = objectToPages.get(n.getId());
                            if (pages != null && !pages.isEmpty()) {
                                if (n.getRelatedPages() == null) n.setRelatedPages(new java.util.LinkedHashSet<>());
                                n.getRelatedPages().addAll(pages);
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {}

        return eventGraph;
    }
}

