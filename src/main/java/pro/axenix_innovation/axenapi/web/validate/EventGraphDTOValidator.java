package pro.axenix_innovation.axenapi.web.validate;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessage;
import pro.axenix_innovation.axenapi.web.model.EventDTO;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.LinkDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;
import pro.axenix_innovation.axenapi.web.model.ErrorDTO;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.validate.graph.ErrorHandler;
import pro.axenix_innovation.axenapi.web.validate.graph.impl.ErrorsHandlerImpl;
import pro.axenix_innovation.axenapi.web.validate.graph.impl.ErrorHandlerImpl;

import java.util.*;
import java.util.stream.Collectors;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

@Slf4j
public class EventGraphDTOValidator {

    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final ErrorHandlerImpl errorHandler = new ErrorHandlerImpl();
    private static final ErrorsHandlerImpl errorsHandler = new ErrorsHandlerImpl();

    public static AppCodeMessage validateEventGraph(EventGraphDTO eventGraph) {

        log.info(MessageHelper.getStaticMessage("axenapi.info.valid.event.graph", eventGraph));

        try {
            if (eventGraph == null) {
                log.info(MessageHelper.getStaticMessage("axenapi.info.received.event.graph", "null"));
            } else {
                String json = objectMapper.writeValueAsString(eventGraph);
                log.info(MessageHelper.getStaticMessage("axenapi.info.received.event.graph", json));
            }
        } catch (Exception e) {
            log.warn(MessageHelper.getStaticMessage("axenapi.warn.unable.serialize.event.graph", e.getMessage()));
        }

        if (eventGraph == null) {
            return RESP_ERROR_VALID_EVENT_GRAPH_NULL.withArgs();
        }

        if (eventGraph.getNodes() == null) {
            return RESP_ERROR_VALID_GRAPH_NULL_NODES.withArgs();
        }

        if (isCompletelyEmpty(eventGraph)) {
            return null;
        }

        AppCodeMessage validationResult = validateEventGraphName(eventGraph);
        if (validationResult != null) return validationResult;

        errorHandler.setError(null);
        validateNodes(eventGraph.getNodes(), errorHandler);
        if (errorHandler.getError() != null) return errorHandler.getError();

        validateEvents(eventGraph.getEvents(), errorHandler);
        if (errorHandler.getError() != null) return errorHandler.getError();

        validateLinks(eventGraph.getLinks(), eventGraph.getNodes(), errorHandler);
        if (errorHandler.getError() != null) return errorHandler.getError();

        return null;
    }

    private static boolean isCompletelyEmpty(EventGraphDTO eventGraph) {
        if (eventGraph == null) {
            log.warn(MessageHelper.getStaticMessage("axenapi.warn.graph.complete.empty.null.object"));
            return true;
        }

        boolean isEmpty = true;

        if (eventGraph.getName() != null) {
            log.info(MessageHelper.getStaticMessage("axenapi.info.event.graph.name", eventGraph.getName()));
            isEmpty = false;
        } else {
            log.info(MessageHelper.getStaticMessage("axenapi.info.event.graph.name", "null"));
        }

        if (checkCollectionField(eventGraph.getNodes(), "nodes")) isEmpty = false;
        if (checkCollectionField(eventGraph.getEvents(), "events")) isEmpty = false;
        if (checkCollectionField(eventGraph.getLinks(), "links")) isEmpty = false;
        if (checkCollectionField(eventGraph.getErrors(), "errors")) isEmpty = false;
        if (checkCollectionField(eventGraph.getTags(), "tags")) isEmpty = false;

        if (isEmpty) {
            log.warn(MessageHelper.getStaticMessage("axenapi.warn.graph.complete.empty.null.fields"));
        }

        return isEmpty;
    }


    private static <T> boolean checkCollectionField(Collection<T> collection, String fieldName) {
        if (collection != null) {
            if (collection.isEmpty()) {
                log.info(MessageHelper.getStaticMessage("axenapi.info.event.graph.empty.field", fieldName));
            } else {
                log.info(MessageHelper.getStaticMessage("axenapi.info.event.graph.items.field", collection.size(), fieldName));
                return true;
            }
        } else {
            log.info(MessageHelper.getStaticMessage("axenapi.info.event.graph.field.null", fieldName));
        }
        return false;
    }


    private static AppCodeMessage validateEventGraphName(EventGraphDTO eventGraph) {
        if (eventGraph.getName() == null || eventGraph.getName().isEmpty()) {
            return RESP_ERROR_VALID_GRAPH_NAME_NULL.withArgs();
        }
        return null;
    }

    private static void validateNodes(List<NodeDTO> nodes, ErrorHandler errorHandler) {
        if (nodes == null || nodes.isEmpty()) return;

        Set<UUID> nodeIds = new HashSet<>();
        AppCodeMessage codeMessage;
        for (NodeDTO node : nodes) {
            if (!isValidNodeType(node)) {
                codeMessage = RESP_ERROR_VALID_INVALID_NODE_TYPE.withArgs(node.getType());
                errorHandler.handleError(codeMessage, node.getId(), null, null);
            }
            if (!isValidBrokerType(node)) {
                codeMessage = RESP_ERROR_VALID_INVALID_NODE_BROKER_TYPE.withArgs(node.getBrokerType());
                errorHandler.handleError(codeMessage, node.getId(), null, null);
            }
            if (!StringUtils.hasText(node.getName())) {
                codeMessage = RESP_ERROR_VALID_NODE_NAME_NULL.withArgs(node.getId());
                errorHandler.handleError(codeMessage, node.getId(), null, null);
            }
            if (node.getId() == null) {
                codeMessage = RESP_ERROR_VALID_NODE_IN_NULL.withArgs();
                errorHandler.handleError(codeMessage, null, null, null);
            }
            if (!nodeIds.add(node.getId())) {
                codeMessage = RESP_ERROR_VALID_NODE_ID_DUPLICATE.withArgs(node.getId());
                errorHandler.handleError(codeMessage, node.getId(), null, null);
            }
        }
    }

    private static void validateEvents(List<EventDTO> events, ErrorHandler errorHandler) {
        if (events == null || events.isEmpty()) return;

        Set<UUID> eventIds = new HashSet<>();
        AppCodeMessage codeMessage;
        for (EventDTO event : events) {
            if (event.getId() == null) {
                codeMessage = RESP_ERROR_VALID_EVENT_ID_NULL.withArgs();
                errorHandler.handleError(codeMessage, null, null, null);
            }
            if (!eventIds.add(event.getId())) {
                codeMessage = RESP_ERROR_VALID_EVENT_ID_DUPLICATE.withArgs(event.getId());
                errorHandler.handleError(codeMessage, null, event.getId(), null);
            }
            if (!StringUtils.hasText(event.getName())) {
                codeMessage = RESP_ERROR_VALID_EVENT_NAME_NULL.withArgs(event.getId());
                errorHandler.handleError(codeMessage, null, event.getId(), null);
            }
            if (!StringUtils.hasText(event.getSchema())) {
                codeMessage = RESP_ERROR_VALID_EVENT_SCHEMA_NULL.withArgs(event.getId());
                errorHandler.handleError(codeMessage, null, event.getId(), null);
            }
        }
    }

    private static void validateLinks(List<LinkDTO> links, List<NodeDTO> nodes, ErrorHandler errorHandler) {
        if (links == null || links.isEmpty()) return;

        Set<UUID> validNodeIds = nodes.stream().map(NodeDTO::getId).collect(Collectors.toSet());
        AppCodeMessage codeMessage;
        for (LinkDTO link : links) {
            if (link.getFromId() == null) {
                codeMessage = RESP_ERROR_VALID_LINK_ID_FROM_NULL.withArgs();
                errorHandler.handleError(codeMessage, null, null, link.getId());
            }
            if (link.getToId() == null) {
                codeMessage = RESP_ERROR_VALID_LINK_ID_TO_NULL.withArgs();
                errorHandler.handleError(codeMessage, null, null, link.getId());
            }
            if (!validNodeIds.contains(link.getFromId())) {
                codeMessage = RESP_ERROR_VALID_NODE_ID_FROM_NULL.withArgs(link.getFromId());
                errorHandler.handleError(codeMessage, null, null, link.getId());
            }
            if (!validNodeIds.contains(link.getToId())) {
                codeMessage = RESP_ERROR_VALID_NODE_ID_TO_NULL.withArgs(link.getToId());
                errorHandler.handleError(codeMessage, null, null, link.getId());
            }
        }
    }

    public static AppCodeMessage validateLinksHaveEvents(EventGraphDTO eventGraph) {
        if (eventGraph == null) {
            log.warn(MessageHelper.getStaticMessage("axenapi.warn.event.graph.null"));
            return null;
        }
        if (eventGraph.getLinks() == null || eventGraph.getLinks().isEmpty()) {
            log.warn(MessageHelper.getStaticMessage("axenapi.warn.links.null.empty"));
            return null;
        }

        Set<UUID> existingEventIds = eventGraph.getEvents() == null
                ? Collections.emptySet()
                : eventGraph.getEvents().stream()
                .map(EventDTO::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        log.debug("Existing event IDs: {}", existingEventIds);

        List<String> invalidLinkIds = eventGraph.getLinks().stream()
                .filter(link -> {
                    //id event может быть пустым - в этом случае не нужны все остальные проверки
                    if (link.getEventId() == null) {
                        return false;
                    }
                    String eventIdStr = link.getEventId().toString();
                    if (eventIdStr.isBlank()) {
                        return true;
                    }
                    try {
                        UUID eventId = UUID.fromString(eventIdStr);
                        return !existingEventIds.contains(eventId);
                    } catch (IllegalArgumentException e) {
                        return true;
                    }
                })
                .map(link -> {
                    if (link.getId() != null) {
                        return link.getId().toString();
                    } else {
                        return "from:" + link.getFromId() + "-to:" + link.getToId();
                    }
                })
                .collect(Collectors.toList());

        if (!invalidLinkIds.isEmpty()) {
            return RESP_ERROR_VALID_LINKS_NULL_EVENTS.withArgs(invalidLinkIds);
        }

        return null;
    }

    public static List<ErrorDTO> collectEventGraphErrors(EventGraphDTO eventGraph) {
        if (eventGraph == null) return new ArrayList<>();

        errorsHandler.setErrors(new ArrayList<>());
        validateNodes(eventGraph.getNodes(), errorsHandler);
        validateEvents(eventGraph.getEvents(), errorsHandler);
        validateLinks(eventGraph.getLinks(), eventGraph.getNodes(), errorsHandler);

        return errorsHandler.getErrors();
    }

    private static boolean isValidNodeType(NodeDTO node) {
        return node.getType() != null && (node.getType().equals(NodeDTO.TypeEnum.SERVICE)
                        || node.getType().equals(NodeDTO.TypeEnum.TOPIC)
                        || node.getType().equals(NodeDTO.TypeEnum.HTTP));
    }

    private static boolean isValidBrokerType(NodeDTO node) {
        return node.getBrokerType() == null
                || node.getBrokerType().equals(NodeDTO.BrokerTypeEnum.UNDEFINED)
                || node.getBrokerType().equals(NodeDTO.BrokerTypeEnum.KAFKA)
                || node.getBrokerType().equals(NodeDTO.BrokerTypeEnum.JMS)
                || node.getBrokerType().equals(NodeDTO.BrokerTypeEnum.RABBITMQ);
    }
}
