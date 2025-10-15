package pro.axenix_innovation.axenapi.web.service;

import lombok.extern.slf4j.Slf4j;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;

import java.util.*;
import java.util.stream.Collectors;

import static pro.axenix_innovation.axenapi.web.service.PathsService.buildUndirectedAdjacencyMap;

@Slf4j
public class NodeService {


    public static List<NodeDTO> findIncorrectNodes(EventGraphDTO graph) {
        Set<UUID> graphNodes = graph.getNodes().stream()
                .map(NodeDTO::getId).collect(Collectors.toSet());
        log.info("Множество всех Nodes создано {}!", graphNodes);
        Map<UUID, List<UUID>> adj = buildUndirectedAdjacencyMap(graph.getLinks());
        log.info("Матрица смежности связнных Nodes создана {}!", adj);
//        UUID start = adj.keySet().iterator().next();
        Set<UUID> difference = new HashSet<>(graphNodes);
        difference.removeAll(adj.keySet());
        return difference.isEmpty()
                ? null : difference.stream().map(x->
                graph.getNodes().stream().filter(n -> n.getId().equals(x))
                        .findFirst().orElse(null)).toList();
    }
}
