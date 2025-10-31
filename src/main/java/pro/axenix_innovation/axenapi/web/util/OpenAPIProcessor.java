package pro.axenix_innovation.axenapi.web.util;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.CollectionUtils;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.util.openapi.generator.OpenApiHelper;

import java.util.*;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.ERROR_PROCESSING_SCHEMA;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_NO_EXTENSIONS_IN_SCHEMA;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_NO_SCHEMAS_FOUND;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_TOPIC_NODE_NOT_FOUND_DOC_LINK;
import static pro.axenix_innovation.axenapi.web.model.NodeDTO.BrokerTypeEnum.KAFKA;
import static pro.axenix_innovation.axenapi.web.model.NodeDTO.BrokerTypeEnum.UNDEFINED;
import static pro.axenix_innovation.axenapi.web.model.NodeDTO.TypeEnum.SERVICE;
import static pro.axenix_innovation.axenapi.web.model.NodeDTO.TypeEnum.TOPIC;

/**
 * Utility class for processing OpenAPI specifications and building event graphs.
 */
@Slf4j
public class OpenAPIProcessor {
    private static final Map<HttpContentTypeEnum, BiFunction<HttpContentTypeEnum, MediaType, HttpContentBody>> bodyFactoryByType = Map.of(
        HttpContentTypeEnum.APPLICATION_JSON, OpenAPIProcessor::createEventRefBodyFunc,
        HttpContentTypeEnum.MULTIPART_FORM_DATA, OpenAPIProcessor::prepareMultipartContentBody
    );
    private static final ObjectMapper jsonMapper = new ObjectMapper()
        .setSerializationInclusion(JsonInclude.Include.NON_NULL);
    
    private static HttpContentBody createEventRefBodyFunc(HttpContentTypeEnum type, MediaType mediaType) {
        // eventId указывается в самом конце
        return new HttpContentBodyEventReference(type.toString(), null);
    }

    public static UUID createServiceNode(EventGraphFacade eventGraph, String title, String description, List<String> documentationFileLinks, UUID serviceNodeId) {
        UUID serviceNodeUUId = serviceNodeId == null ? UUID.randomUUID() : serviceNodeId;

        NodeDTO serviceNode = NodeDTO.builder()
                .id(serviceNodeUUId)
                .name(title)
                .type(SERVICE)
                .brokerType(null)
                .nodeDescription(description)
                .build();

        serviceNode.setBelongsToGraph(List.of(serviceNodeUUId));

        if (documentationFileLinks != null && !documentationFileLinks.isEmpty()) {
            serviceNode.setDocumentationFileLinks(new HashSet<>(documentationFileLinks));
            log.info(MessageHelper.getStaticMessage("axenapi.info.set.document.file.links", serviceNode.getDocumentationFileLinks()));
        }

        eventGraph.addNode(serviceNode);
        log.info(MessageHelper.getStaticMessage("axenapi.info.service.node.create.id", serviceNodeUUId));
        return serviceNodeUUId;
    }

    public static void processPaths(Paths paths, EventGraphFacade eventGraph,
                                    UUID serviceNodeUUID, Components components,
                                    Map<String, EventDTO> createdEvents,
                                    Map<String, NodeDTO.BrokerTypeEnum> brokers,
                                    Map<String, String> consumerGroup,
                                    Map<String, Set<String>> topicTags,
                                    Set<String> allTags) {
        log.info(MessageHelper.getStaticMessage("axenapi.info.processing.open.api.path"));
        paths.forEach((key, path) -> {
            log.debug("Processing path: {}", key);
            List<String> pathDocumentationLinks = null;
            if (path.getExtensions() != null) {
                Object docs = path.getExtensions().get("x-documentation-file-links");
                if (docs instanceof List<?>) {
                    pathDocumentationLinks = ((List<?>) docs).stream()
                            .filter(String.class::isInstance)
                            .map(String.class::cast)
                            .collect(Collectors.toList());
                }
            }
            Set<String> pathTags = TagExtractor.getTagsFromPath(path);
            allTags.addAll(pathTags);

            NodeDTO serviceNode = eventGraph.getNodeById(serviceNodeUUID);
            if (serviceNode.getTags() == null) {
                serviceNode.setTags(new HashSet<>());
            }
            serviceNode.getTags().addAll(pathTags);

            BrokerPathProcessor.BrokerPathInfo brokerInfo = BrokerPathProcessor.processBrokerPath(key, path);
            if (brokerInfo != null) {
                processBrokerPath(brokerInfo, eventGraph, serviceNode, brokers, consumerGroup, topicTags);
                allTags.addAll(brokerInfo.getTags());

                if (pathDocumentationLinks != null && !pathDocumentationLinks.isEmpty()) {
                    Optional<NodeDTO> topicNodeOpt = eventGraph.getNodes().stream()
                            .filter(n -> n.getType() == NodeDTO.TypeEnum.TOPIC)
                            .filter(n -> n.getName().equals(brokerInfo.getTopic()))
                            .findFirst();
                    if (topicNodeOpt.isPresent()) {
                        NodeDTO topicNode = topicNodeOpt.get();
                        if (topicNode.getDocumentationFileLinks() == null) {
                            topicNode.setDocumentationFileLinks(new HashSet<>());
                        }
                        topicNode.getDocumentationFileLinks().addAll(pathDocumentationLinks);
                        log.info(MessageHelper.getStaticMessage("axenapi.info.add.document.file.link.topic.node",
                                pathDocumentationLinks, topicNode.getName()));
                    } else {
                        log.warn(MessageHelper.getStaticMessage(WARN_TOPIC_NODE_NOT_FOUND_DOC_LINK, brokerInfo.getTopic()));
                    }
                }
            } else {

                List<NodeDTO> httpNodes = createHttpNodes(key, path, pathTags, serviceNode, components);
                if (pathDocumentationLinks != null && !pathDocumentationLinks.isEmpty()) {
                    for (NodeDTO node : httpNodes) {
                        if (node.getDocumentationFileLinks() == null) {
                            node.setDocumentationFileLinks(new HashSet<>());
                        }
                        node.getDocumentationFileLinks().addAll(pathDocumentationLinks);
                        log.debug("Added documentationFileLinks to HTTP node '{}' for path '{}'", node.getName(), key);
                    }
                }
                eventGraph.addAllNodes(httpNodes);
                for (Operation operation : getOperations(path)) {
                    EventDTO linkEvent = null;

                    if (operation.getRequestBody() != null && operation.getRequestBody().getContent() != null) {
                        MediaType requestMedia = operation.getRequestBody().getContent().get("application/json");
                        if (requestMedia != null && requestMedia.getSchema() != null) {
                            Schema<?> requestSchema = requestMedia.getSchema();
                            EventDTO requestEvent = resolveEventFromSchema(requestSchema, components, createdEvents);
                            if (requestEvent != null) {
                                eventGraph.addEvent(requestEvent);
                                linkEvent = requestEvent;
                            }
                        }
                    }

                    if (operation.getResponses() != null) {
                        for (Map.Entry<String, ApiResponse> responseEntry : operation.getResponses().entrySet()) {
                            ApiResponse response = responseEntry.getValue();
                            if (response.getContent() != null) {
                                MediaType media = response.getContent().get("application/json");
                                if (media != null && media.getSchema() != null) {
                                    Schema<?> schema = media.getSchema();
                                    EventDTO event = resolveEventFromSchema(schema, components, createdEvents);
                                    if (event != null) {
                                        eventGraph.addEvent(event);

                                        if (event.getTags() == null) {
                                            event.setTags(new HashSet<>());
                                        }
                                        if (pathTags != null && !pathTags.isEmpty()) {
                                            event.getTags().addAll(pathTags);
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (linkEvent != null) {
                        if (linkEvent.getTags() == null) {
                            linkEvent.setTags(new HashSet<>());
                        }

                        if (pathTags != null && !pathTags.isEmpty()) {
                            linkEvent.getTags().addAll(pathTags);
                        }


                        for (NodeDTO nodeDTO : httpNodes) {
                            createHttpLink(nodeDTO, serviceNode, linkEvent, eventGraph);
                        }
                    } else {
                        for (NodeDTO nodeDTO : httpNodes) {
                            createHttpLink(nodeDTO, serviceNode, null, eventGraph);
                        }
                    }
                }
            }
        });
    }

    public static void processSchemas(Map<String, Schema> schemas, EventGraphFacade eventGraph,
                                      UUID serviceNodeUUId,
                                      Map<String, NodeDTO.BrokerTypeEnum> brokers,
                                      Map<String, String> consumerGroup,
                                      Map<String, Set<String>> topicTags,
                                      Set<String> allTags,
                                      Map<String, EventDTO> createdEvents) {

        if (schemas == null || schemas.isEmpty()) {
            log.warn(MessageHelper.getStaticMessage(WARN_NO_SCHEMAS_FOUND));
            return;
        }

        log.info(MessageHelper.getStaticMessage("axenapi.info.processing.schemas", schemas.size()));

        schemas.forEach((key, schema) -> {
            try {
                log.debug("Processing schema: {}", key);
                processSchema(key, schema, eventGraph, serviceNodeUUId,
                        brokers, consumerGroup, topicTags, allTags, createdEvents);
            } catch (Exception e) {
                log.error(MessageHelper.getStaticMessage(ERROR_PROCESSING_SCHEMA, key, e.getMessage()));
            }
        });
    }

    public static void processPathLinks(Paths paths, EventGraphFacade eventGraph,
                                        UUID serviceNodeUUId,
                                        Map<String, NodeDTO.BrokerTypeEnum> brokers,
                                        Map<String, String> consumerGroup,
                                        Map<String, Set<String>> topicTags) {
        paths.forEach((key, path) -> {
            BrokerPathProcessor.BrokerPathInfo brokerInfo = BrokerPathProcessor.processBrokerPath(key, path);
            if (brokerInfo != null) {
                List<String> docs = extractDocumentationLinks(path);

                UUID topicNodeIdOverride = null;
                try {
                    if (path.getExtensions() != null && path.getExtensions().get(pro.axenix_innovation.axenapi.web.util.openapi.generator.OpenApiHelper.EXT_X_AXENAPI_UUID) instanceof String s) {
                        topicNodeIdOverride = UUID.fromString(s);
                    }
                } catch (Exception ignored) {}

                EventDTO linkEvent = null;
                if (brokerInfo.getEventName() != null) {
                    linkEvent = eventGraph.getEvent(brokerInfo.getEventName());
                    if (linkEvent == null) {
                        linkEvent = EventDTO.builder()
                                .id(UUID.randomUUID())
                                .name(brokerInfo.getEventName())
                                .eventDescription(brokerInfo.getEventName())
                                .schema("{}")
                                .tags(brokerInfo.getTags())
                                .build();
                        eventGraph.addEvent(linkEvent);
                    }
                }

                processTopicLink(brokerInfo, eventGraph, serviceNodeUUId,
                        brokers, consumerGroup, topicTags, docs, linkEvent, topicNodeIdOverride);
            }
        });
    }

    private static void processBrokerPath(BrokerPathProcessor.BrokerPathInfo brokerInfo,
                                          EventGraphFacade eventGraph,
                                          NodeDTO serviceNode,
                                          Map<String, NodeDTO.BrokerTypeEnum> brokers,
                                          Map<String, String> consumerGroup,
                                          Map<String, Set<String>> topicTags) {
        brokers.put(brokerInfo.getTopic(), brokerInfo.getBrokerType());
        if (brokerInfo.getBrokerType() == KAFKA && brokerInfo.getGroup() != null) {
            consumerGroup.put(brokerInfo.getTopic(), brokerInfo.getGroup());
        }

        if (brokerInfo.getEventName() != null) {
            topicTags.put(brokerInfo.getEventName(), brokerInfo.getTags());
            topicTags.put(brokerInfo.getTopic() + brokerInfo.getEventName(), new HashSet<>(brokerInfo.getTags()));
        }
        log.info(MessageHelper.getStaticMessage("axenapi.info.tags.path", brokerInfo.getTopic(), brokerInfo.getTags()));
    }

    private static List<Operation> getOperations(PathItem pathItem) {
        List<Operation> operations = new ArrayList<>();
        if (pathItem.getGet() != null) operations.add(pathItem.getGet());
        if (pathItem.getPost() != null) operations.add(pathItem.getPost());
        if (pathItem.getPut() != null) operations.add(pathItem.getPut());
        if (pathItem.getDelete() != null) operations.add(pathItem.getDelete());
        if (pathItem.getPatch() != null) operations.add(pathItem.getPatch());
        return operations;
    }

    private static void createHttpLink(NodeDTO fromNode, NodeDTO toNode,
                                       EventDTO event, EventGraphFacade eventGraph) {
        Set<String> tags = new HashSet<>();
        if (event != null && event.getTags() != null) {
            tags.addAll(event.getTags());
        }

        LinkDTO linkDTO = LinkDTO.builder()
                .id(UUID.randomUUID())
                .fromId(fromNode.getId())
                .toId(toNode.getId())
                .tags(tags)
        //todo: разобраться в необходимости использования event в связи с http нодами
                .eventId(null)
                .group(null)
                .build();

        eventGraph.addLink(linkDTO);
    }

    private static EventDTO resolveEventFromSchema(Schema<?> schema,
                                                   Components components,
                                                   Map<String, EventDTO> createdEvents) {
        if (schema.get$ref() != null) {
            String ref = schema.get$ref();
            String schemaName = ref.substring(ref.lastIndexOf('/') + 1);
            if (createdEvents.containsKey(schemaName)) {
                return createdEvents.get(schemaName);
            }
            Schema<?> resolvedSchema = components.getSchemas().get(schemaName);
            if (resolvedSchema == null) return null;

            UUID eventId = null;
            List<String> docLinks = new ArrayList<>();

            try {
                if (resolvedSchema.getExtensions() != null) {
                    if (resolvedSchema.getExtensions().containsKey("x-documentation-file-links")) {
                        Object ext = resolvedSchema.getExtensions().get("x-documentation-file-links");
                        if (ext instanceof List<?>) {
                            ((List<?>) ext).stream()
                                .filter(o -> o instanceof String)
                                .map(String::valueOf)
                                .forEach(docLinks::add);
                        }
                    }
                    if (resolvedSchema.getExtensions().get(pro.axenix_innovation.axenapi.web.util.openapi.generator.OpenApiHelper.EXT_X_AXENAPI_UUID) instanceof String s) {
                        eventId = UUID.fromString(s);
                    }
                }
            } catch (Exception ignored) {}

            EventDTO event = EventDTO.builder()
                    .id(eventId != null ? eventId : UUID.randomUUID())
                    .name(schemaName)
                    .eventDescription(resolvedSchema.getDescription() != null ? resolvedSchema.getDescription() : null)
                    .schema(Json.pretty(resolvedSchema))
                    .tags(new HashSet<>())
                    .documentationFileLinks(docLinks)
                    .build();
            createdEvents.put(schemaName, event);
            log.debug("Created event '{}' from schema", schemaName);
            return event;
        }
        return null;
    }

    private static List<NodeDTO> createHttpNodes(String pathUrl, PathItem path, Set<String> pathTags, NodeDTO serviceNode, Components components) {
        System.out.println("=== CREATE HTTP NODES for path: " + pathUrl + " ===");
        List<NodeDTO> nodes = new ArrayList<>();

        Map<PathItem.HttpMethod, Operation> operationsMap = path.readOperationsMap();
        for (Map.Entry<PathItem.HttpMethod, Operation> entry : operationsMap.entrySet()) {
            PathItem.HttpMethod method = entry.getKey();
            Operation operation = entry.getValue();

            if (method == null) {
                throw new IllegalStateException("HTTP method is missing for path " + pathUrl);
            }

            Set<String> tags = (pathTags != null) ? new HashSet<>(pathTags) : new HashSet<>();

            String finalName = getHttpNodeName(pathUrl, method, path, operation);

            NodeDTO node = NodeDTO.builder()
                    .id(UUID.randomUUID())
                    .name(finalName)
                    .type(NodeDTO.TypeEnum.HTTP)
                    .tags(tags)
                    .belongsToGraph(List.of(serviceNode.getId()))
                    .methodType(NodeDTO.MethodTypeEnum.fromValue(method.name()))
                    .nodeDescription(operation.getDescription() != null ? operation.getDescription() : path.getDescription())
                    .nodeUrl(pathUrl)
                    .build();

            try {
                String uuidStr = null;
                if (operation.getExtensions() != null && operation.getExtensions().get(pro.axenix_innovation.axenapi.web.util.openapi.generator.OpenApiHelper.EXT_X_AXENAPI_UUID) instanceof String s1) {
                    uuidStr = s1;
                } else if (path.getExtensions() != null && path.getExtensions().get(pro.axenix_innovation.axenapi.web.util.openapi.generator.OpenApiHelper.EXT_X_AXENAPI_UUID) instanceof String s2) {
                    uuidStr = s2;
                }
                if (uuidStr != null && !uuidStr.isBlank()) {
                    node.setId(UUID.fromString(uuidStr));
                }
            } catch (Exception ignored) {}

            populateHttpFields(node, operation, components);

            log.debug("After populateHttpFields - node {} has httpParameters: {}", node.getName(), node.getHttpParameters() != null);
            log.debug("After populateHttpFields - node {} has httpRequestBody: {}", node.getName(), node.getHttpRequestBody() != null);
            log.debug("After populateHttpFields - node {} has httpResponses: {}", node.getName(), node.getHttpResponses() != null ? node.getHttpResponses().size() : "null");

            nodes.add(node);
        }

        return nodes;
    }

    private static String getHttpNodeName(String pathUrl, PathItem.HttpMethod method, PathItem path, Operation operation) {
        if (operation.getExtensions() != null && operation.getExtensions().get("x-http-name") instanceof String) {
            return (String) operation.getExtensions().get("x-http-name");
        }
        if (path.getExtensions() != null && path.getExtensions().get("x-http-name") instanceof String) {
            return (String) path.getExtensions().get("x-http-name");
        }
        return method.name() + " " + pathUrl;
    }


    private static String getSchemaNameFromRef(String ref) {
        if (ref == null || !ref.startsWith("#/components/schemas/")) return null;
        return ref.substring("#/components/schemas/".length());
    }

    private static void processSchema(String schemaKey, Schema schema, EventGraphFacade eventGraph,
                                      UUID serviceNodeUUId,
                                      Map<String, NodeDTO.BrokerTypeEnum> brokers,
                                      Map<String, String> consumerGroup,
                                      Map<String, Set<String>> topicTags,
                                      Set<String> allTags,
                                      Map<String, EventDTO> createdEvents) {
        if (createdEvents.containsKey(schemaKey)) {
            log.info(MessageHelper.getStaticMessage("axenapi.info.event.created.skip.duplicate", schemaKey));
            return;
        }
        Map<String, Object> extensions = schema.getExtensions();
        String schemaString = schema != null ? Json.pretty(schema) : "{}";
        Set<String> eventTags = topicTags.getOrDefault(schemaKey, new HashSet<>());
        allTags.addAll(eventTags);

        UUID eventId = null;
        try {
            if (extensions != null && extensions.get(pro.axenix_innovation.axenapi.web.util.openapi.generator.OpenApiHelper.EXT_X_AXENAPI_UUID) instanceof String s) {
                eventId = UUID.fromString(s);
            }
        } catch (Exception ignored) {}

        EventDTO event = new EventDTO()
                .id(eventId != null ? eventId : UUID.randomUUID())
                .schema(schemaString)
                .name(schemaKey)
                .eventDescription(schema.getDescription() != null ? schema.getDescription() : null)
                .tags(eventTags);
        eventGraph.addEvent(event);
        createdEvents.put(schemaKey, event);
        log.info(MessageHelper.getStaticMessage("axenapi.info.tags.for.event", event.getId(), event.getTags()));

        if (extensions == null) {
            log.warn(MessageHelper.getStaticMessage(WARN_NO_EXTENSIONS_IN_SCHEMA, schemaKey));
            return;
        }

        List<String> docLinks = null;
        if (extensions.containsKey("x-documentation-file-links")) {
            Object ext = extensions.get("x-documentation-file-links");
            if (ext instanceof List<?>) {
                docLinks = ((List<?>) ext).stream()
                        .filter(o -> o instanceof String)
                        .map(String::valueOf)
                        .collect(Collectors.toList());
            }
        }

        if (extensions.containsKey("x-incoming")) {
            processIncomingExtensions(extensions, schemaKey, eventGraph,
                    serviceNodeUUId, brokers,
                    consumerGroup, topicTags, event, docLinks, allTags);
        }

        if (extensions.containsKey("x-outgoing")) {
            processOutgoingExtensions(extensions, schemaKey, eventGraph,
                    serviceNodeUUId, topicTags,
                    allTags, event);
        }
    }

    private static void processIncomingExtensions(Map<String, Object> extensions, String schemaKey,
                                                  EventGraphFacade eventGraph, UUID serviceNodeUUId,
                                                  Map<String, NodeDTO.BrokerTypeEnum> brokers,
                                                  Map<String, String> consumerGroup,
                                                  Map<String, Set<String>> topicTags,
                                                  EventDTO event,
                                                  List<String> documentationLinks,
                                                  Set<String> allTags) {
        log.debug("Processing x-incoming for schema: {}", schemaKey);
        Map<String, Object> xIncoming = (Map<String, Object>) extensions.get("x-incoming");
        if (xIncoming == null || !xIncoming.containsKey("topics")) {
            log.warn("No topics found in x-incoming for schema: {}", schemaKey);
            return;
        }

        List<?> topics = (List<?>) xIncoming.get("topics");

        if (xIncoming.containsKey("tags")) {
            List<?> rawTags = (List<?>) xIncoming.get("tags");
            Set<String> incomingTags = rawTags.stream()
                    .filter(Objects::nonNull)
                    .map(Object::toString)
                    .collect(Collectors.toSet());
            event.getTags().addAll(incomingTags);
            allTags.addAll(incomingTags);
        }

        topics.forEach(topicSpec -> {
            if (topicSpec instanceof String) {
                processIncomingTopic((String) topicSpec, eventGraph, serviceNodeUUId,
                        brokers, consumerGroup, topicTags, schemaKey, event, documentationLinks);
            } else if (topicSpec instanceof Map) {
                String topicName = (String) ((Map<?, ?>) topicSpec).get("name");
                List<String> tags = (List<String>) ((Map<?, ?>) topicSpec).get("tags");
                if (tags != null) {
                    event.getTags().addAll(tags);
                    allTags.addAll(tags);
                }
                processIncomingTopic(topicName, eventGraph, serviceNodeUUId,
                        brokers, consumerGroup, topicTags, schemaKey, event, documentationLinks);
            }
        });
    }
    private static void processIncomingTopic(String topicSpec, EventGraphFacade eventGraph,
                                             UUID serviceNodeUUId,
                                             Map<String, NodeDTO.BrokerTypeEnum> brokers,
                                             Map<String, String> consumerGroup,
                                             Map<String, Set<String>> topicTags,
                                             String eventKey, EventDTO event,
                                             List<String> documentationLinks) {

        NodeDTO serviceNode = eventGraph.getNodeById(serviceNodeUUId);

        boolean isHttpNode = eventGraph.getNodes().stream()
                .anyMatch(n -> n.getType() == NodeDTO.TypeEnum.HTTP && topicSpec.equals(n.getName()));

        if (isHttpNode) {
            log.debug("Topic '{}' corresponds to an HTTP node. Skipping node and link creation.", topicSpec);
            return;
        }

        String[] split = topicSpec.split("/");
        String topic = topicSpec;
        NodeDTO.TypeEnum type = TOPIC;
        if (split.length == 2) {
            topic = split[1];
        }

        NodeDTO.BrokerTypeEnum brokerType = brokers.getOrDefault(topic, UNDEFINED);
        Set<String> curTopicEvTags = topicTags.getOrDefault(topic + eventKey, new HashSet<>());

        NodeDTO incomingTopic;
        // Merge behavior: if broker is UNDEFINED but there is an existing TOPIC with null brokerType,
        // upgrade that node to UNDEFINED instead of creating a duplicate
        if (brokerType == UNDEFINED) {
            final String topicNameForMerge = topic;
            NodeDTO existingNullBroker = eventGraph.getNodes().stream()
                    .filter(n -> n.getType() == TOPIC && topicNameForMerge.equals(n.getName()) && n.getBrokerType() == null)
                    .findFirst()
                    .orElse(null);
            if (existingNullBroker != null) {
                existingNullBroker.setBrokerType(UNDEFINED);
                if (existingNullBroker.getBelongsToGraph() == null) {
                    existingNullBroker.setBelongsToGraph(new ArrayList<>());
                }
                if (!existingNullBroker.getBelongsToGraph().contains(serviceNodeUUId)) {
                    existingNullBroker.getBelongsToGraph().add(serviceNodeUUId);
                }
                if (existingNullBroker.getTags() == null) {
                    existingNullBroker.setTags(new HashSet<>());
                }
                existingNullBroker.getTags().addAll(curTopicEvTags);
                if (documentationLinks != null && !documentationLinks.isEmpty()) {
                    if (existingNullBroker.getDocumentationFileLinks() == null) {
                        existingNullBroker.setDocumentationFileLinks(new HashSet<>());
                    }
                    existingNullBroker.getDocumentationFileLinks().addAll(documentationLinks);
                }
                eventGraph.updateNode(existingNullBroker);
                incomingTopic = existingNullBroker;
            } else {
                NodeDTO newTopic = new NodeDTO()
                        .id(UUID.randomUUID())
                        .name(topic)
                        .type(type)
                        .addBelongsToGraphItem(serviceNodeUUId)
                        .tags(new HashSet<>(curTopicEvTags))
                        .brokerType(brokerType);
                if (documentationLinks != null && !documentationLinks.isEmpty()) {
                    newTopic.setDocumentationFileLinks(new HashSet<>(documentationLinks));
                }
                if (!eventGraph.containsNode(topic, type, brokerType)) {
                    eventGraph.addNode(newTopic);
                }
                incomingTopic = eventGraph.getNode(topic, type, brokerType);
                if (incomingTopic == null) {
                    incomingTopic = newTopic;
                }
            }
        } else {
            NodeDTO newTopic = new NodeDTO()
                    .id(UUID.randomUUID())
                    .name(topic)
                    .type(type)
                    .addBelongsToGraphItem(serviceNodeUUId)
                    .tags(new HashSet<>(curTopicEvTags))
                    .brokerType(brokerType);

            if (documentationLinks != null && !documentationLinks.isEmpty()) {
                newTopic.setDocumentationFileLinks(new HashSet<>(documentationLinks));
            }

            if (!eventGraph.containsNode(topic, type, brokerType)) {
                eventGraph.addNode(newTopic);
                incomingTopic = newTopic;
            } else {
                NodeDTO existing = eventGraph.getNode(topic, type, brokerType);
                existing.getTags().addAll(curTopicEvTags);
                if (documentationLinks != null && !documentationLinks.isEmpty()) {
                    if (existing.getDocumentationFileLinks() == null) {
                        existing.setDocumentationFileLinks(new HashSet<>());
                    }
                    existing.getDocumentationFileLinks().addAll(documentationLinks);
                }
                incomingTopic = existing;
            }
        }

        String group = consumerGroup.get(topic);
        LinkDTO incomingLink = LinkDTO.builder()
                .id(UUID.randomUUID())
                .fromId(incomingTopic.getId())
                .toId(serviceNode.getId())
                .group(group)
                .eventId(event.getId())
                .tags(new HashSet<>(curTopicEvTags))
                .build();
        eventGraph.addLink(incomingLink);
    }

    private static String canonicalizeTopicSpec(String topicSpec) {
        if (topicSpec == null || topicSpec.isBlank()) {
            return topicSpec;
        }
        String[] split = topicSpec.split("/", 2);
        if (split.length == 2) {
            String brokerStr = split[0].trim();
            String topic = split[1];
            NodeDTO.BrokerTypeEnum brokerType;
            try {
                brokerType = NodeDTO.BrokerTypeEnum.valueOf(brokerStr.toUpperCase());
            } catch (IllegalArgumentException ex) {
                brokerType = UNDEFINED;
            }
            return brokerType.name() + "/" + topic;
        } else {
            return UNDEFINED.name() + "/" + split[0];
        }
    }

    private static void processOutgoingExtensions(Map<String, Object> extensions, String schemaKey,
                                                  EventGraphFacade eventGraph, UUID serviceNodeUUId,
                                                  Map<String, Set<String>> topicTags,
                                                  Set<String> allTags, EventDTO event) {
        log.debug("Processing x-outgoing for schema: {}", schemaKey);
        Map<String, Object> xOutgoing = (Map<String, Object>) extensions.get("x-outgoing");
        List topics = (List<String>) xOutgoing.get("topics");

        if (xOutgoing.containsKey("tags")) {
            List<?> rawTags = (List<?>) xOutgoing.get("tags");
            Set<String> outgoingTags = rawTags.stream()
                    .filter(Objects::nonNull)
                    .map(Object::toString)
                    .collect(Collectors.toSet());
            event.getTags().addAll(outgoingTags);
            allTags.addAll(outgoingTags);
        }

        topics.forEach(topicSpec -> {
            log.debug("Processing outgoing topic: {}", topicSpec);
            log.info(MessageHelper.getStaticMessage("axenapi.info.outgoing.topic", topicSpec, topicTags.get(topicSpec)));
            if (topicSpec instanceof String topic) {
                List<String> tags = new ArrayList<>();
                if (event != null && event.getTags() != null && !event.getTags().isEmpty()) {
                    tags.addAll(event.getTags());
                }
                computeOutgoing(topic, eventGraph.getNodeById(serviceNodeUUId),
                        eventGraph, event, tags);
            } else {
                Map<String, Object> topic = (Map<String, Object>) topicSpec;
                String topicName = (String) topic.get("name");
                List<String> tagsSet = (List<String>) topic.get("tags");
                allTags.addAll(tagsSet);
                NodeDTO serviceNode = eventGraph.getNodeById(serviceNodeUUId);
                if (serviceNode.getTags() == null) {
                    serviceNode.setTags(new HashSet<>());
                }
                serviceNode.getTags().addAll(tagsSet);
                computeOutgoing(topicName, serviceNode, eventGraph, event, tagsSet);
            }
        });
    }

    private static void processTopicLink(BrokerPathProcessor.BrokerPathInfo brokerInfo,
                                         EventGraphFacade eventGraph, UUID serviceNodeUUId,
                                         Map<String, NodeDTO.BrokerTypeEnum> brokers,
                                         Map<String, String> consumerGroup,
                                         Map<String, Set<String>> topicTags,
                                         List<String> documentationLinks,
                                         EventDTO linkEvent,
                                         UUID topicNodeIdOverride) {
        brokers.put(brokerInfo.getTopic(), brokerInfo.getBrokerType());

        if (brokerInfo.getBrokerType() == KAFKA && brokerInfo.getGroup() != null) {
            consumerGroup.put(brokerInfo.getTopic(), brokerInfo.getGroup());
        }

        NodeDTO serviceNode = eventGraph.getNodeById(serviceNodeUUId);

        boolean hasLink = false;
        if (linkEvent != null) {
            hasLink = eventGraph.getLinks().stream().anyMatch(link -> {
                NodeDTO from = eventGraph.getNodeById(link.getFromId());
                NodeDTO to = eventGraph.getNodeById(link.getToId());
                EventDTO event = eventGraph.getEventById(link.getEventId());
                return from.getName().equals(brokerInfo.getTopic()) &&
                        to.getName().equals(serviceNode.getName()) &&
                        event != null && event.getName().equals(brokerInfo.getEventName());
            });
        }

        if (!hasLink) {
            createTopicLink(brokerInfo, serviceNodeUUId,
                    topicTags, consumerGroup, linkEvent, serviceNode, eventGraph, documentationLinks, topicNodeIdOverride);
        }
    }

    private static void createTopicLink(BrokerPathProcessor.BrokerPathInfo brokerInfo,
                                        UUID serviceNodeUUId,
                                        Map<String, Set<String>> topicTags,
                                        Map<String, String> consumerGroup,
                                        EventDTO linkEvent, NodeDTO serviceNode,
                                        EventGraphFacade eventGraph,
                                        List<String> documentationLinks,
                                        UUID topicNodeIdOverride) {
        NodeDTO nodeTopic = eventGraph.getNode(brokerInfo.getTopic(), TOPIC, brokerInfo.getBrokerType());
        if (nodeTopic == null) {
            if (brokerInfo.getBrokerType() == UNDEFINED) {
                NodeDTO existingNullBroker = eventGraph.getNodes().stream()
                        .filter(n -> n.getType() == TOPIC && brokerInfo.getTopic().equals(n.getName()) && n.getBrokerType() == null)
                        .findFirst()
                        .orElse(null);
                if (existingNullBroker != null) {
                    existingNullBroker.setBrokerType(UNDEFINED);
                    if (existingNullBroker.getBelongsToGraph() == null) {
                        existingNullBroker.setBelongsToGraph(new ArrayList<>());
                    }
                    if (!existingNullBroker.getBelongsToGraph().contains(serviceNodeUUId)) {
                        existingNullBroker.getBelongsToGraph().add(serviceNodeUUId);
                    }
                    eventGraph.updateNode(existingNullBroker);
                    nodeTopic = existingNullBroker;
                }
            }
            if (nodeTopic == null) {
                Set<String> tags = Collections.emptySet();
                if (linkEvent != null) {
                    tags = topicTags.getOrDefault(brokerInfo.getTopic() + linkEvent.getName(), Collections.emptySet());
                }
                UUID nodeId = (topicNodeIdOverride != null) ? topicNodeIdOverride : UUID.randomUUID();
                nodeTopic = NodeDTO.builder()
                        .id(nodeId)
                        .type(TOPIC)
                        .brokerType(brokerInfo.getBrokerType())
                        .name(brokerInfo.getTopic())
                        .belongsToGraph(List.of(serviceNodeUUId))
                        .tags(tags)
                        .build();

                if (documentationLinks != null && !documentationLinks.isEmpty()) {
                    nodeTopic.setDocumentationFileLinks(new HashSet<>(documentationLinks));
                }

                eventGraph.addNode(nodeTopic);
            }
        }

        String group = consumerGroup.get(brokerInfo.getTopic());

        LinkDTO newLink = LinkDTO.builder()
                .id(UUID.randomUUID())
                .eventId(linkEvent != null ? linkEvent.getId() : null)
                .toId(serviceNode.getId())
                .fromId(nodeTopic.getId())
                .group(group)
                .build();
        eventGraph.addLink(newLink);
    }

    private static List<String> extractDocumentationLinks(PathItem pathItem) {
        if (pathItem.getExtensions() != null) {
            Object ext = pathItem.getExtensions().get("x-documentation-file-links");
            if (ext instanceof List<?>) {
                return ((List<?>) ext).stream()
                        .filter(e -> e instanceof String)
                        .map(String.class::cast)
                        .collect(Collectors.toList());
            }
        }
        return null;
    }

    private static void computeOutgoing(String topicSpec, NodeDTO serviceNode, EventGraphFacade eventGraph, EventDTO event, List<String> tags) {
        String[] split = topicSpec.split("/", 2);
        String topic;
        NodeDTO.BrokerTypeEnum brokerType = UNDEFINED;

        if (split.length == 2) {
            String brokerStr = split[0].trim();
            topic = split[1];
            try {
                brokerType = NodeDTO.BrokerTypeEnum.valueOf(brokerStr.toUpperCase());
            } catch (IllegalArgumentException e) {
                brokerType = UNDEFINED;
            }
        } else {
            topic = split[0];
        }

        String canonicalTopicName = brokerType.name() + "/" + topic;

        Set<String> tagSet = tags.stream()
                .filter(Objects::nonNull)
                .map(Object::toString)
                .collect(Collectors.toSet());

        NodeDTO.TypeEnum type = NodeDTO.TypeEnum.TOPIC;

        NodeDTO outgoingTopic = eventGraph.getNode(topic, type, brokerType);
        if (outgoingTopic == null && brokerType == UNDEFINED) {
            final String topicNameForMerge2 = topic;
            NodeDTO existingNullBroker = eventGraph.getNodes().stream()
                    .filter(n -> n.getType() == type && topicNameForMerge2.equals(n.getName()) && n.getBrokerType() == null)
                    .findFirst()
                    .orElse(null);
            if (existingNullBroker != null) {
                existingNullBroker.setBrokerType(UNDEFINED);
                if (existingNullBroker.getBelongsToGraph() == null) {
                    existingNullBroker.setBelongsToGraph(new ArrayList<>());
                }
                if (!existingNullBroker.getBelongsToGraph().contains(serviceNode.getId())) {
                    existingNullBroker.getBelongsToGraph().add(serviceNode.getId());
                }
                existingNullBroker.getTags().addAll(tagSet);
                eventGraph.updateNode(existingNullBroker);
                outgoingTopic = existingNullBroker;
            }
        }
        if (outgoingTopic == null) {
            outgoingTopic = new NodeDTO()
                    .id(UUID.randomUUID())
                    .name(topic)
                    .type(type)
                    .addBelongsToGraphItem(serviceNode.getId())
                    .tags(new HashSet<>(tagSet))
                    .brokerType(brokerType);
            eventGraph.addNode(outgoingTopic);
        } else {
            outgoingTopic.getTags().addAll(tagSet);
            eventGraph.updateNode(outgoingTopic);
        }

        if (serviceNode.getTags() == null) {
            serviceNode.setTags(new HashSet<>());
        }
        serviceNode.getTags().addAll(tagSet);
        eventGraph.updateNode(serviceNode);

        LinkDTO outgoingLink = new LinkDTO()
                .id(UUID.randomUUID())
                .fromId(serviceNode.getId())
                .toId(outgoingTopic.getId())
                .group(null)
                .eventId(event != null ? event.getId() : null)
                .tags(new HashSet<>(tagSet));
        eventGraph.addLink(outgoingLink);

        if (event != null) {
            event.getTags().addAll(tagSet);
        }

        log.debug("Computed outgoing link via '{}': service '{}' -> topic '{}' [{}], tags={}",
                canonicalTopicName, serviceNode.getName(), outgoingTopic.getName(), brokerType, tagSet);

    }

    /**
     * Заполняет новые поля HTTP нод для детального описания HTTP взаимодействия
     */
    private static void populateHttpFields(NodeDTO node, Operation operation, Components components) {
        try {
            System.out.println("=== POPULATE HTTP FIELDS START for node: " + node.getName() + " ===");
            log.info("Populating HTTP fields for node: {}", node.getName());

            HttpParametersDTO httpParams = createHttpParameters(operation);
            System.out.println("=== Created HTTP parameters: " + httpParams + " ===");
            log.info("Created HTTP parameters for node {}: {}", node.getName(), httpParams);
            node.setHttpParameters(httpParams);
            System.out.println("=== Set HTTP parameters on node ===");

            HttpRequestBodyDTO httpRequestBody = createHttpRequestBody(operation, components);
            log.debug("Created HTTP request body for node {}: {}", node.getName(), httpRequestBody);
            node.setHttpRequestBody(httpRequestBody);

            List<HttpResponseDTO> httpResponses = createHttpResponses(operation, components);
            log.debug("Created HTTP responses for node {}: {}", node.getName(), httpResponses);
            node.setHttpResponses(httpResponses);

            populateLegacyFields(node, operation, components);

            log.debug("Successfully populated HTTP fields for node: {}", node.getName());

        } catch (Exception e) {
            log.warn("Failed to populate HTTP fields for node {}: {}", node.getName(), e.getMessage(), e);
        }
    }

    private static HttpParametersDTO createHttpParameters(Operation operation) {
        HttpParametersDTO httpParams =
            new HttpParametersDTO();

        List<HttpParameterDTO> pathParams = new ArrayList<>();
        List<HttpParameterDTO> queryParams = new ArrayList<>();
        List<HttpParameterDTO> headerParams = new ArrayList<>();

        if (operation.getParameters() != null && !operation.getParameters().isEmpty()) {
            for (io.swagger.v3.oas.models.parameters.Parameter param : operation.getParameters()) {
                HttpParameterDTO httpParam =
                    new HttpParameterDTO();

                httpParam.setName(param.getName());
                httpParam.setDescription(param.getDescription());
                httpParam.setRequired(param.getRequired() != null ? param.getRequired() : false);

                if (param.getSchema() != null) {
                    String type = param.getSchema().getType();
                    if (type != null) {
                        try {
                            httpParam.setType(HttpParameterTypeEnum.fromValue(type));
                        } catch (Exception e) {
                            httpParam.setType(HttpParameterTypeEnum.STRING);
                        }
                    } else {
                        httpParam.setType(HttpParameterTypeEnum.STRING);
                    }

                    httpParam.setSchema(Json.pretty(param.getSchema()));
                } else {
                    httpParam.setType(HttpParameterTypeEnum.STRING);
                }

                if (param.getExample() != null) {
                    httpParam.setExample(param.getExample().toString());
                }

                switch (param.getIn()) {
                    case "path":
                        pathParams.add(httpParam);
                        break;
                    case "query":
                        queryParams.add(httpParam);
                        break;
                    case "header":
                        headerParams.add(httpParam);
                        break;
                }
            }
        }

        httpParams.setPathParameters(pathParams);
        httpParams.setQueryParameters(queryParams);
        httpParams.setHeaderParameters(headerParams);

        return httpParams;
    }

    private static HttpRequestBodyDTO createHttpRequestBody(Operation operation, Components components) {
        if (operation.getRequestBody() == null) {
            return null;
        }

        HttpRequestBodyDTO requestBody =
            new HttpRequestBodyDTO();

        requestBody.setDescription(operation.getRequestBody().getDescription());
        requestBody.setRequired(operation.getRequestBody().getRequired() != null ? operation.getRequestBody().getRequired() : false);

        List<HttpContentDTO> contentList = new ArrayList<>();

        if (operation.getRequestBody().getContent() != null) {
            for (Map.Entry<String, MediaType> entry : operation.getRequestBody().getContent().entrySet()) {
                HttpContentDTO content =
                    new HttpContentDTO();

                try {
                    content.setMediaType(HttpContentTypeEnum.fromValue(entry.getKey()));
                } catch (Exception e) {
                    continue;
                }

                MediaType mediaType = entry.getValue();

                if (mediaType.getExample() != null) {
                    content.setExample(Json.pretty(mediaType.getExample()));
                }

                content.setExamples(new ArrayList<>());

                fillBodyContent(content, mediaType);

                contentList.add(content);
            }
        }

        requestBody.setContent(contentList);
        return requestBody;
    }

    private static List<HttpResponseDTO> createHttpResponses(Operation operation, Components components) {
        if (operation.getResponses() == null || operation.getResponses().isEmpty()) {
            return new ArrayList<>();
        }

        List<HttpResponseDTO> responses = new ArrayList<>();

        for (Map.Entry<String, ApiResponse> entry : operation.getResponses().entrySet()) {
            HttpResponseDTO response =
                new HttpResponseDTO();

            try {
                response.setStatusCode(HttpStatusCodeEnum.fromValue(entry.getKey()));
            } catch (Exception e) {
                continue;
            }

            response.setDescription(entry.getValue().getDescription());
            response.setHeaders(new ArrayList<>());

            List<HttpContentDTO> contentList = new ArrayList<>();

            if (entry.getValue().getContent() != null) {
                for (Map.Entry<String, MediaType> contentEntry : entry.getValue().getContent().entrySet()) {
                    HttpContentDTO content =
                        new HttpContentDTO();

                    try {
                        content.setMediaType(HttpContentTypeEnum.fromValue(contentEntry.getKey()));
                    } catch (Exception e) {
                        continue;
                    }

                    MediaType mediaType = contentEntry.getValue();

                    if (mediaType.getExample() != null) {
                        content.setExample(Json.pretty(mediaType.getExample()));
                    }

                    content.setExamples(new ArrayList<>());

                    fillBodyContent(content, mediaType);

                    contentList.add(content);
                }
            }

            response.setContent(contentList);
            responses.add(response);
        }

        return responses;
    }

    private static void fillBodyContent(HttpContentDTO content, MediaType mediaType) {
        var factory = bodyFactoryByType.getOrDefault(
            content.getMediaType(),
            OpenAPIProcessor::prepareDefaultContentBody
        );
        
        content.setBody(factory.apply(content.getMediaType(), mediaType));
    }
    
    private static final String STRING_TYPE = "string";
    private static final String ARRAY_TYPE = "array";
    private static final String BINARY_FORMAT = "binary";
    
    private static HttpContentBody prepareMultipartContentBody(HttpContentTypeEnum type, MediaType mediaType) {
        var content = new HttpContentBodyMultipart();
        content.setType(type.toString());

        if (!CollectionUtils.isEmpty(mediaType.getSchema().getProperties())) {
            Map<String, Schema> props = mediaType.getSchema().getProperties();
            
            var filesMap = props.entrySet()
                .stream()
                .filter(e -> !OpenApiHelper.EVENT_FIELD_NAME.equals(e.getKey()))
                .filter(e -> e.getValue() != null)
                .map(e -> {
                    HttpContentBodyMultipart.InnerEnum res = null;

                    if (ARRAY_TYPE.equals(e.getValue().getType())) {
                        res = HttpContentBodyMultipart.InnerEnum.LIST;

                        if (!STRING_TYPE.equals(e.getValue().getItems().getType())) {
                            throw new IllegalArgumentException("Передан не поддерживаемый тип свойства для элементов списка %s: %s, ожидается (string)".formatted(e.getKey(), e.getValue().getType()));
                        }

                        if (!BINARY_FORMAT.equals(e.getValue().getItems().getFormat())) {
                            throw new IllegalArgumentException("Передан не поддерживаемый формат свойства для элементов списка %s: %s, ожидается (binary)".formatted(e.getKey(), e.getValue().getType()));
                        }
                    } else if (STRING_TYPE.equals(e.getValue().getType())) {
                        if (!BINARY_FORMAT.equals(e.getValue().getFormat())) {
                            throw new IllegalArgumentException("Передан не поддерживаемый формат свойства %s: %s, ожидается (binary)".formatted(e.getKey(), e.getValue().getFormat()));
                        }

                        res = HttpContentBodyMultipart.InnerEnum.SINGLE;
                    }
                    
                    if (res == null) {
                        throw new IllegalArgumentException("Передан не поддерживаемый тип свойства %s: %s, ожидается (string|array)".formatted(e.getKey(), e.getValue().getType()));
                    }
                    
                    return Map.entry(e.getKey(), res);
                })
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

            content.setFiles(filesMap);
        }

        return content;
    }
    
    private static HttpContentBody prepareDefaultContentBody(HttpContentTypeEnum type, MediaType mediaType) {
        try {
            var map = Map.of(
                "content", Map.of(
                    type.toString(),
                    mediaType
                )
            );
            var contentStr = jsonMapper.writeValueAsString(map);
            return new HttpContentBodyDefault(
                type.toString(),
                contentStr,
                // todo: получать инфомрацию о формате из вызывающей подсистемы
                HttpContentBodyDefault.FormatEnum.JSON
            );
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }

    private static void populateLegacyFields(NodeDTO node, Operation operation, Components components) {

        if (operation.getRequestBody() != null && operation.getRequestBody().getContent() != null) {
            for (MediaType mediaType : operation.getRequestBody().getContent().values()) {
                if (mediaType.getSchema() != null) {
                    node.setRequestBody(Json.pretty(mediaType.getSchema()));
                    break;
                }
            }
        }

        if (operation.getResponses() != null && !operation.getResponses().isEmpty()) {
            Map<String, Object> allResponses = new HashMap<>();

            for (Map.Entry<String, ApiResponse> entry : operation.getResponses().entrySet()) {
                Map<String, Object> responseData = new HashMap<>();
                responseData.put("description", entry.getValue().getDescription());

                if (entry.getValue().getContent() != null) {
                    Map<String, Object> content = new HashMap<>();
                    for (Map.Entry<String, MediaType> contentEntry : entry.getValue().getContent().entrySet()) {
                        Map<String, Object> mediaData = new HashMap<>();
                        if (contentEntry.getValue().getSchema() != null) {
                            try {
                                mediaData.put("schema", Json.mapper().readValue(Json.pretty(contentEntry.getValue().getSchema()), Object.class));
                            } catch (Exception e) {
                                mediaData.put("schema", Json.pretty(contentEntry.getValue().getSchema()));
                            }
                        }
                        if (contentEntry.getValue().getExample() != null) {
                            mediaData.put("example", contentEntry.getValue().getExample());
                        }
                        content.put(contentEntry.getKey(), mediaData);
                    }
                    responseData.put("content", content);
                }

                allResponses.put(entry.getKey(), responseData);
            }

            try {
                node.setResponseBody(Json.pretty(allResponses));
            } catch (Exception e) {
                log.warn("Failed to serialize response body for node {}: {}", node.getName(), e.getMessage());
            }
        }
    }

    private static String extractSchemaRefNameFromJson(String schemaJson) {
        if (schemaJson == null) return null;
        try {
            java.util.regex.Pattern p = java.util.regex.Pattern.compile("#/components/schemas/([A-Za-z0-9_.\\-]+)");
            java.util.regex.Matcher m = p.matcher(schemaJson);
            if (m.find()) {
                return m.group(1);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static Set<String> extractAllSchemaRefNamesFromJson(String json) {
        Set<String> names = new HashSet<>();
        if (json == null) return names;
        try {
            java.util.regex.Pattern p = java.util.regex.Pattern.compile("#/components/schemas/([A-Za-z0-9_.\\-]+)");
            java.util.regex.Matcher m = p.matcher(json);
            while (m.find()) {
                names.add(m.group(1));
            }
        } catch (Exception ignored) {}
        return names;
    }

    /**
     * Пост-обработка для установки usageContext событий на основе их использования в графе
     */
    public static void postProcessUsageContext(EventGraphFacade eventGraph) {
        log.info("Starting post-processing to set usageContext for events");

        Set<UUID> httpEventIds = new HashSet<>();
        Set<UUID> asyncEventIds = new HashSet<>();

        for (LinkDTO link : eventGraph.getLinks()) {
            if (link.getEventId() == null) {
                continue;
            }

            NodeDTO fromNode = eventGraph.getNodeById(link.getFromId());
            NodeDTO toNode = eventGraph.getNodeById(link.getToId());

            if (fromNode == null || toNode == null) {
                continue;
            }

            boolean isHttpContext = (fromNode.getType() == NodeDTO.TypeEnum.HTTP) ||
                    (toNode.getType() == NodeDTO.TypeEnum.HTTP);

            boolean isAsyncContext = (fromNode.getType() == NodeDTO.TypeEnum.TOPIC) ||
                    (toNode.getType() == NodeDTO.TypeEnum.TOPIC);

            if (isHttpContext) {
                httpEventIds.add(link.getEventId());
                log.debug("Event {} marked as HTTP context via link", link.getEventId());
            }

            if (isAsyncContext) {
                asyncEventIds.add(link.getEventId());
                log.debug("Event {} marked as ASYNC context via link", link.getEventId());
            }
        }

        Map<String, UUID> eventNameToId = new HashMap<>();
        for (EventDTO e : eventGraph.eventGraph().getEvents()) {
            eventNameToId.put(e.getName(), e.getId());
        }
        for (NodeDTO node : eventGraph.getNodes()) {
            if (node.getType() == NodeDTO.TypeEnum.HTTP) {
                if (node.getHttpRequestBody() != null && node.getHttpRequestBody().getContent() != null && node.getRequestBody() != null) {
                    try {
                        var req = node.getHttpRequestBody();
                        java.util.regex.Pattern p = java.util.regex.Pattern.compile("#/components/schemas/([A-Za-z0-9_.\\-]+)");
                        java.util.regex.Matcher m = p.matcher(node.getRequestBody());
                        String ref = m.find() ? m.group(1) : null;
                        if (ref != null) {
                            UUID id = eventNameToId.get(ref);
                            if (id != null) {
                                httpEventIds.add(id);
                                for (HttpContentDTO c : node.getHttpRequestBody().getContent()) {
                                    if (c.getBody() != null) {
                                        if (c.getBody() instanceof HttpContentBodyEventReference body) {
                                            body.setEventId(id);
                                        } else if (c.getBody() instanceof HttpContentBodyMultipart body) {
                                            body.setEventId(id);
                                        }
                                    }
                                    // todo: deprecated
                                    c.setEventId(id);
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                }
                if (node.getHttpResponses() != null && node.getResponseBody() != null) {
                    try {
                        ObjectMapper mapper = Json.mapper();
                        Map<String, Object> allResponses = mapper.readValue(node.getResponseBody(), Map.class);
                        for (HttpResponseDTO r : node.getHttpResponses()) {
                            Object respObj = allResponses.get(r.getStatusCode().getValue());
                            if (!(respObj instanceof Map)) continue;
                            Map respMap = (Map) respObj;
                            Object contentObj = respMap.get("content");
                            if (!(contentObj instanceof Map)) continue;
                            Map contentMap = (Map) contentObj;
                            Object appJsonObj = contentMap.get("application/json");
                            if (!(appJsonObj instanceof Map)) continue;
                            Map appJsonMap = (Map) appJsonObj;
                            Object schemaObj = appJsonMap.get("schema");
                            if (schemaObj == null) continue;
                            String schemaJson = Json.pretty(schemaObj);
                            String ref = extractSchemaRefNameFromJson(schemaJson);
                            if (ref != null) {
                                UUID id = eventNameToId.get(ref);
                                if (id != null) {
                                    httpEventIds.add(id);
                                    if (r.getContent() != null) {
                                        for (HttpContentDTO c : r.getContent()) {
                                            if (c.getBody() != null) {
                                                if (c.getBody() instanceof HttpContentBodyEventReference body) {
                                                    body.setEventId(id);
                                                } else if (c.getBody() instanceof HttpContentBodyMultipart body) {
                                                    body.setEventId(id);
                                                }
                                            }
                                            // todo: deprecated
                                            c.setEventId(id);
                                        }
                                    }
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                }
                if (node.getRequestBody() != null) {
                    for (String ref : extractAllSchemaRefNamesFromJson(node.getRequestBody())) {
                        UUID id = eventNameToId.get(ref);
                        if (id != null) httpEventIds.add(id);
                    }
                }
                if (node.getResponseBody() != null) {
                    for (String ref : extractAllSchemaRefNamesFromJson(node.getResponseBody())) {
                        UUID id = eventNameToId.get(ref);
                        if (id != null) httpEventIds.add(id);
                    }
                }
            }
        }

        for (EventDTO event : eventGraph.eventGraph().getEvents()) {
            Set<EventUsageContextEnum> usageContext = new HashSet<>();

            if (httpEventIds.contains(event.getId())) {
                usageContext.add(EventUsageContextEnum.HTTP);
                log.debug("Event '{}' marked as HTTP context via link", event.getName());
            }

            if (asyncEventIds.contains(event.getId())) {
                usageContext.add(EventUsageContextEnum.ASYNC_MESSAGING);
                log.debug("Event '{}' marked as ASYNC context via link", event.getName());
            }

            event.setUsageContext(usageContext);
            log.debug("Set usageContext for event '{}': {}", event.getName(), usageContext);
        }

        log.info("Completed post-processing usageContext for {} events", eventGraph.eventGraph().getEvents().size());
    }

}