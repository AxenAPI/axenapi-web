package pro.axenix_innovation.axenapi.web.util.openapi.generator;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.v3.oas.models.OpenAPI;
import lombok.extern.slf4j.Slf4j;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.util.*;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_NODE_NOT_FOUND;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_SKIPPING_LINK;

@Slf4j
public class OpenApiGeneratorFacade {

    private static final ServiceOpenApiGenerator serviceOpenApiGenerator = new ServiceOpenApiGenerator();
    private static final TopicToServiceLinkProcessor topicToServiceLinkProcessor = new TopicToServiceLinkProcessor();
    private static final ServiceToTopicLinkProcessor serviceToTopicLinkProcessor = new ServiceToTopicLinkProcessor();
    private static final HttpToServiceLinkProcessor httpToServiceLinkProcessor = new HttpToServiceLinkProcessor();

    public static Map<String, OpenAPI> getOpenAPISpecifications(EventGraphFacade eventGraph) throws JsonProcessingException {
        logGraphInfo(eventGraph);

        Map<String, OpenAPI> openAPIMap = serviceOpenApiGenerator.createOpenAPIMap(eventGraph);

        Map<UUID, String> idToName = new HashMap<>();
        if (eventGraph.getEvents() != null) {
            for (EventDTO e : eventGraph.getEvents()) {
                if (e.getId() != null && e.getName() != null) {
                    idToName.put(e.getId(), e.getName());
                }
            }
        }
        OpenApiHelper.setEventIdToName(idToName);

        Map<UUID, Set<UUID>> serviceToEventIds = new HashMap<>();
        for (LinkDTO link : eventGraph.getLinks()) {
            NodeDTO toNode = eventGraph.getNodeById(link.getToId());
            if (toNode != null && toNode.getType() == NodeDTO.TypeEnum.SERVICE) {
                if (link.getEventId() != null) {
                    serviceToEventIds.computeIfAbsent(toNode.getId(), k -> new HashSet<>())
                            .add(link.getEventId());
                }

                NodeDTO fromNode = eventGraph.getNodeById(link.getFromId());
                
                // для http узлов, используемых в контрактах сервисов необходимо собрать ссылки на события из запроса и ответа
                if (fromNode != null && fromNode.getType() == NodeDTO.TypeEnum.HTTP) {

                    // собираем события из запроса
                    if (fromNode.getHttpRequestBody() != null) {
                        if (fromNode.getHttpRequestBody().getContent() != null) {
                            for (var content : fromNode.getHttpRequestBody().getContent()) {
                                UUID eventId = content.getEventId();
                                
                                if (content.getBody() instanceof HttpContentBodyEventReference ref) {
                                    eventId = ref.getEventId();
                                }

                                if (content.getBody() instanceof HttpContentBodyMultipart ref) {
                                    eventId = ref.getEventId();
                                }

                                serviceToEventIds.computeIfAbsent(toNode.getId(), k -> new HashSet<>())
                                    .add(eventId);
                            }
                        }
                    }
                    
                    // отбираем события из ответов
                    if (fromNode.getHttpResponses() != null) {
                        for (var resp : fromNode.getHttpResponses()) {
                            if (resp.getContent() != null) {
                                for (var content : resp.getContent()) {
                                    UUID eventId = content.getEventId();
                                    
                                    if (content.getBody() instanceof HttpContentBodyEventReference ref) {
                                        eventId = ref.getEventId();
                                    }

                                    serviceToEventIds.computeIfAbsent(toNode.getId(), k -> new HashSet<>())
                                        .add(eventId);
                                }
                            }
                        }
                    }
                }
            }
        }

        for (Map.Entry<String, OpenAPI> entry : openAPIMap.entrySet()) {
            String serviceName = entry.getKey();
            OpenAPI openAPI = entry.getValue();

            NodeDTO serviceNode = eventGraph.getNodes().stream()
                    .filter(n -> n.getName().equals(serviceName) && n.getType() == NodeDTO.TypeEnum.SERVICE)
                    .findFirst()
                    .orElse(null);

            if (serviceNode == null) continue;
            
            Set<UUID> eventIds = serviceToEventIds.getOrDefault(serviceNode.getId(), Set.of());

            OpenApiHelper.ensureComponents(openAPI);
            
            // заполнение OpenApi компонентов событиями, участвующими в контрактах с сервисами
            for (UUID eventId : eventIds) {
                EventDTO event = eventGraph.getEventById(eventId);
                if (event != null) {
                    OpenApiHelper.getOrCreateSchema(openAPI, event);
                }
            }
        }

        processLinks(eventGraph, openAPIMap);

        populateServiceTopics(eventGraph, openAPIMap);

        log.info(MessageHelper.getStaticMessage("axenapi.info.finish.create.open.api.spec.service", openAPIMap.size()));
        return openAPIMap;
    }

    public static OpenAPI getOpenAPISpecByServiceId(EventGraphFacade eventGraph, UUID serviceID) throws JsonProcessingException {
        NodeDTO nodeById = eventGraph.getNodeById(serviceID);
        if(nodeById == null) {
            log.warn(MessageHelper.getStaticMessage(WARN_NODE_NOT_FOUND, serviceID));
            return null;
        }
        String name = nodeById.getName();
        Map<String, OpenAPI> openAPISpecifications = getOpenAPISpecifications(eventGraph);
        return openAPISpecifications.get(name);
    }

    private static void logGraphInfo(EventGraphFacade eventGraph) {
        log.info(MessageHelper.getStaticMessage("axenapi.info.received.graph.nodes.links",
                eventGraph.getNodes().size(),
                eventGraph.getLinks().size()
        ));

        if (log.isDebugEnabled()) {
            for (NodeDTO node : eventGraph.getNodes()) {
                log.debug("Node: id={}, name='{}', type={}, brokerType={}",
                        node.getId(), node.getName(), node.getType(), node.getBrokerType());
            }
            for (LinkDTO link : eventGraph.getLinks()) {
                log.debug("Link: id={}, fromId={}, toId={}, eventId={}, group={}",
                        link.getId(), link.getFromId(), link.getToId(), link.getEventId(), link.getGroup());
            }
        }
    }

    private static void processLinks(EventGraphFacade eventGraph, Map<String, OpenAPI> openAPIMap) throws JsonProcessingException {
        Map<String, EventDTO> urlToEvent = new HashMap<>();
        for (LinkDTO link : eventGraph.getLinks()) {
            NodeDTO fromNode = eventGraph.getNodeById(link.getFromId());
            if (fromNode != null && fromNode.getType() == NodeDTO.TypeEnum.HTTP) {
                EventDTO event = eventGraph.getEventById(link.getEventId());
                urlToEvent.putIfAbsent(fromNode.getNodeUrl(), event);
            }
        }

        for (LinkDTO link : eventGraph.getLinks()) {
            NodeDTO toNode = eventGraph.getNodeById(link.getToId());
            NodeDTO fromNode = eventGraph.getNodeById(link.getFromId());
            EventDTO event = eventGraph.getEventById(link.getEventId());

            if (toNode == null || fromNode == null) {
                log.warn(MessageHelper.getStaticMessage(WARN_SKIPPING_LINK, link.getToId(), link.getFromId(), link.getEventId()));
                continue;
            }

            // TOPIC → SERVICE
            if (toNode.getType() == NodeDTO.TypeEnum.SERVICE && fromNode.getType() == NodeDTO.TypeEnum.TOPIC) {
                topicToServiceLinkProcessor.process(openAPIMap, link, toNode, fromNode, event);
            }

            // SERVICE → TOPIC
            if (fromNode.getType() == NodeDTO.TypeEnum.SERVICE && toNode.getType() == NodeDTO.TypeEnum.TOPIC) {
                serviceToTopicLinkProcessor.process(openAPIMap, link, fromNode, toNode, event);
            }

            // HTTP → SERVICE
            if (toNode.getType() == NodeDTO.TypeEnum.SERVICE && fromNode.getType() == NodeDTO.TypeEnum.HTTP) {
                EventDTO eventForHttp = urlToEvent.get(fromNode.getNodeUrl());
                if (eventForHttp != null) {
                    if (fromNode.getHttpResponses() != null) {
                        for (var resp : fromNode.getHttpResponses()) {
                            if (resp.getContent() != null) {
                                for (var content : resp.getContent()) {
                                    content.setEventId(eventForHttp.getId());
                                }
                            }
                        }
                    }
                }
                httpToServiceLinkProcessor.process(openAPIMap, link, toNode, fromNode, eventForHttp);
            }

        }
    }

    private static void populateServiceTopics(EventGraphFacade eventGraph, Map<String, OpenAPI> openAPIMap) {
        for (NodeDTO serviceNode : eventGraph.getNodes()) {
            if (serviceNode.getType() != NodeDTO.TypeEnum.SERVICE) continue;

            OpenAPI openAPI = openAPIMap.get(serviceNode.getName());
            if (openAPI == null) continue;

            Map<String, List<UUID>> serviceTopics = new LinkedHashMap<>();

            for (LinkDTO link : eventGraph.getLinks()) {
                NodeDTO from = eventGraph.getNodeById(link.getFromId());
                NodeDTO to = eventGraph.getNodeById(link.getToId());

                boolean involvesService = (from != null && from.getId().equals(serviceNode.getId()) && to != null && to.getType() == NodeDTO.TypeEnum.TOPIC) ||
                        (to != null && to.getId().equals(serviceNode.getId()) && from != null && from.getType() == NodeDTO.TypeEnum.TOPIC);

                if (!involvesService) continue;

                NodeDTO topicNode = (from != null && from.getType() == NodeDTO.TypeEnum.TOPIC) ? from : to;
                if (topicNode == null || topicNode.getRelatedPages() == null || topicNode.getRelatedPages().isEmpty()) continue;

                String key = (topicNode.getBrokerType() != null ? topicNode.getBrokerType().name() : "UNDEFINED") + "/" + topicNode.getName();
                serviceTopics.computeIfAbsent(key, k -> new ArrayList<>())
                        .addAll(topicNode.getRelatedPages());
            }

            if (!serviceTopics.isEmpty()) {
                openAPI.getInfo().addExtension("x-service-topics", serviceTopics);
            }
        }
    }
}