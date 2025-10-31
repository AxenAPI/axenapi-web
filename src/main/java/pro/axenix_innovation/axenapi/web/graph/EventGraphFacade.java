package pro.axenix_innovation.axenapi.web.graph;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.util.Strings;
import org.springframework.util.CollectionUtils;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.FAIL_FIND_NODES_FOR_LINK;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.FAIL_FIND_NODES_FOR_LINK_G2;

@Slf4j
public record EventGraphFacade(EventGraphDTO eventGraph) {


    public void setName(String title) {
        eventGraph.setName(title);
    }

    public void addNode(NodeDTO serviceNode) {
        //null safety
        if (serviceNode == null && eventGraph.getNodes() != null) {
            return;
        }
        eventGraph.getNodes().add(serviceNode);
    }

    public EventDTO getEvent(String schemaName) {
        if (eventGraph.getEvents() == null) {
            return null;
        }
        return eventGraph.getEvents()
                .stream()
                .filter(e -> e.getName().equals(schemaName))
                .findFirst().orElse(null);
    }

    public void addEvent(EventDTO event) {
        eventGraph.addEventsItem(event);
    }

    public boolean containsNode(String nodeName, NodeDTO.TypeEnum nodeType, NodeDTO.BrokerTypeEnum brokerType) {
        return eventGraph.getNodes().stream()
                .anyMatch(node -> node.getName().equals(nodeName) &&
                        node.getType() == nodeType &&
                        node.getBrokerType() == brokerType);
    }


    public NodeDTO getNode(String topic, NodeDTO.TypeEnum typeEnum) {
        return eventGraph.getNodes().stream()
                .filter(node -> node.getName().equals(topic) && node.getType() == typeEnum)
                .findFirst().orElse(null);
    }

    public void addLink(LinkDTO incomingLink) {
        eventGraph.addLinksItem(incomingLink);
    }

    public static EventGraphDTO merge(EventGraphDTO g1, EventGraphDTO g2, MessageHelper messageHelper) {
        if (g1 == null) {
            log.info(messageHelper.getMessage("axenapi.info.graph.1.null.return.2"));
            return g2;
        }
        if (g2 == null) {
            log.info(messageHelper.getMessage("axenapi.info.graph.2.null.return.1"));
            return g1;
        }

        log.info(messageHelper.getMessage("axenapi.info.merging.two.graph"));
        EventGraphDTO merged = new EventGraphDTO();
        EventGraphFacade mergedFacade = new EventGraphFacade(merged);
        mergedFacade.addAllTagsInGraph(g1.getTags());
        mergedFacade.addAllTagsInGraph(g2.getTags());
        if (!Strings.isBlank(g2.getName())) {
            if(!Strings.isBlank(g1.getName())) {
                if(!g1.getName().contains(g2.getName())) {
                    merged.setName(g1.getName() + "&" + g2.getName());
                } else {
                    merged.setName(g1.getName());
                }
            } else {
                merged.setName(g2.getName());
            }
        } else {
            merged.setName(g1.getName());
        }

        log.info(messageHelper.getMessage("axenapi.info.add.node.from.graph"));
        g1.getNodes().forEach(node -> {
            log.debug("Adding node: {}", node.getName());
            log.debug("Node tags: {}", node.getTags());
            merged.addNodesItem(NodeDTO.builder()
                    .id(node.getId())
                    .name(node.getName())
                    .brokerType(node.getBrokerType())
                    .type(node.getType())
                    .belongsToGraph(new ArrayList<>(node.getBelongsToGraph()))
                    .tags(new HashSet<>(node.getTags()))
                    .methodType(node.getMethodType())
                    .requestBody(node.getRequestBody())
                    .nodeUrl(node.getNodeUrl())
                    .nodeDescription(node.getNodeDescription())
                    .documentationFileLinks(node.getDocumentationFileLinks() != null
                            ? new HashSet<>(node.getDocumentationFileLinks())
                            : null)
                    .httpParameters(node.getHttpParameters())
                    .httpRequestBody(node.getHttpRequestBody())
                    .httpResponses(node.getHttpResponses() != null
                            ? new ArrayList<>(node.getHttpResponses())
                            : null)
                    .build());
        });

        log.info(messageHelper.getMessage("axenapi.info.process.node.from.graph.2"));
        g2.getNodes().forEach(n -> {
            NodeDTO existingNode = merged.getNodes().stream()
                    .filter(node ->
                            node.getType() == n.getType() &&
                                    node.getName().equals(n.getName()) &&
                                    node.getBrokerType() == n.getBrokerType())
                    .findFirst().orElse(null);

            if (existingNode != null) {
                log.debug("Found existing node: {}", existingNode.getName());
                existingNode.getBelongsToGraph().addAll(n.getBelongsToGraph());
                existingNode.getTags().addAll(n.getTags());

                // Merge HTTP fields if they exist in the new node but not in existing
                if (existingNode.getHttpParameters() == null && n.getHttpParameters() != null) {
                    existingNode.setHttpParameters(n.getHttpParameters());
                }
                if (existingNode.getHttpRequestBody() == null && n.getHttpRequestBody() != null) {
                    existingNode.setHttpRequestBody(n.getHttpRequestBody());
                }
                if ((existingNode.getHttpResponses() == null || existingNode.getHttpResponses().isEmpty())
                        && n.getHttpResponses() != null && !n.getHttpResponses().isEmpty()) {
                    existingNode.setHttpResponses(new ArrayList<>(n.getHttpResponses()));
                }
            } else {
                // Special merge rule: if incoming node has brokerType UNDEFINED and there is
                // an existing node with the same name/type and null brokerType, upgrade it.
                NodeDTO nullBrokerNode = null;
                if (n.getBrokerType() == NodeDTO.BrokerTypeEnum.UNDEFINED) {
                    nullBrokerNode = merged.getNodes().stream()
                            .filter(node -> node.getType() == n.getType()
                                    && node.getName().equals(n.getName())
                                    && node.getBrokerType() == null)
                            .findFirst()
                            .orElse(null);
                }
                if (nullBrokerNode != null) {
                    log.debug("Upgrading existing null-broker topic '{}' to UNDEFINED", nullBrokerNode.getName());
                    nullBrokerNode.setBrokerType(NodeDTO.BrokerTypeEnum.UNDEFINED);
                    nullBrokerNode.getBelongsToGraph().addAll(n.getBelongsToGraph());
                    if (nullBrokerNode.getTags() == null) {
                        nullBrokerNode.setTags(new HashSet<>());
                    }
                    nullBrokerNode.getTags().addAll(n.getTags());
                    // Merge HTTP fields if needed
                    if (nullBrokerNode.getHttpParameters() == null && n.getHttpParameters() != null) {
                        nullBrokerNode.setHttpParameters(n.getHttpParameters());
                    }
                    if (nullBrokerNode.getHttpRequestBody() == null && n.getHttpRequestBody() != null) {
                        nullBrokerNode.setHttpRequestBody(n.getHttpRequestBody());
                    }
                    if ((nullBrokerNode.getHttpResponses() == null || nullBrokerNode.getHttpResponses().isEmpty())
                            && n.getHttpResponses() != null && !n.getHttpResponses().isEmpty()) {
                        nullBrokerNode.setHttpResponses(new ArrayList<>(n.getHttpResponses()));
                    }
                } else {
                    log.debug("No existing node found, adding new node: {}", n.getName());
                    merged.addNodesItem(NodeDTO.builder()
                            .id(n.getId())
                            .name(n.getName())
                            .brokerType(n.getBrokerType())
                            .type(n.getType())
                            .belongsToGraph(new ArrayList<>(n.getBelongsToGraph()))
                            .tags(new HashSet<>(n.getTags()))
                            .methodType(n.getMethodType())
                            .requestBody(n.getRequestBody())
                            .nodeUrl(n.getNodeUrl())
                            .nodeDescription(n.getNodeDescription())
                            .documentationFileLinks(n.getDocumentationFileLinks() != null
                                    ? new HashSet<>(n.getDocumentationFileLinks())
                                    : null)
                            .httpParameters(n.getHttpParameters())
                            .httpRequestBody(n.getHttpRequestBody())
                            .httpResponses(n.getHttpResponses() != null
                                    ? new ArrayList<>(n.getHttpResponses())
                                    : null)
                            .build());
                }
            }
        });


        log.info(messageHelper.getMessage("axenapi.info.merge.events.both.graph"));
        g1.getEvents().forEach(( event) -> {
            log.debug("Adding event with ID {}: {}", event.getId(), event.getName());
            log.debug("Event tags: {}", event.getTags());
            EventDTO eventDTOMerged = merged.getEvents().stream().filter(e -> e.getName().equals(event.getName())).findFirst().orElse(null);
            if (eventDTOMerged != null) {
                log.debug("Event with name {} already exists in merged graph.", event.getName());
                eventDTOMerged.getTags().addAll(event.getTags());
                // Обновляем описание, если оно отсутствует в существующем событии
                if (eventDTOMerged.getEventDescription() == null && event.getEventDescription() != null) {
                    eventDTOMerged.setEventDescription(event.getEventDescription());
                }
                // Обновляем тип события, если он отсутствует
                if (eventDTOMerged.getEventType() == null && event.getEventType() != null) {
                    eventDTOMerged.setEventType(event.getEventType());
                }
                // Обновляем контекст использования
                if (eventDTOMerged.getUsageContext() == null && event.getUsageContext() != null) {
                    eventDTOMerged.setUsageContext(new HashSet<>(event.getUsageContext()));
                }
                // Мержим ссылки на файлы документации
                if ((eventDTOMerged.getDocumentationFileLinks() == null || eventDTOMerged.getDocumentationFileLinks().isEmpty())
                        && event.getDocumentationFileLinks() != null && !event.getDocumentationFileLinks().isEmpty()) {
                    eventDTOMerged.setDocumentationFileLinks(new ArrayList<>(event.getDocumentationFileLinks()));
                } else if (event.getDocumentationFileLinks() != null && !event.getDocumentationFileLinks().isEmpty()) {
                    Set<String> mergedLinks = new LinkedHashSet<>(Optional.ofNullable(eventDTOMerged.getDocumentationFileLinks()).orElseGet(ArrayList::new));
                    mergedLinks.addAll(event.getDocumentationFileLinks());
                    eventDTOMerged.setDocumentationFileLinks(new ArrayList<>(mergedLinks));
                }
                log.debug("Merged event tags: {}", eventDTOMerged.getTags());
            } else {
                merged.addEventsItem(EventDTO.builder()
                        .id(event.getId())
                        .name(event.getName())
                        .schema(event.getSchema())
                        .eventDescription(event.getEventDescription())
                        .eventType(event.getEventType())
                        .usageContext(event.getUsageContext() != null ? new HashSet<>(event.getUsageContext()) : null)
                        .tags(new HashSet<>(event.getTags()))
                        .documentationFileLinks(event.getDocumentationFileLinks() != null ? new ArrayList<>(event.getDocumentationFileLinks()) : null)
                        .build());
            }
        });
        g2.getEvents().forEach((event) -> {
            log.debug("Adding event with ID {}: {}", event.getId(), event.getName());
            log.debug("Event tags: {}", event.getTags());
            EventDTO eventDTOMerged = merged.getEvents().stream().filter(e -> e.getName().equals(event.getName())).findFirst().orElse(null);
            if (eventDTOMerged != null) {
                log.debug("Event with name {} already exists in merged graph.", event.getName());
                eventDTOMerged.getTags().addAll(event.getTags());
                // Обновляем описание, если оно отсутствует в существующем событии
                if (eventDTOMerged.getEventDescription() == null && event.getEventDescription() != null) {
                    eventDTOMerged.setEventDescription(event.getEventDescription());
                }
                // Обновляем тип события, если он отсутствует
                if (eventDTOMerged.getEventType() == null && event.getEventType() != null) {
                    eventDTOMerged.setEventType(event.getEventType());
                }
                // Обновляем контекст использования
                if (eventDTOMerged.getUsageContext() == null && event.getUsageContext() != null) {
                    eventDTOMerged.setUsageContext(new HashSet<>(event.getUsageContext()));
                }
                // Мержим ��сылки на файлы документации
                if ((eventDTOMerged.getDocumentationFileLinks() == null || eventDTOMerged.getDocumentationFileLinks().isEmpty())
                        && event.getDocumentationFileLinks() != null && !event.getDocumentationFileLinks().isEmpty()) {
                    eventDTOMerged.setDocumentationFileLinks(new ArrayList<>(event.getDocumentationFileLinks()));
                } else if (event.getDocumentationFileLinks() != null && !event.getDocumentationFileLinks().isEmpty()) {
                    Set<String> mergedLinks = new LinkedHashSet<>(Optional.ofNullable(eventDTOMerged.getDocumentationFileLinks()).orElseGet(ArrayList::new));
                    mergedLinks.addAll(event.getDocumentationFileLinks());
                    eventDTOMerged.setDocumentationFileLinks(new ArrayList<>(mergedLinks));
                }
                log.debug("Merged event tags: {}", eventDTOMerged.getTags());
            } else {
                merged.addEventsItem(EventDTO.builder()
                        .id(event.getId())
                        .name(event.getName())
                        .schema(event.getSchema())
                        .eventDescription(event.getEventDescription())
                        .eventType(event.getEventType())
                        .usageContext(event.getUsageContext() != null ? new HashSet<>(event.getUsageContext()) : null)
                        .tags(new HashSet<>(event.getTags()))
                        .documentationFileLinks(event.getDocumentationFileLinks() != null ? new ArrayList<>(event.getDocumentationFileLinks()) : null)
                        .build());
            }
        });

        // Merge links from both graphs
        log.info(messageHelper.getMessage("axenapi.info.merge.links.both.graph"));
        // Add all links from g1 into merged
        g1.getLinks().forEach(l -> {
            log.debug("Processing link from g1: fromId = {}, toId = {}", l.getFromId(), l.getToId());

            boolean linkExists = merged.getLinks().stream().anyMatch(existingLink ->
                    existingLink.getFromId().equals(l.getFromId()) &&
                            existingLink.getToId().equals(l.getToId()) &&
                            Objects.equals(existingLink.getEventId(), l.getEventId())
            );

            if (!linkExists) {
                merged.addLinksItem(new LinkDTO(
                        l.getId(),
                        l.getFromId(), l.getToId(), l.getGroup(), l.getEventId(), l.getTags()
                ));
            } else {
                log.debug("Duplicate link found in g1, skipping: fromId = {}, toId = {}, eventId = {}", l.getFromId(), l.getToId(), l.getEventId());
            }
        });


        // Process links from g2 and avoid duplicates
        g2.getLinks().forEach(l -> {
            log.debug("Processing link from g2: fromId = {}, toId = {}", l.getFromId(), l.getToId());
            // Get nodes from g2
            NodeDTO fromG2 = g2.getNodes().stream().filter(node -> node.getId().equals(l.getFromId())).findFirst().orElse(null);
            NodeDTO toG2 = g2.getNodes().stream().filter(node -> node.getId().equals(l.getToId())).findFirst().orElse(null);

            // Handle case where eventId might be null (for undefined_event)
            EventDTO eventG2 = null;
            if (l.getEventId() != null) {
                eventG2 = g2.getEvents().stream().filter(e -> e.getId().equals(l.getEventId())).findFirst().orElse(null);
            }

            if (fromG2 != null && toG2 != null) {
                // Find merged nodes based on name, type, and brokerType
                NodeDTO mergedFrom = mergedFacade.getNode(fromG2.getName(), fromG2.getType(), fromG2.getBrokerType());
                NodeDTO mergedTo = mergedFacade.getNode(toG2.getName(), toG2.getType(), toG2.getBrokerType());

                // Handle event merging - can be null for undefined_event
                EventDTO eventMerged = null;
                if (eventG2 != null) {
                    eventMerged = mergedFacade.getEvent(eventG2.getName());
                }
                final UUID eventMergedId = eventMerged != null ? eventMerged.getId() : null;

                if (mergedFrom != null && mergedTo != null) {
                    // Check if the link already exists
                    boolean linkExists = merged.getLinks().stream().anyMatch(existingLink ->
                            existingLink.getFromId().equals(mergedFrom.getId()) &&
                                    existingLink.getToId().equals(mergedTo.getId()) &&
                                    Objects.equals(existingLink.getEventId(), eventMergedId)
                    );

                    if (!linkExists) {
                        // Add new link if not exists
                        merged.addLinksItem(new LinkDTO(UUID.randomUUID(), mergedFrom.getId(), mergedTo.getId(), l.getGroup(), eventMergedId, l.getTags()));
                    } else {
                        log.debug("Link already exists: fromId = {}, toId = {}, eventId = {}", mergedFrom.getId(), mergedTo.getId(), eventMergedId);
                    }
                } else {
                    log.error(messageHelper.getMessage(FAIL_FIND_NODES_FOR_LINK, l.getFromId(), l.getToId(), l.getEventId()));
                }
            } else {
                log.error(messageHelper.getMessage(FAIL_FIND_NODES_FOR_LINK_G2, l.getFromId(), l.getToId(), l.getEventId()));
            }
        });

        log.info(messageHelper.getMessage("axenapi.info.merge.graph.success"));
        return merged;
    }

    public NodeDTO getNode(@NotNull String name, NodeDTO.TypeEnum type, NodeDTO.BrokerTypeEnum brokerType) {
        return eventGraph.getNodes().stream()
                .filter(node -> node.getName().equals(name) &&
                        node.getType() == type
                        && node.getBrokerType() == brokerType)
                .findFirst().orElse(null);
    }

    public EventDTO getEventById(UUID id) {
        return eventGraph.getEvents().stream()
                .filter(e -> e.getId().equals(id))
                .findFirst()
                .orElse(null);
    }

    public NodeDTO getNodeById(@NotNull @Valid UUID fromId) {
        return eventGraph.getNodes().stream()
                .filter(node -> node.getId().equals(fromId))
                .findFirst().orElse(null);
    }

    public List<NodeDTO> getNodes() {
        return eventGraph.getNodes();
    }

    public List<LinkDTO> getLinks() {
        return eventGraph.getLinks();
    }

    public void addAllNodes(List<NodeDTO> httNode) {
        for (NodeDTO nodeDTO : httNode) {
            eventGraph.addNodesItem(nodeDTO);
        }

    }

    public void addAllTagsInGraph(Set<String> allTags) {
        if(allTags != null) {
            for (String allTag : allTags) {
                eventGraph.addTagsItem(allTag);
            }
        }
    }

    public void updateNode(NodeDTO updatedNode) {
        if (updatedNode == null || eventGraph == null || eventGraph.getNodes() == null) {
            return;
        }

        for (int i = 0; i < eventGraph.getNodes().size(); i++) {
            NodeDTO existing = eventGraph.getNodes().get(i);
            if (existing.getId().equals(updatedNode.getId())) {
                eventGraph.getNodes().set(i, updatedNode);
                return;
            }
        }
    }

    public EventDTO[] getEvents() {
        return eventGraph.getEvents().toArray(new EventDTO[0]);
    }

    /**
     * Метод возвращает копию фасада с выделенным подграфом, обернутого графа, содержащим объекты относящиеся к указанным сервисам.
     * @param services идентификаторы сервисов для выделения в подграф.
     * @return копия фасада с подграфом текущего графа.
     * @throws IllegalArgumentException при пустом списке services
     */
    public EventGraphFacade filterByServices(Collection<UUID> services) {
        log.debug("Filtering EventGraph by service ids: {}", services);

        if (CollectionUtils.isEmpty(services)) {
            throw new IllegalArgumentException("Передан пустой список сервисов для выделения в подграф");
        }

        var graph = this.eventGraph;

        // Если запрошены все сервисы графа, возвращаем исходный граф (только меняем имя)
        Set<UUID> serviceIdsInGraph = graph.getNodes().stream()
            .filter(n -> n.getType() == NodeDTO.TypeEnum.SERVICE)
            .map(NodeDTO::getId)
            .collect(Collectors.toSet());
        
        if (services.containsAll(serviceIdsInGraph)
            && services.size() == serviceIdsInGraph.size()) {
            return new EventGraphFacade(
                new EventGraphDTO.Builder()
                    .name(graph.getName())
                    .nodes(graph.getNodes())
                    .links(graph.getLinks())
                    .events(graph.getEvents())
                    .errors(graph.getErrors())
                    .tags(graph.getTags())
                    .build()
            );
        }

        Set<UUID> filteredNodeIds = new HashSet<>();

        // 1. Добавляем сами сервисы
        for (NodeDTO node : graph.getNodes()) {
            if (services.contains(node.getId())) {
                filteredNodeIds.add(node.getId());
                log.trace("Node {} added directly because its ID is in services", node.getId());
            }
        }

        // 2. Добавляем узлы, которые соединены с выбранными сервисами через links
        for (LinkDTO link : graph.getLinks()) {
            if (services.contains(link.getFromId())) {
                filteredNodeIds.add(link.getToId());
                log.trace("Node {} added because it is connected FROM service {}", link.getToId(), link.getFromId());
            }
            if (services.contains(link.getToId())) {
                filteredNodeIds.add(link.getFromId());
                log.trace("Node {} added because it is connected TO service {}", link.getFromId(), link.getToId());
            }
        }

        // 3. Добавляем узлы по старой логике (belongsToGraph), если это все еще требуется
        for (NodeDTO node : graph.getNodes()) {
            if (filteredNodeIds.contains(node.getId())) {
                continue;
            }
            List<UUID> belongs = node.getBelongsToGraph();
            if (belongs != null) {
                for (UUID belongsToId : belongs) {
                    if (services.contains(belongsToId)) {
                        filteredNodeIds.add(node.getId());
                        log.trace("Node {} added due to belongsToGraph -> {}", node.getId(), belongsToId);
                        break;
                    }
                }
            }
        }

        List<LinkDTO> filteredLinks = graph.getLinks().stream()
            .filter(link -> filteredNodeIds.contains(link.getFromId()) && filteredNodeIds.contains(link.getToId()))
            .collect(Collectors.toList());

        for (LinkDTO link : filteredLinks) {
            filteredNodeIds.add(link.getFromId());
            filteredNodeIds.add(link.getToId());
        }

        List<NodeDTO> filteredNodes = graph.getNodes().stream()
            .filter(node -> filteredNodeIds.contains(node.getId()))
            .collect(Collectors.toList());

        Set<UUID> usedEventIds = filteredLinks.stream()
            .map(LinkDTO::getEventId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        // Проверяем, есть ли HTTP узлы в отфильтрованных узлах
        boolean hasHttpNodeInFilteredNodes = filteredNodes.stream()
            .anyMatch(node -> node.getType() == NodeDTO.TypeEnum.HTTP);

        List<EventDTO> filteredEvents = graph.getEvents().stream()
            .filter(event -> {
                if (event.getId() == null) return false;

                // Включаем события, связанные через links
                if (usedEventIds.contains(event.getId())) return true;

                // Включаем события с контекстом использования HTTP, если есть HTTP узлы в отфильтрованных узлах
                if (hasHttpNodeInFilteredNodes && event.getUsageContext() != null &&
                    event.getUsageContext().contains(EventUsageContextEnum.HTTP)) {
                    return true;
                }

                // Также включаем события с тегом HTTP, если есть HTTP узлы в отфильтрованных узлах (для обратной совместимости)
                if (hasHttpNodeInFilteredNodes && event.getTags() != null && event.getTags().contains("HTTP")) {
                    return true;
                }
                
                // Включаем события типа REQUEST и RESPONSE, если есть HTTP узлы в отфильтрованных узлах
                if (hasHttpNodeInFilteredNodes && event.getEventType() != null) {
                    return true;
                }

                return false;
            })
            .collect(Collectors.collectingAndThen(
                Collectors.toMap(
                    EventDTO::getId,
                    Function.identity(),
                    (existing, duplicate) -> existing
                ),
                map -> {
                    map.values().forEach(event ->
                        log.debug("Checking event id: {}, included: true", event.getId())
                    );
                    return new ArrayList<>(map.values());
                }
            ));

        log.debug("Filtered nodes: {}, links: {}, events: {}", filteredNodes.size(), filteredLinks.size(), filteredEvents.size());

        EventGraphDTO result = new EventGraphDTO.Builder()
            .name(graph.getName())
            .nodes(filteredNodes)
            .links(filteredLinks)
            .events(filteredEvents)
            .errors(graph.getErrors())
            .tags(graph.getTags())
            .build();

        log.debug("Resulting filtered graph name: {}", result.getName());

        return new EventGraphFacade(result);
    }
}
