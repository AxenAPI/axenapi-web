package pro.axenix_innovation.axenapi.web.service.mcp;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;
import pro.axenix_innovation.axenapi.web.entity.McpGitRepoView;
import pro.axenix_innovation.axenapi.web.entity.TaskInfo;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.tracker.TaskDocumentationService;
import pro.axenix_innovation.axenapi.web.service.tracker.TaskTrackerClient;
import pro.axenix_innovation.axenapi.web.service.tracker.TaskTrackerToolServiceRegistry;
import pro.axenix_innovation.axenapi.web.service.tracker.TrackerIntegrationService;
import pro.axenix_innovation.axenapi.web.service.tracker.TrackerSettingsService;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.util.EventGraphStorage;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.dto.TrackerSettingsDto;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Profile("local")
// todo: необходимо добавить тесты
class DocToolServiceImpl implements DocToolService {

    public static final String SERVICE_NAME_PARAM_DESC = "Canonical service name";

    // Base directory resolved via LocalGitRepositoryService

    private final ObjectMapper objectMapper = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
        .setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);

    // bean хранилища актуального графа
    // todo: в данной реализации необходимо синхронизироваться по объекту хранилища, при обращении к хранящейся в нем информации
    private final EventGraphStorage eventGraphStorage;
    private final LocalGitRepositoryService localGitRepositoryService;
    private final TaskDocumentationService taskDocumentationService;
    private final TrackerSettingsService trackerSettingsService;
    private final GitRepositoryService gitRepositoryService;
    private final TaskTrackerToolServiceRegistry taskTrackerToolServiceRegistry;
    private final TrackerIntegrationService trackerIntegrationService;

    @Override
    @Tool(
            name = "getGlossaryForServices",
            description = """
            Returns a list of canonical service names available in the axenapi docs.
                
            Usage:
            - Call this resource before using getServiceInfo to get the exact service name
            - Compare user input against returned names to find the closest match
            - Use semantic similarity with threshold 0.8 to match user queries to canonical names
            
            Example:
            User asks about "cash service" → glossary returns ["CashService", "OrderService", ...] → use "CashService"
            
            Note: Glossary values may be updated dynamically. Always fetch fresh data before matching.
            """
    )
    public List<String> getServices() {
        synchronized (eventGraphStorage) {
            if (eventGraphStorage.isEmpty()) {
                return Collections.emptyList();
            }

            return eventGraphStorage.getGraph().getNodes().stream()
                    .filter(n -> NodeDTO.TypeEnum.SERVICE.equals(n.getType()))
                    .map(NodeDTO::getName)
                    .toList();
        }
    }

    @Override
    @Tool(
            name = "getGlossaryForTopics",
            description = """
            Returns a list of canonical topic names available in the axenapi docs.
                
            Usage:
            - Call this resource before using getTopicListeners to get the exact topic name
            - Compare user input against returned names to find the closest match
            - Use semantic similarity with threshold 0.8 to match user queries to canonical names
          
            Note: Glossary values may be updated dynamically. Always fetch fresh data before matching.
            """
    )
    public List<String> getTopics() {
        synchronized (eventGraphStorage) {
            if (eventGraphStorage.isEmpty()) {
                return Collections.emptyList();
            }

            return eventGraphStorage.getGraph().getNodes().stream()
                    .filter(n -> NodeDTO.TypeEnum.TOPIC.equals(n.getType()))
                    .map(NodeDTO::getName)
                    .toList();
        }
    }

    @Override
    @Tool(description = """
        Retrieves detailed information about a specific service by its canonical name available in the axenapi docs.
        
        Parameters:
        - serviceName (required): Canonical service name in CamelCase format (e.g., "OrderService", "CashService")
        
        Returns: information about service available in axenapi docs. Response has json format.
        Openapi response format:
        ```json
        """
            + ServiceInfo.JSON_SCHEMA +
            """
            ```
            
            Workflow:
            1. Fetch glossary using getGlossaryForServices resource
            2. Match user query to canonical name from glossary (similarity threshold: 0.8)
            3. Call this function with the matched canonical name
            4. If no match found, inform user that the service is not available, and display top of 3 matching examples for select
            
            Input normalization:
            - "cash service" → "CashService"
            - "order" → "OrderService"
            - "payment" → "PaymentService"
            
            Note:
            - Always use exact canonical names from glossary. Case-sensitive.
            """)
    public ServiceInfo getServiceInfo(
            @ToolParam(description = SERVICE_NAME_PARAM_DESC) String serviceName
    ) {
        synchronized (eventGraphStorage) {
            log.info("Запрос информации по сервису {}", serviceName);

            checkGraph();

            var eventGraphFacade = eventGraphStorage.getEventGraphFacade();
            var serviceNode = eventGraphFacade.getNode(serviceName, NodeDTO.TypeEnum.SERVICE);

            if (serviceNode == null) {
                throw new IllegalArgumentException("Не найден сервис %s".formatted(serviceName));
            }

            var openApi = eventGraphStorage.getOpenAPI().get(serviceNode.getName());

            if (openApi == null) {
                throw new IllegalArgumentException("Не найден сервис %s".formatted(serviceName));
            }

            Set<UUID> httpNodeIds = new HashSet<>();
            Set<UUID> brokerNodeIds = new HashSet<>();

            eventGraphFacade.getNodes()
                    .forEach(n -> {
                        if (NodeDTO.TypeEnum.HTTP.equals(n.getType())) {
                            httpNodeIds.add(n.getId());
                        } else if (NodeDTO.TypeEnum.TOPIC.equals(n.getType())) {
                            brokerNodeIds.add(n.getId());
                        }
                    });

            var eventsById = eventGraphFacade.eventGraph().getEvents()
                    .stream()
                    .collect(Collectors.toMap(
                            EventDTO::getId,
                            EventDTO::getName
                    ));

            var serviceLinks = eventGraphFacade.getLinks()
                    .stream()
                    .filter(l ->
                            Objects.equals(l.getFromId(), serviceNode.getId())
                                    || Objects.equals(l.getToId(), serviceNode.getId())
                    )
                    .toList();

            var events = serviceLinks
                    .stream()
                    .filter(l -> l.getEventId() != null)
                    .map(LinkDTO::getEventId)
                    .map(eventsById::get)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());

            boolean hasHttp = false;
            boolean hasBroker = false;

            if (!CollectionUtils.isEmpty(httpNodeIds)) {
                hasHttp = serviceLinks.stream()
                        .anyMatch(l ->
                                httpNodeIds.contains(l.getToId())
                                        || httpNodeIds.contains(l.getFromId())
                        );
            }

            if (!CollectionUtils.isEmpty(brokerNodeIds)) {
                hasBroker = serviceLinks.stream()
                        .anyMatch(l ->
                                brokerNodeIds.contains(l.getToId())
                                        || brokerNodeIds.contains(l.getFromId())
                        );
            }

            return new ServiceInfo(
                    docsForService(serviceNode),
                    serviceName,
                    openApi.getInfo().getDescription(),
                    hasHttp,
                    hasBroker,
                    events
            );
        }
    }

    private void checkGraph() {
        if (eventGraphStorage.isEmpty()) {
            throw new IllegalStateException("Отсутствуют данные по графу.");
        }
    }

    @Override
    @Tool(description = """
        Retrieves information about a service http api methods available in the axenapi docs.
        
        Parameters:
        - serviceName (required): Canonical service name.
        - uriMethodPath: Path (uri format) of http method for filtering result. May contains method type (e.g. POST, GET, PUT, OPTIONS) before uri.
        Valid examples:
        - /root/path
        - POST /root/path
        
        Returns: http methods available in target service. Response has json format Openapi paths.
        
        Workflow:
        1. Fetch glossary using getGlossaryForServices resource
        2. Match user query to canonical name from glossary (similarity threshold: 0.8)
        3. Call this function with the matched canonical name
        4. If no match found, inform user that the service is not available, and display top of 3 matching examples for select
        
        Input normalization:
        - "cash service" → "CashService"
        - "order" → "OrderService"
        - "payment" → "PaymentService"
        
        Note:
        - Always use exact canonical names from glossary. Case-sensitive.
        - This instrument return info only for HTTP API.
        - Resolve a specific schema used in HTTP body (e.g., $ref "#/components/schemas/EventName"), if this information need for farther process.
        """)
    public HttpMethodsInfo getServiceHttpMethods(
            @ToolParam(description = SERVICE_NAME_PARAM_DESC) String serviceName,
            @ToolParam(description = "Path (uri format) of http method for filtering result", required = false) String uriMethodPath
    ) {
        synchronized (eventGraphStorage) {
            log.info("Запрос информации по http методам сервиса {}", serviceName);

            checkGraph();

            var openApi = eventGraphStorage.getOpenAPI().get(serviceName);

            if (openApi == null) {
                throw new IllegalArgumentException("Не найден сервис %s".formatted(serviceName));
            }

            var httpPaths = eventGraphStorage.getHttpMethods().get(serviceName);

            if (CollectionUtils.isEmpty(httpPaths)) {
                throw new IllegalArgumentException("Не найдены http методы");
            }

            // Parse optional filter: could be "METHOD /path" or just "/path"
            String method = null;
            String pathFilter = null;
            if (uriMethodPath != null && !uriMethodPath.isBlank()) {
                String s = uriMethodPath.trim();
                String[] parts = s.split("\\s+", 2);
                if (parts.length == 2) {
                    String candidate = parts[0].toUpperCase(Locale.ROOT);
                    try {
                        NodeDTO.MethodTypeEnum.valueOf(candidate);
                        method = candidate;
                        pathFilter = parts[1].trim();
                    } catch (IllegalArgumentException ignored) {
                        // not a method, treat full string as path
                        pathFilter = s;
                    }
                } else {
                    pathFilter = s;
                }
            }

            var paths = new Paths();
            if (pathFilter != null) {
                if (!httpPaths.contains(pathFilter)) {
                    throw new IllegalArgumentException("Не найден метод %s%s".formatted(method == null ? "" : method + " ", pathFilter).trim());
                }
                
                var sourcePathItem = openApi.getPaths().get(pathFilter);
                if (sourcePathItem == null) {
                    throw new IllegalArgumentException("Не найден метод %s%s".formatted(method == null ? "" : method + " ", pathFilter).trim());
                }

                if (method != null) {
                    Operation op = switch (method) {
                        case "GET" -> sourcePathItem.getGet();
                        case "POST" -> sourcePathItem.getPost();
                        case "PUT" -> sourcePathItem.getPut();
                        case "DELETE" -> sourcePathItem.getDelete();
                        case "PATCH" -> sourcePathItem.getPatch();
                        case "HEAD" -> sourcePathItem.getHead();
                        case "OPTIONS" -> sourcePathItem.getOptions();
                        case "TRACE" -> sourcePathItem.getTrace();
                        case "CONNECT" -> null; // rarely used
                        default -> null;
                    };
                    if (op == null) {
                        throw new IllegalArgumentException("Согласно спецификации в сервисе нет указанного вами метода %s %s".formatted(method, pathFilter));
                    }
                    PathItem single = new PathItem();
                    switch (method) {
                        case "GET" -> single.setGet(op);
                        case "POST" -> single.setPost(op);
                        case "PUT" -> single.setPut(op);
                        case "DELETE" -> single.setDelete(op);
                        case "PATCH" -> single.setPatch(op);
                        case "HEAD" -> single.setHead(op);
                        case "OPTIONS" -> single.setOptions(op);
                        case "TRACE" -> single.setTrace(op);
                        default -> {
                        }
                    }
                    paths.addPathItem(pathFilter, single);
                } else {
                    // No method specified — return full PathItem for the path
                    paths.addPathItem(pathFilter, sourcePathItem);
                }
            } else {
                openApi.getPaths()
                        .entrySet()
                        .stream()
                        .filter(p -> httpPaths.contains(p.getKey()))
                        .forEach(p -> paths.addPathItem(p.getKey(), p.getValue()));
            }

            String result = null;
            try {
                result = objectMapper.writeValueAsString(paths);
            } catch (JsonProcessingException e) {
                throw new RuntimeException(e);
            }

            // Choose exactly one related documentation page for the selected method (if any)
            Collection<String> docPaths;
            var facade = eventGraphStorage.getEventGraphFacade();
            if (pathFilter != null) {
                docPaths = Collections.emptyList();
                var serviceNode = facade.getNode(serviceName, NodeDTO.TypeEnum.SERVICE);
                if (serviceNode != null) {
                    UUID serviceId = serviceNode.getId();
                    final String pathFilterFinal = pathFilter;
                    final String methodFinal = method;
                    var httpNode = facade.getNodes().stream()
                            .filter(n -> NodeDTO.TypeEnum.HTTP.equals(n.getType()))
                            .filter(n -> Objects.equals(n.getNodeUrl(), pathFilterFinal))
                            .filter(n -> n.getBelongsToGraph() != null && n.getBelongsToGraph().contains(serviceId))
                            .filter(n -> methodFinal == null || (n.getMethodType() != null && n.getMethodType().name().equalsIgnoreCase(methodFinal)))
                            .findFirst()
                            .orElse(null);

                    if (httpNode != null && httpNode.getDocumentationFileLinks() != null && !httpNode.getDocumentationFileLinks().isEmpty()) {
                        String first = httpNode.getDocumentationFileLinks().iterator().next();
                        docPaths = List.of(first);
                    } else if (serviceNode.getDocumentationFileLinks() != null && !serviceNode.getDocumentationFileLinks().isEmpty()) {
                        String first = serviceNode.getDocumentationFileLinks().iterator().next();
                        docPaths = List.of(first);
                    }
                }
            } else {
                docPaths = docsForHttpMethods(serviceName);
            }

            return new HttpMethodsInfo(
                    docPaths,
                    result
            );
        }
    }

    @Tool(description = """
        Retrieves information about a service, who consume (or produce) messages(events) in message broker`s topic available in the axenapi docs.
        Topic - a term used in the Apache Kafka message broker system, but at this contract topic describe a pub/sub point available in any message broker system.
        
        Parameters:
        - topic (required): Canonical topic name
        
        Returns: list of services name with listening topics. Response has json format.
        Openapi response format:
        ```json
        """
            + TopicListener.JSON_SCHEMA +
            """
            ```
            
            Workflow:
            1. Fetch glossary using getGlossaryForTopics resource
            2. Match user query to canonical name from glossary (similarity threshold: 0.8)
            3. Call this function with the matched canonical name
            4. If no match found, inform user that the topic is not available, and display top of 3 matching examples for select
            
            Note:
            - Always use exact canonical names from glossary. Case-sensitive.
            - This instrument return info only for message broker topics.
            - If user ask about services, who consumes events from topic, then display services with listenType *consume* or *all*.
            - If user ask about services, who sending events to topic, then display services with listenType *produce* or *all*.
            - If user need detail about structure of event object (eventName), that information available in getEventJsonSchema resource. (No need for requesting that info all time).
            """)
    public Collection<TopicListener> getTopicListeners(
            @ToolParam(description = "Canonical topic name") String topic
    ) {
        synchronized (eventGraphStorage) {
            log.info("Запрос информации по слушателям топика {}", topic);

            checkGraph();

            // Подготавливаем коллекцию узлов, чтобы не проходить по графу несколько раз
            var nodes = eventGraphStorage.getEventGraphFacade().getNodes();

            // Находим узел целевого топика
            var topicNode = nodes.stream()
                    .filter(n -> NodeDTO.TypeEnum.TOPIC.equals(n.getType()))
                    .filter(n -> Objects.equals(n.getName(), topic))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Не найден топик %s".formatted(topic)));

            return getTopicListeners(topicNode, nodes);
        }
    }

    private @NotNull Collection<TopicListener> getTopicListeners(NodeDTO topicNode, List<@Valid NodeDTO> nodes) {
        UUID topicId = topicNode.getId();
        String topicName = topicNode.getName();

        var eventGraphFacade = eventGraphStorage.getEventGraphFacade();

        // Собираем отображение "id сервиса -> имя сервиса" для быстрого доступа
        Map<UUID, String> serviceNames = nodes.stream()
                .filter(n -> NodeDTO.TypeEnum.SERVICE.equals(n.getType()))
                .collect(Collectors.toMap(NodeDTO::getId, NodeDTO::getName));
        Map<UUID, NodeDTO> nodeById = nodes.stream()
                .collect(Collectors.toMap(NodeDTO::getId, Function.identity()));

        // Результирующая карта "id сервиса -> слушатель топика"
        Map<String, TopicListener> listenerByServiceId = new HashMap<>();

        // Обходим все связи графа, определяем направление относительно выбранного топика
        for (var link : eventGraphFacade.getLinks()) {
            UUID serviceId;
            TopicListener.ListenType detectedType;

            // Если топик является источником связи — сервис подписывается на топик (consume)
            if (topicId.equals(link.getFromId())) {
                serviceId = link.getToId();
                detectedType = TopicListener.ListenType.consume;
                // Если топик — приемник связи, значит сервис публикует сообщения (produce)
            } else if (topicId.equals(link.getToId())) {
                serviceId = link.getFromId();
                detectedType = TopicListener.ListenType.produce;
            } else {
                // Связь не относится к выбранному топику
                continue;
            }

            // Если не нашли имя сервиса, пропускаем запись
            String serviceName = serviceNames.get(serviceId);
            if (serviceName == null) {
                continue;
            }

            if (link.getEventId() == null) {
                continue;
            }

            var eventName = eventGraphFacade.getEventById(link.getEventId()).getName();

            var key = serviceId.toString() + eventName;
            // Обновляем или создаем запись слушателя с учетом нового типа взаимодействия
            listenerByServiceId.compute(key, (id, existing) -> {
                if (existing == null) {
                    // Первый раз встречаем сервис — задаем исходный тип (produce/consume)
                    return new TopicListener(
                            docsForTopicListener(topicNode, nodeById.get(serviceId)),
                            topicName,
                            serviceName,
                            detectedType,
                            topicNode.getBrokerType(),
                            eventName
                    );
                }
                // Если тип уже совпадает или установлен в "all", оставляем как есть
                if (existing.getListenType() == TopicListener.ListenType.all
                        || existing.getListenType() == detectedType) {
                    return existing;
                }

                // Иначе фиксируем, что сервис и публикует, и потребляет (all)
                return new TopicListener(
                        docsForTopicListener(topicNode, nodeById.get(serviceId)),
                        existing.getTopic(),
                        existing.getService(),
                        TopicListener.ListenType.all,
                        topicNode.getBrokerType(),
                        eventName
                );
            });
        }

        // Возвращаем набор слушателей
        return listenerByServiceId.values();
    }

    @Tool(description = """
        Retrieves information about a service, who consume (or produce) messages(events) in message broker`s topic available in the axenapi docs.
        
        Parameters:
        - brokerType (required): Type of broker message, where available requested topic.
        
        Returns: list of services name with broker`s listening topics. Response has json format.
        Openapi response format:
        ```json
        """
            + TopicListener.JSON_SCHEMA +
            """
            ```
          
            Note:
            - If user ask about services, who consumes events from topic, then display services with listenType *consume* or *all*
            - If user ask about services, who sending events to topic, then display services with listenType *produce* or *all*
            """)
    public Collection<TopicListener> getBrokerTopicListeners(
            @ToolParam(description = """
            Type of broker message, where available requested topic.
            
            Available values: KAFKA, JMS, RABBITMQ, UNDEFINED
            The value "undefined" means that an unknown type of message broker is being used.
            
            Note:
            - Any user request mentioning a message broker must be converted to one of the available values..
            - If user need detail about structure of event object (eventName), that information available in getEventJsonSchema resource. (No need for requesting that info all time).
            """)
            NodeDTO.BrokerTypeEnum brokerType
    ) {
        synchronized (eventGraphStorage) {
            log.info("Запрос информации по клиентам брокера сообщений типа {}", brokerType);

            checkGraph();

            // Подготавливаем коллекцию узлов, чтобы не проходить по графу несколько раз
            var nodes = eventGraphStorage.getEventGraphFacade().getNodes();

            // Находим узел целевого топика
            var topicNodes = nodes.stream()
                    .filter(n -> NodeDTO.TypeEnum.TOPIC.equals(n.getType()))
                    .filter(n -> brokerType.equals(n.getBrokerType()))
                    .toList();

            if (CollectionUtils.isEmpty(topicNodes)) {
                return Collections.emptyList();
            }

            return topicNodes.stream()
                    .flatMap(t -> getTopicListeners(t, nodes).stream())
                    .collect(Collectors.toSet());
        }
    }

    @Override
    @Tool(description = """
        Retrieves information about a specific event by its name available in the axenapi docs.
        This information include services, topics and http methods in which this event used
        
        Parameters:
        - eventName (required): Event object name
        
        Returns: information about event available in axenapi docs. Response has json format.
        Openapi response format:
        ```json
        """
            + EventInfo.JSON_SCHEMA +
            """
            ```
            
            Note:
            - If no match found, inform user that the event is not available, and display top of 3 matching examples for select
            - Always use exact canonical names from glossary. Case-sensitive.
            """)
    public EventInfo getEventInfo(@ToolParam(description = "Event object name") String eventName) {
        synchronized (eventGraphStorage) {
            log.info("Запрос информации по событию {}", eventName);

            checkGraph();

            var eventGraphFacade = eventGraphStorage.getEventGraphFacade();
            var nodes = eventGraphFacade.getNodes()
                    .stream()
                    .collect(Collectors.toMap(
                            NodeDTO::getId,
                            Function.identity()
                    ));
            var event = eventGraphFacade.getEvent(eventName);

            if (event == null) {
                throw new IllegalArgumentException("Событие %s не найдено".formatted(eventName));
            }

            var links = eventGraphFacade.getLinks()
                    .stream()
                    .filter(l -> Objects.equals(event.getId(), l.getEventId()))
                    .toList();

            Set<String> https = new HashSet<>();
            Set<String> topics = new HashSet<>();
            Set<String> services = new HashSet<>();
            Set<String> documentationPaths = new LinkedHashSet<>();

            links.forEach(l -> {
                var toId = l.getToId();
                var fromId = l.getFromId();

                var list = List.of(nodes.get(toId), nodes.get(fromId));

                list.stream()
                        .filter(Objects::nonNull)
                        .forEach(n -> {
                            addDocsFromNode(n, documentationPaths);
                            switch (n.getType()) {
                                case SERVICE -> services.add(n.getName());
                                case HTTP -> https.add(n.getName());
                                case TOPIC -> topics.add(n.getName());
                            }
                        });
            });

            eventGraphFacade.getNodes()
                    .stream()
                    .filter(n -> NodeDTO.TypeEnum.HTTP.equals(n.getType()))
                    .filter(n -> n.getHttpRequestBody() != null)
                    .filter(n -> !CollectionUtils.isEmpty(n.getHttpRequestBody().getContent()))
                    .filter(n ->
                            n.getHttpRequestBody().getContent()
                                    .stream()
                                    .map(HttpContentDTO::getBody)
                                    .filter(Objects::nonNull)
                                    .map(b -> {
                                        if (b instanceof HttpContentBodyEventReference ref) {
                                            return ref.getEventId();
                                        } else if (b instanceof HttpContentBodyMultipart ref) {
                                            return ref.getEventId();
                                        }

                                        return null;
                                    })
                                    .filter(Objects::nonNull)
                                    .anyMatch(event.getId()::equals)
                    )
                    .forEach(n -> {
                        https.add(n.getName());
                        addDocsFromNode(n, documentationPaths);
                    });

            return new EventInfo(
                    documentationPaths,
                    event.getName(),
                    services,
                    topics,
                    https
            );
        }
    }

    @Override
    @Tool(
            name = "getEventJsonSchema",
            description = """
            Returns openapi format schema for event, using in service contract, available in the axenapi docs.
               
            Parameters:
            - serviceName (required): Canonical service name.
            - eventName (required): Name of the object from users request or reference in tools response (e.g. getTopicListeners, getServiceHttpMethods)
           
            Note:
            - Glossary values may be updated dynamically. Always fetch fresh data before matching.
            - Call this resource for retrieve detail structure about object, what used service.
            - This information may need when requested api docs (e.g. getTopicListeners, getServiceHttpMethods) refer to object for consume/produce process.
            - Use only structure returned from this resource, no need for creating properties not contained in this return.
            - The returned structure is complete. It may lack properties (i.e., be an empty object with no fields). Reissuing the request will not yield additional information.
            """
    )
    public String getJsonSchema(
            @ToolParam(description = "Canonical service name.") String serviceName,
            @ToolParam(description = "Name of the object from users request or reference in tools response (e.g. getTopicListeners, getServiceHttpMethods)")
            String eventName
    ) {
        synchronized (eventGraphStorage) {
            log.info("Запрос информации по событию {}, сервиса {}", eventName, serviceName);

            if (eventGraphStorage.isEmpty()) {
                return null;
            }

            var openApi = eventGraphStorage.getOpenAPI().get(serviceName);

            if (openApi == null) {
                throw new IllegalArgumentException("Не найден сервис %s".formatted(serviceName));
            }

            var schema = openApi.getComponents().getSchemas().get(toSchemaName(eventName));
            String result = null;

            try {
                result = objectMapper.writeValueAsString(schema);
            } catch (JsonProcessingException e) {
                throw new RuntimeException(e);
            }

            return result;
        }
    }

    // todo: для примера, при реализации убрать
    private static final String DOC_EXAMPLE = """
        # Заказы
                
        Описание работы с сущностью «Заказ».
                
        ## Список заказов
                
        ```http
        GET /v1/orders?limit=50&offset=0
        Authorization: Bearer <token>
        ```
                
        Ответ:
                
        ```json
        {
          "items": [
            {"id":"o-100","status":"created","total":120.50},
            {"id":"o-101","status":"processing","total":98.00}
          ],
          "total": 2
        }
        ```
                
        ## Создание заказа
                
        ```http
        POST /v1/orders
        Content-Type: application/json
        Authorization: Bearer <token>
                
        {
          "customer_id": "c-1",
          "lines": [
            {"sku":"sku-1","qty":2},
            {"sku":"sku-2","qty":1}
          ]
        }
        ```
                
        Коды ответов:
                
        - 201 Created — заказ создан
        - 400 Bad Request — валидация
        - 401 Unauthorized — токен некорректен
                
        ## Поля
                
        | Имя         | Тип     | Обязательно | Описание                 |
        |-------------|---------|-------------|--------------------------|
        | id          | string  | нет         | Идентификатор            |
        | status      | string  | да          | Статус                   |
        | total       | number  | нет         | Сумма                    |
        | created_at  | string  | нет         | Дата создания (ISO8601)  |
                
        > [!WARNING]
        > Максимальный размер запроса — 1MB.
                
        ```mermaid
        stateDiagram-v2
          [*] --> Created
          Created --> Processing
          Processing --> Done
          Processing --> Canceled
        ```
                
        """;

    @Override
    @Tool(
            name = "getDocContent",
            description = """
            Returns content contains in documentation file, placed at pathForDoc, available in the axenapi docs.
               
            Parameters:
            - pathForDoc (required): Relative path to documentation file.
            
            Note:
            - This information may need after requested tools, that contains non empty documentationPath parameter (e.g. getServiceInfo, getEventInfo, getTopicListeners, getServiceHttpMethods...).
            - Use this resource if explicitly requested by the user or if the information is necessary to fulfill the task based on the context.
            """
    )
    public String getDoc(@ToolParam(description = "Relative path to documentation file.") String pathForDoc) {
        log.info("Запрос документации {}", pathForDoc);
        String normalized = normalizeDocPath(pathForDoc);
        return readDocFile(normalized);
    }

    // ---- Helpers for documentation paths propagation ----
    private static String normalizeDocPath(String input) {
        if (input == null) return null;
        String s = input.trim();
        if (s.startsWith("docs://")) {
            s = s.substring("docs://".length());
        }
        s = s.replace('\\', '/');
        while (s.startsWith("/")) {
            s = s.substring(1);
        }
        return s;
    }

    private String readDocFile(String relativePath) {
        try {
            if (relativePath == null || relativePath.isEmpty()) return null;

            // Normalize separators
            String rel = relativePath.replace('\\', '/');

            // 1) Try absolute or current-working-directory relative path
            java.nio.file.Path p = java.nio.file.Paths.get(rel);
            if (!p.isAbsolute()) {
                p = java.nio.file.Paths.get("").toAbsolutePath().resolve(rel);
            }
            if (Files.exists(p) && Files.isRegularFile(p)) {
                return Files.readString(p, StandardCharsets.UTF_8);
            }

            // 2) Fallback to cloned documentation repository (active repo's local path)
            java.nio.file.Path repoBase = java.nio.file.Paths.get(localGitRepositoryService.getRepositoryLocalPath());
            java.nio.file.Path p2 = repoBase.resolve(rel).normalize();
            if (Files.exists(p2) && Files.isRegularFile(p2)) {
                return Files.readString(p2, StandardCharsets.UTF_8);
            }

            // Not found in any location
            throw new IllegalArgumentException("Документация не найдена: " + relativePath);
        } catch (IOException e) {
            throw new RuntimeException("Ошибка чтения файла документации: " + relativePath, e);
        }
    }

    private Collection<String> resolveDocs(Collection<String> paths) {
        if (paths == null || paths.isEmpty()) return Collections.emptyList();
        Set<String> res = new LinkedHashSet<>();
        for (String p : paths) {
            String norm = normalizeDocPath(p);
            try {
                String content = readDocFile(norm);
                if (content != null) {
                    res.add(content);
                }
            } catch (RuntimeException e) {
                log.warn("Документация не найдена или ошибка чтения: {}", norm);
            }
        }
        return res;
    }

    private static Collection<String> docs(NodeDTO node) {
        if (node == null || node.getDocumentationFileLinks() == null) {
            return Collections.emptyList();
        }
        return new LinkedHashSet<>(node.getDocumentationFileLinks());
    }

    private static Collection<String> unionDocs(Collection<String>... parts) {
        Set<String> res = new LinkedHashSet<>();
        if (parts != null) {
            for (Collection<String> p : parts) {
                if (p != null) res.addAll(p);
            }
        }
        return res;
    }

    private Collection<String> docsForService(NodeDTO serviceNode) {
        return docs(serviceNode);
    }

    private Collection<String> docsForService(String serviceName) {
        var facade = eventGraphStorage.getEventGraphFacade();
        var serviceNode = facade.getNode(serviceName, NodeDTO.TypeEnum.SERVICE);
        return docs(serviceNode);
    }

    private Collection<String> docsForHttpMethods(String serviceName) {
        var facade = eventGraphStorage.getEventGraphFacade();
        var serviceNode = facade.getNode(serviceName, NodeDTO.TypeEnum.SERVICE);
        if (serviceNode == null) {
            return Collections.emptyList();
        }
        UUID serviceId = serviceNode.getId();
        Set<String> acc = new LinkedHashSet<>(docs(serviceNode));
        facade.getNodes().stream()
                .filter(n -> NodeDTO.TypeEnum.HTTP.equals(n.getType()))
                .filter(n -> n.getBelongsToGraph() != null && n.getBelongsToGraph().contains(serviceId))
                .forEach(n -> acc.addAll(docs(n)));
        return acc;
    }

    private static Collection<String> docsForTopicListener(NodeDTO topicNode, NodeDTO serviceNode) {
        return unionDocs(docs(topicNode), docs(serviceNode));
    }

    private static void addDocsFromNode(NodeDTO node, Set<String> acc) {
        if (node != null && node.getDocumentationFileLinks() != null) {
            acc.addAll(node.getDocumentationFileLinks());
        }
    }

    /**
     * Извлекает имя схемы из строки. Если передано имя без $ref — возвращает его как есть.
     * Примеры:
     *  - "EventName" -> "EventName"
     *  - "#/components/schemas/EventName" -> "EventName"
     *  - "components/schemas/EventName" -> "EventName"
     *  - "/components/schemas/EventName" -> "EventName"
     *  - "file.yaml#/components/schemas/EventName" -> "EventName"
     *
     * @param input исходная строка (имя схемы или $ref/JSON Pointer)
     * @return имя схемы или null, если input == null
     */
    private static String toSchemaName(String input) {
        if (input == null) return null;

        String s = input.trim();
        if (s.isEmpty()) return s;

        s = s.replace('\\', '/');

        // Если это внешний реф вида "file.yaml#/components/..." — оставляем только фрагмент после '#'
        int hash = s.indexOf('#');
        if (hash >= 0) {
            s = s.substring(hash); // начинается с '#'
        }

        final String P1 = "#/components/schemas/";
        final String P2 = "/components/schemas/";
        final String P3 = "components/schemas/";

        if (s.startsWith(P1)) {
            s = s.substring(P1.length());
        } else if (s.startsWith(P2)) {
            s = s.substring(P2.length());
        } else if (s.startsWith(P3)) {
            s = s.substring(P3.length());
        } else {
            int idx = s.indexOf(P2);
            if (idx >= 0) {
                int start = idx + P2.length();
                int end = s.indexOf('/', start);
                return end < 0 ? s.substring(start) : s.substring(start, end);
            }
            // Не похоже на $ref — считаем, что это уже имя
            s = s.replaceFirst("^[#./]+", "");
        }

        // На случай лишних сегментов после имени
        int slash = s.indexOf('/');
        if (slash >= 0) {
            s = s.substring(0, slash);
        }

        return s;
    }

    @Tool(description = """
    Links an existing external task to a documentation page.
    Parameters:
    - pagePath
    - externalTaskId: ID of the task in the external tracker (e.g., "123" or "AXENAPI-42")
    - externalProjectId: ID of the project in the tracker
    - trackerType: Tracker type (KANBOARD, YANDEX_TRACKER, etc.)
    Returns: Confirmation that the task was successfully linked.
    """)
    public void linkTaskToPage(
            @ToolParam(description = "PagePath of the documentation page") String pagePath,
            @ToolParam(description = "External task ID in tracker") String externalTaskId,
            @ToolParam(description = "External project ID in tracker") String externalProjectId,
            @ToolParam(description = "Tracker type") TrackerType trackerType
    ) {
        GitPagesTasksPostRequest request = new GitPagesTasksPostRequest();
        request.setExternalTaskId(externalTaskId);
        request.setExternalProjectId(externalProjectId);
        request.setTrackerType(trackerType);
        taskDocumentationService.linkTaskToPageByPath(pagePath, request);
    }

    @Tool(description = """
    Retrieves all tasks linked to a documentation page.
    Parameters:
    - relativePath: Path to the .md file
    Returns: List of tasks with id, title, displayTitle, and link.
    """)
    public List<TaskView> getTasksForPage(
            @ToolParam(description = "Relative path to the documentation .md file") String relativePath
    ) {
        return taskDocumentationService.getTasksByPagePath(relativePath);
    }

    @Tool(description = """
    Unlinks a task from a documentation page (does not delete the task in the tracker).
    Parameters:
    - pagePath
    - taskId: external task ID
    Returns: Confirmation that the task was successfully unlinked.
    """)
    public void unlinkTaskFromPage(
            @ToolParam(description = "PagePath of the documentation page") String pagePath,
            @ToolParam(description = "External task ID") String taskId
    ) {
        taskDocumentationService.unlinkTaskFromPageByPath(pagePath, taskId);
    }
    @Tool(description = """
    Creates a new task in the issue tracker for the active documentation repository.
    Parameters:
    - name: Task title (required)
    - description: Task description (optional)
    Returns: Task details including external ID, name, description, and URL.
    Note: This creates a task but does NOT link it to a page. Use 'linkTaskToPage' afterward.
    """)
    public TaskResponse createTaskInTracker(
            @ToolParam(description = "Task title") String name,
            @ToolParam(description = "Task description (Markdown)", required = false) String description,
            @ToolParam(description = "Task tags (comma-separated)", required = false) String tags
    ) {
        var active = gitRepositoryService.getDocumentationGitRepository();

        List<String> tagList = tags != null ? Arrays.asList(tags.split(",")) : List.of();
        // Trim whitespace from each tag
        tagList = tagList.stream().map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());

        String externalTaskId = trackerIntegrationService.createTaskFromSettings(
                active.getId(),
                new TaskCreateRequest(name, description, tagList)
        );

        // Get full task information using the new service
        TaskInfo taskInfo = trackerIntegrationService.getTaskFromSettings(active.getId(), externalTaskId);

        TaskResponse response = new TaskResponse();
        response.setId(externalTaskId);
        response.setName(taskInfo.getTitle());
        response.setDescription(taskInfo.getDescription());
        response.setUrl(buildTaskUrlForTask(active.getId(), externalTaskId));
        return response;
    }
    @Tool(description = """
    Retrieves details of a specific task from the issue tracker.
    Parameters:
    - taskId: External task ID (e.g., "123" or "AXENAPI-42")
    Returns: Full task information including title, description, status, assignee, and URL.
    """)
    public TaskResponse getTaskFromTracker(
            @ToolParam(description = "External task ID") String taskId
    ) {
        var active = gitRepositoryService.getDocumentationGitRepository();

        TaskInfo taskInfo = trackerIntegrationService.getTaskFromSettings(active.getId(), taskId);

        TaskResponse response = new TaskResponse();
        response.setId(taskId);
        response.setName(taskInfo.getTitle());
        response.setDescription(taskInfo.getDescription());
        response.setUrl(buildTaskUrlForTask(active.getId(), taskId));
        return response;
    }

    @Tool(description = """
    Updates an existing task in the issue tracker.
    Parameters:
    - taskId: External task ID
    - title: New task title (optional)
    - description: New description (optional)
    Returns: Updated task details.
    """)
    public TaskResponse updateTaskInTracker(
            @ToolParam(description = "External task ID") String taskId,
            @ToolParam(description = "New task title", required = false) String title,
            @ToolParam(description = "New task description (Markdown)", required = false) String description,
            @ToolParam(description = "New task tags (comma-separated)", required = false) String tags
    ) {
        var active = gitRepositoryService.getDocumentationGitRepository();

        List<String> tagList = tags != null ? Arrays.asList(tags.split(",")) : List.of();
        // Trim whitespace from each tag
        tagList = tagList.stream().map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());

        trackerIntegrationService.updateTaskFromSettings(
                active.getId(),
                taskId,
                new TaskUpdateRequest(title, description, tagList)
        );

        return getTaskFromTracker(taskId);
    }

    @Tool(description = """
    Deletes (or archives) a task from the issue tracker.
    Parameters:
    - taskId: External task ID
    Returns: Confirmation of successful deletion/archivation.
    Note: Behavior depends on tracker capabilities (e.g., Yandex Tracker archives tasks).
    """)
    public void deleteTaskFromTracker(
            @ToolParam(description = "External task ID") String taskId
    ) {
        var active = gitRepositoryService.getDocumentationGitRepository();

        trackerIntegrationService.deleteTaskFromSettings(active.getId(), taskId);
    }

    @Tool(description = """
    Returns the active documentation repository configured for task tracking.
    Only repositories with type=DOCUMENTATION, status=OK, and enabled=true are considered.
    """)
    public McpGitRepoView getActiveDocumentationRepository() {
        return gitRepositoryService.getList().stream()
                .filter(repo -> repo.getType() == GitRepoType.DOCUMENTATION)
                .filter(repo -> "OK".equals(repo.getStatus()))
                .filter(repo -> Boolean.TRUE.equals(repo.getEnabled()))
                .findFirst()
                .map(repo -> new McpGitRepoView(
                        repo.getId(),
                        repo.getUrl(),
                        repo.getLocalPath(),
                        repo.getEnabled(),
                        repo.getStatus(),
                        repo.getAuthType() != null ? repo.getAuthType().name() : null,
                        repo.getType() != null ? repo.getType().name() : null
                ))
                .orElseThrow(() -> new IllegalStateException("No active documentation repository found."));
    }
    @Tool(description = """
    Retrieves all documentation pages linked to a specific task.
    Parameters:
    - taskId: External task ID
    Returns: List of relative paths to documentation pages.
    """)
    public List<String> getPagesLinkedToTask(
            @ToolParam(description = "External task ID") String taskId
    ) {
        return taskDocumentationService.getPagePathsByExternalTaskId(taskId);
    }

    // Вспомогательный метод для построения URL задачи по ID репозитория
    private String buildTaskUrlForTask(String repositoryId, String taskId) {
        try {
            TrackerSettingsDto settings = trackerSettingsService.getTrackerSettings(repositoryId);
            return buildTaskUrl(settings.getTrackerType(), settings.getBaseUrl(), settings.getProjectId(), taskId);
        } catch (Exception e) {
            log.error("Error building task URL for repository {} and task {}", repositoryId, taskId, e);
            return null;
        }
    }

    // Вспомогательный метод для построения URL задачи
    private String buildTaskUrl(pro.axenix_innovation.axenapi.web.entity.TrackerType trackerType, String baseUrl, String projectId, String taskId) {
        // Используем билдер ссылок из реестра, если доступен
        var linkBuilder = taskTrackerToolServiceRegistry.getLinkBuilder(trackerType);
        if (linkBuilder != null) {
            return linkBuilder.buildLink(baseUrl, projectId, taskId);
        }

        // Обработка специфичных случаев, таких как Yandex Tracker
        if (trackerType == pro.axenix_innovation.axenapi.web.entity.TrackerType.YANDEX_TRACKER) {
            String webInterfaceUrl = "https://tracker.yandex.ru";

            if (taskId.contains("-") && !taskId.startsWith("-") && !taskId.endsWith("-")) {
                return webInterfaceUrl + "/" + taskId;
            } else {
                if (projectId == null || projectId.isBlank()) {
                    log.warn("Project ID is required for Yandex Tracker link when task ID doesn't contain queue key");
                    return null;
                }
                return webInterfaceUrl + "/" + projectId + "-" + taskId;
            }
        }

        // Резервный вариант построения URL
        return baseUrl + "/task/" + taskId;
    }

}

