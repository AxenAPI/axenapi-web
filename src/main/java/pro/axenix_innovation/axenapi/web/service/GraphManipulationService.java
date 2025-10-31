package pro.axenix_innovation.axenapi.web.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.model.EventDTO;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.LinkDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class GraphManipulationService {

    private final MessageHelper messageHelper;

    public EventGraphDTO removeServiceById(EventGraphDTO graph, UUID serviceNodeId) {
        logGraphState("Before removeServiceById", graph);
        EventGraphDTO eventGraphDTO = removeService(graph,
                serviceNodeId,
                "service ID '" + serviceNodeId + "'");
        logGraphState("After removeServiceById", graph);

        return eventGraphDTO;
    }

    public EventGraphDTO removeServiceByName(EventGraphDTO graph, String serviceName) {
        logGraphState("Before removeServiceByName", graph);
        UUID serviceUUID = Objects.requireNonNull(graph.getNodes().stream()
                .filter(node -> NodeDTO.TypeEnum.SERVICE.equals(node.getType())
                        && serviceName.equals(node.getName())).findFirst().orElse(null)).getId();
        EventGraphDTO eventGraphDTO = removeService(graph,
                serviceUUID,
                "service '" + serviceName + "'");
        logGraphState("After removeServiceByName", graph);

        return eventGraphDTO;
    }

    public EventGraphDTO removeService(EventGraphDTO graph,
                                            UUID serviceUUID,
                                            String serviceDescription) {
        EventGraphDTO newGraph = new EventGraphDTO();
        newGraph.setName(graph.getName());
        newGraph.setTags(graph.getTags() != null ? new HashSet<>(graph.getTags()) : null);
        newGraph.setErrors(new ArrayList<>());

        List<NodeDTO> nodes = graph.getNodes() != null ? graph.getNodes() : new ArrayList<>();
        List<LinkDTO> links = graph.getLinks() != null ? graph.getLinks() : new ArrayList<>();
        List<EventDTO> events = graph.getEvents() != null ? graph.getEvents() : new ArrayList<>();

        Set<UUID> nodeIdsToRemove = nodes.stream()
                .filter(node -> node.getId().equals(serviceUUID) ||
                        (node.getBelongsToGraph() != null &&
                                node.getBelongsToGraph().contains(serviceUUID) &&
                                node.getBelongsToGraph().size() == 1)
                )
                .map(NodeDTO::getId)
                .collect(Collectors.toSet());

        log.info(messageHelper.getMessage("axenapi.info.found.node.to.remove", nodeIdsToRemove.size(), serviceDescription));

        List<NodeDTO> filteredNodes = nodes.stream()
                .filter(node -> !nodeIdsToRemove.contains(node.getId()))
                .map(node -> {
                    if (node.getBelongsToGraph() != null &&
                            node.getBelongsToGraph().contains(serviceUUID) &&
                            node.getBelongsToGraph().size() > 1) {

                        NodeDTO updatedNode = new NodeDTO();
                        updatedNode.setId(node.getId());
                        updatedNode.setNodeDescription(node.getNodeDescription());
                        updatedNode.setNodeUrl(node.getNodeUrl());
                        updatedNode.setName(node.getName());
                        updatedNode.setType(node.getType());
                        updatedNode.setBrokerType(node.getBrokerType());
                        updatedNode.setRequestBody(node.getRequestBody());
                        updatedNode.setResponseBody(node.getResponseBody());
                        updatedNode.setMethodType(node.getMethodType());
                        updatedNode.setTags(node.getTags() != null ? new LinkedHashSet<>(node.getTags()) : null);
                        updatedNode.setDocumentationFileLinks(node.getDocumentationFileLinks() != null ?
                                new LinkedHashSet<>(node.getDocumentationFileLinks()) : null);

                        List<UUID> updatedBelongsToGraph = new ArrayList<>(node.getBelongsToGraph());
                        updatedBelongsToGraph.remove(serviceUUID);
                        updatedNode.setBelongsToGraph(updatedBelongsToGraph);

                        return updatedNode;
                    }
                    return node;
                })
                .collect(Collectors.toList());

        List<LinkDTO> filteredLinks = links.stream()
                .filter(link -> !nodeIdsToRemove.contains(link.getFromId())
                        && !nodeIdsToRemove.contains(link.getToId()))
                .collect(Collectors.toList());

        List<EventDTO> filteredEvents = new ArrayList<>(events);

        log.info(messageHelper.getMessage("axenapi.info.removed.nodes.remaining", nodes.size() - filteredNodes.size(), filteredNodes.size()));
        log.info(messageHelper.getMessage("axenapi.info.removed.links.remaining", links.size() - filteredLinks.size(), filteredLinks.size()));
        log.info(messageHelper.getMessage("axenapi.info.events.kept", filteredEvents.size()));

        newGraph.setNodes(filteredNodes);
        newGraph.setLinks(filteredLinks);
        newGraph.setEvents(filteredEvents);

        return newGraph;
    }

    public EventGraphDTO filterUnusedEvents(EventGraphDTO graph) {
        if (graph == null || graph.getEvents() == null || graph.getLinks() == null) {
            return graph;
        }
        Set<UUID> usedEventIds = graph.getLinks().stream()
                .map(LinkDTO::getEventId)
                .collect(Collectors.toSet());
        List<EventDTO> filteredEvents = graph.getEvents().stream()
                .filter(event -> usedEventIds.contains(event.getId()))
                .collect(Collectors.toList());
        graph.setEvents(filteredEvents);
        return graph;
    }

    private void logGraphState(String prefix, EventGraphDTO graph) {
        log.debug("{}: nodes={}, links={}, events={}",
                prefix,
                sizeSafe(graph.getNodes()),
                sizeSafe(graph.getLinks()),
                sizeSafe(graph.getEvents()));
    }

    private int sizeSafe(List<?> list) {
        return list != null ? list.size() : 0;
    }
}
