package pro.axenix_innovation.axenapi.web.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.v3.oas.models.OpenAPI;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.tuple.Pair;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.util.openapi.generator.OpenApiGeneratorFacade;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class EventGraphStorage {
    private final MessageHelper messageHelper;
    private final OpenApiGeneratorFacade openApiGeneratorFacade;

    // подготовленная информация по актуальному графу
    private EventGraphFacade eventGraphFacade;
    private final Map<String, OpenAPI> openAPIMap = new HashMap<>();
    private final Map<String, Set<String>> httpMethods = new HashMap<>();

    public synchronized void save(EventGraphDTO graph) {
        var eventGraphFacade = new EventGraphFacade(graph);
        Map<String, OpenAPI> specs = new HashMap<>();

        try {
            specs.putAll(
                openApiGeneratorFacade.getOpenAPISpecifications(eventGraphFacade)
            );
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }

        var servicesById = eventGraphFacade.getNodes()
            .stream()
            .filter(n -> NodeDTO.TypeEnum.SERVICE.equals(n.getType()))
            .collect(Collectors.toMap(
                NodeDTO::getId,
                Function.identity()
            ));

        var httpById = eventGraphFacade.getNodes()
            .stream()
            .filter(n -> NodeDTO.TypeEnum.HTTP.equals(n.getType()))
            .collect(Collectors.toMap(
                NodeDTO::getId,
                Function.identity()
            ));
        var httpPathsByServiceName = eventGraphFacade.getLinks()
            .stream()
            .filter(l -> servicesById.containsKey(l.getToId()))
            .filter(l -> httpById.containsKey(l.getFromId()))
            .map(l -> {
                NodeDTO serviceNode = servicesById.get(l.getToId());
                NodeDTO httpNode = httpById.get(l.getFromId());
                return Pair.of(serviceNode, httpNode);
            })
            .collect(Collectors.groupingBy(
                p -> p.getKey().getName(),
                Collectors.mapping(
                    p -> p.getValue().getNodeUrl(),
                    Collectors.toSet()
                )
            ));

        this.eventGraphFacade = eventGraphFacade;

        openAPIMap.clear();
        openAPIMap.putAll(specs);

        httpMethods.clear();
        httpMethods.putAll(httpPathsByServiceName);
    }

    public synchronized EventGraphDTO getGraph() {
        return eventGraphFacade.eventGraph();
    }

    public synchronized EventGraphFacade getEventGraphFacade() {
        return eventGraphFacade;
    }

    public synchronized Map<String, OpenAPI> getOpenAPI() {
        return openAPIMap;
    }

    public synchronized Map<String, Set<String>> getHttpMethods() {
        return httpMethods;
    }

    public synchronized boolean isEmpty() {
        return eventGraphFacade == null;
    }
}

