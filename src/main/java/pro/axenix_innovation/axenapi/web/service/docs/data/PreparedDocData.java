package pro.axenix_innovation.axenapi.web.service.docs.data;

import io.swagger.v3.oas.models.OpenAPI;
import lombok.Getter;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.*;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Контейнер для всех подготовленных данных, необходимых для генерации документации.
 */
public record PreparedDocData(
    EventGraphProjection graphProjection,
    Map<String, OpenAPI> openAPISpecs,
    Collection<ServiceNode> services,
    Map<UUID, DocumentationPageInfo> docPagesById,
    Map<String, DocumentationPageInfo> docPagesByPath,
    PageTreeNode pageTreeNode
) {

    /**
     * Проекция графа событий для удобного доступа к узлам, связям и событиям.
     */
    public static class EventGraphProjection {
        @Getter
        private final EventGraphFacade graphFacade;
        private final Map<UUID, NodeDTO> nodesById;
        private final Map<UUID, Set<NodeDTO>> nodesByNodeId;
        private final Map<UUID, Set<LinkDTO>> linksByNodeId;
        private final Map<UUID, EventDTO> eventsById;
        private final Map<UUID, Set<EventDTO>> eventsByNodeId;

        public EventGraphProjection(EventGraphFacade graphFacade) {
            this.graphFacade = graphFacade;
            nodesById = graphFacade.getNodes()
                .stream()
                .collect(
                    Collectors.toUnmodifiableMap(
                        NodeDTO::getId,
                        Function.identity()
                    )
                );
            eventsById = graphFacade.eventGraph().getEvents()
                .stream()
                .collect(
                    Collectors.toUnmodifiableMap(
                        EventDTO::getId,
                        Function.identity(),
                        (o, n) -> n
                    )
                );

            this.nodesByNodeId = new HashMap<>();
            this.linksByNodeId = new HashMap<>();
            this.eventsByNodeId = new HashMap<>();
            this.graphFacade
                .eventGraph()
                .getLinks()
                .forEach(link -> {
                    fillNodesByNodeId(link, nodesById, nodesByNodeId);
                    fillAdditionParams(link, nodesById, eventsById, linksByNodeId, eventsByNodeId);
                });
        }

        /**
         * Заполняет дополнительные параметры (связи и события) на основе линка.
         *
         * @param link            связь
         * @param nodesById       карта узлов по ID
         * @param eventsById      карта событий по ID
         * @param linksByNodeId   карта связей для узлов
         * @param eventsByNodeId  карта событий для узлов
         */
        private void fillAdditionParams(
            LinkDTO link,
            Map<UUID, NodeDTO> nodesById,
            Map<UUID, EventDTO> eventsById,
            Map<UUID, Set<LinkDTO>> linksByNodeId,
            Map<UUID, Set<EventDTO>> eventsByNodeId
        ) {
            // используем оба идентификатора из связи (from, to)
            Stream.of(link.getFromId(), link.getToId())
                .filter(Objects::nonNull)
                .forEach(id -> {
                    linksByNodeId.compute(id, (k, v) -> {
                        if (v == null) {
                            v = new HashSet<>();
                        }

                        v.add(link);
                        return v;
                    });
                    eventsByNodeId.compute(id, (k, v) -> {
                        if (v == null) {
                            v = new HashSet<>();
                        }

                        var node = nodesById.get(link.getFromId());

                        if (NodeDTO.TypeEnum.HTTP.equals(node.getType())) {
                            Collection<HttpContentDTO> reqContentList = node.getHttpRequestBody() == null
                                ? Collections.emptyList()
                                : org.apache.commons.collections4.CollectionUtils.emptyIfNull(
                                node.getHttpRequestBody().getContent()
                            );
                            Collection<HttpContentDTO> respContentList = org.springframework.util.CollectionUtils.isEmpty(node.getHttpResponses())
                                ? Collections.emptyList()
                                : org.apache.commons.collections4.CollectionUtils.emptyIfNull(
                                node.getHttpResponses()
                                    .stream()
                                    .flatMap(r -> r.getContent().stream())
                                    .toList()
                            );

                            Stream.concat(
                                    reqContentList.stream(),
                                    respContentList.stream()
                                )
                                .filter(c -> c.getBody() != null)
                                .map(c -> {
                                    if (c.getBody() instanceof HttpContentBodyEventReference ref && ref.getEventId() != null) {
                                        return eventsById.get(ref.getEventId());
                                    } else if (c.getBody() instanceof HttpContentBodyMultipart ref && ref.getEventId() != null) {
                                        return eventsById.get(ref.getEventId());
                                    }

                                    return null;
                                })
                                .filter(Objects::nonNull)
                                .forEach(v::add);
                        } else {
                            var env = eventsById.get(link.getEventId());
                            if (env == null) {
                                // todo
                                throw new IllegalStateException();
                            }

                            v.add(env);
                        }

                        return v;
                    });
                });
        }

        /**
         * Заполняет карту смежных узлов на основе линка.
         *
         * @param link          связь
         * @param nodesById     карта узлов по ID
         * @param nodesByNodeId карта смежных узлов для заполнения
         */
        private void fillNodesByNodeId(LinkDTO link, Map<UUID, NodeDTO> nodesById, Map<UUID, Set<NodeDTO>> nodesByNodeId) {
            if (link.getFromId() != null) {
                nodesByNodeId.compute(link.getFromId(), (k, v) -> {
                    if (v == null) {
                        v = new HashSet<>();
                    }

                    if (link.getToId() != null) {
                        var node = nodesById.get(link.getToId());

                        if (node != null) {
                            v.add(node);
                        }
                    }

                    return v;
                });
            }

            if (link.getToId() != null) {
                nodesByNodeId.compute(link.getToId(), (k, v) -> {
                    if (v == null) {
                        v = new HashSet<>();
                    }

                    if (link.getFromId() != null) {
                        var node = nodesById.get(link.getFromId());

                        if (node != null) {
                            v.add(node);
                        }
                    }

                    return v;
                });
            }
        }

        /**
         * Возвращает узел по его ID.
         *
         * @param nodeId ID узла
         * @return узел или null
         */
        public NodeDTO getNode(UUID nodeId) {
            return nodesById.get(nodeId);
        }

        /**
         * Возвращает коллекцию связей для узла.
         *
         * @param nodeId ID узла
         * @return коллекция связей
         */
        public Collection<LinkDTO> getLinks(UUID nodeId) {
            return org.apache.commons.collections4.CollectionUtils.emptyIfNull(linksByNodeId.get(nodeId));
        }

        /**
         * Возвращает событие по его ID.
         *
         * @param eventId ID события
         * @return событие или null
         */
        public EventDTO getEvent(UUID eventId) {
            return eventsById.get(eventId);
        }

        /**
         * Возвращает коллекцию событий, связанных с узлом.
         *
         * @param nodeId ID узла
         * @return коллекция событий
         */
        public Collection<EventDTO> getEvents(UUID nodeId) {
            return org.apache.commons.collections4.CollectionUtils.emptyIfNull(eventsByNodeId.get(nodeId));
        }
    }

    /**
     * Представление узла-сервиса с его эндпоинтами и топиками.
     */
    public static class ServiceNode {
        @Getter
        private final NodeDTO serviceNode;
        private final EventGraphProjection graphProjection;
        @Getter
        private final Collection<NodeDTO> endpoints;
        @Getter
        private final Collection<NodeDTO> topics;

        public ServiceNode(UUID serviceId, EventGraphProjection graphProjection) {
            this.serviceNode = graphProjection.getNode(serviceId);

            if (serviceNode == null) {
                // todo
                throw new IllegalStateException();
            }

            if (!NodeDTO.TypeEnum.SERVICE.equals(this.serviceNode.getType())) {
                // todo
                throw new IllegalArgumentException();
            }

            this.graphProjection = graphProjection;

            Set<NodeDTO> endpoints = new HashSet<>();
            Set<NodeDTO> topics = new HashSet<>();

            graphProjection.getLinks(this.serviceNode.getId())
                .forEach(l -> {
                    var nodeId = Objects.equals(this.serviceNode.getId(), l.getToId())
                        ? l.getFromId() : l.getToId();

                    var node = graphProjection.getNode(nodeId);

                    if (node == null) {
                        // todo
                        throw new IllegalStateException();
                    }

                    if (NodeDTO.TypeEnum.HTTP.equals(node.getType())) {
                        endpoints.add(node);
                    } else {
                        // обработка topic узла
                        topics.add(node);
                    }
                });

            this.endpoints = List.copyOf(endpoints);
            this.topics = List.copyOf(topics);
        }
    }

    /**
     * Узел дерева путей документации; данные опциональны (есть только если
     * страница привязана к этому сегменту).
     */
    @Getter
    public static class PageTreeNode {
        private final String name;
        private final PageTreeNode parent;
        private final DocumentationPageInfo data;
        private final Map<PageTreeNode, PageTreeNode> children = new TreeMap<>(
            Comparator.comparingInt(PageTreeNode::orderValue)
                .thenComparing(n -> n.name)
        );

        public PageTreeNode(String name, DocumentationPageInfo data, PageTreeNode parent) {
            this.name = name;
            this.data = data;
            this.parent = parent;
        }

        public PageTreeNode(String name, DocumentationPageInfo data) {
            this(name, data, null);
        }

        /**
         * Возвращает существующий дочерний узел или создает новый.
         *
         * @param childName имя дочернего узла
         * @param data      данные страницы (могут быть null)
         * @return узел дерева
         */
        public PageTreeNode getOrCreateChild(String childName, DocumentationPageInfo data) {
            PageTreeNode created = new PageTreeNode(childName, data, this);
            var child = getChild(created);

            if (child != null) {
                return child;
            }

            children.put(created, created);
            return created;
        }

        /**
         * Возвращает дочерний узел по объекту-ключу.
         *
         * @param treeNode узел-ключ
         * @return найденный узел или null
         */
        public PageTreeNode getChild(PageTreeNode treeNode) {
            return children.get(treeNode);
        }

        /**
         * Возвращает коллекцию всех дочерних узлов.
         *
         * @return коллекция узлов
         */
        public Collection<PageTreeNode> getChildren() {
            return this.children.keySet();
        }

        /**
         * Возвращает значение для сортировки узла (порядок из данных или максимальное значение).
         *
         * @return значение порядка
         */
        private int orderValue() {
            return data != null ? data.getOrder() : Integer.MAX_VALUE;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            PageTreeNode that = (PageTreeNode) o;
            return Objects.equals(name, that.name);
        }

        @Override
        public int hashCode() {
            return Objects.hash(name);
        }
    }
}
