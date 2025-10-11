package pro.axenix_innovation.axenapi.web.service.mcp;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;

import java.util.Collection;
import java.util.List;

public interface DocToolService extends McpToolService {

    /**
     *
     * @return список имен используемых сервисов
     */
    List<String> getServices();

    /**
     *
     * @return список используемых топиков
     */
    List<String> getTopics();

    ServiceInfo getServiceInfo(String serviceName);
    EventInfo getEventInfo(String eventName);
    HttpMethodsInfo getServiceHttpMethods(String serviceName, String uriMethodPath);
    Collection<TopicListener> getTopicListeners(String topic);
    Collection<TopicListener> getBrokerTopicListeners(NodeDTO.BrokerTypeEnum brokerType);

    /**
     * Возвращает openapi схему компонента, используемого в рамках сервиса.
     * @param serviceName сервис, в рамках которого используется объект
     * @param schemaName имя объекта, может быть в виде полного имени либо ссылки (#/components/schemas/{schemaName})
     * @return openapi схему компонента
     */
    String getJsonSchema(String serviceName, String schemaName);

    /**
     * Возвращает информацию из файла документации, находящегося по переданному, относительному, пути
     * @param path относительный путь до файла документации
     * @return данные из файла
     */
    String getDoc(String path);

    @Getter
    @RequiredArgsConstructor
    class DocReferenced {

        public static final String DOC_PATH_PROP_NAME = "documentationPaths";

        public static final String DOC_PATH_PROP_SCHEMA = """
        "documentationPaths": {
            "type": "array",
            "items": {
                "type": "string",
            },
            "description": "List of paths to documentation files that contain references to this object. Example format: /pathLevel1/pathLevel2/**/doc.md. Use this path to retrieve documentation content by calling the getDocContent resource as docs://{this_path}"
        }
        """;

        private final Collection<String> documentationPaths;
    }

    @Getter
    class EventInfo extends DocReferenced {
        public static final String JSON_SCHEMA = """
        {
            "$schema": "http://json-schema.org/draft-07/schema#",
            "type": "object",
            "description": "Provides information about the object (event) and the components (such as services, topics, etc.) in which it is used."
            "required": ["name"],
            "properties": {
              "name": {
                "type": "string",
                "description": "Event name"
              },
              """
                + DocReferenced.DOC_PATH_PROP_SCHEMA + "," +
                """
                "services": {
                   "type": "array",
                   "items": {
                       "type": "string",
                   },
                   "description": "List of services in which this event used. Detailed information about services can be obtained by calling the `getServiceInfo` function."
                },
                "topics": {
                   "type": "array",
                   "items": {
                       "type": "string",
                   },
                   "description": "List of topics in which this event used. Detailed information about topics can be obtained by calling the `getTopicListeners` function."
                },
                "httpMethods": {
                   "type": "array",
                   "items": {
                       "type": "string",
                   },
                   "description": "List of HTTP methods in which this event used. Detailed information about HTTP methods can be obtained by calling the `getServiceHttpMethods` function."
                }
              }
          }""";

        private final String name;
        private final Collection<String> services;
        private final Collection<String> topics;
        private final Collection<String> httpMethods;

        public EventInfo(
                Collection<String> documentationPaths,
                String name,
                Collection<String> services,
                Collection<String> topics,
                Collection<String> httpMethods
        ) {
            super(documentationPaths);
            this.name = name;
            this.services = services;
            this.topics = topics;
            this.httpMethods = httpMethods;
        }
    }

    @Getter
    class HttpMethodsInfo extends DocReferenced {

        public static final String JSON_SCHEMA = """
        {
            "$schema": "http://json-schema.org/draft-07/schema#",
            "type": "object",
            "description": "Provides information about the HTTP methods, used in service."
            "properties": {
              "paths": {
                "type": "string",
                "description": "Openapi paths"
              },
              """
                + DocReferenced.DOC_PATH_PROP_SCHEMA + "," +
                """
              }
          }""";

        private final String paths;

        public HttpMethodsInfo(Collection<String> documentationPaths, String paths) {
            super(documentationPaths);
            this.paths = paths;
        }
    }

    @Getter
    class ServiceInfo extends DocReferenced {
        public static final String JSON_SCHEMA = """
        {
            "$schema": "http://json-schema.org/draft-07/schema#",
            "type": "object",
            "description": "Provide a description of which service listens to which topic, how it does so, and what event object is used for this purpose."
            "required": ["name", "httpApiUsed", "listenBrokers"],
            "properties": {
              "name": {
                "type": "string",
                "description": "Service name"
              },
              "description": {
                "type": "string",
                "description": "Description of this service"
              },
              """
                + DocReferenced.DOC_PATH_PROP_SCHEMA + "," +
                """
                "httpApiUsed": {
                  "type": "boolean",
                  "description": "Determines whether this service has HTTP API methods."
                },
                "listenBrokers": {
                  "type": "boolean",
                  "description": "Determines whether this service work with any broker message provider (e.g. kafka, jms...)."
                },
                "events": {
                  "type": "array",
                  "items": {
                      "type": "string",
                  }
                  "description": "List of objects which used for interaction between service and message broker or http. Detail information about object`s json schema available in getEventJsonSchema resource."
                }
              }
          }""";

        private final String name;
        private final String description;
        private final boolean httpApiUsed;
        private final boolean listenBrokers;
        private final Collection<String> events;

        public ServiceInfo(
                Collection<String> documentationPaths,
                String name,
                String description,
                boolean httpApiUsed,
                boolean listenBrokers,
                Collection<String> events
        ) {
            super(documentationPaths);
            this.name = name;
            this.description = description;
            this.httpApiUsed = httpApiUsed;
            this.listenBrokers = listenBrokers;
            this.events = events;
        }
    }

    @Getter
    class TopicListener extends DocReferenced {
        public static final String JSON_SCHEMA = """
        {
            "$schema": "http://json-schema.org/draft-07/schema#",
            "type": "object",
            "description": "Provide a description of which service listens to which topic, how it does so, and what event object is used for this purpose."
            "examples": "{"topic": "group", "service": "payment", "listenType": "consume", "eventName": "PayDto"}"
            "required": ["topic", "service", "listenType", "brokerType", "eventName"],
            "properties": {
              "topic": {
                "type": "string",
                "description": "Message broker topic"
              },
              """
                + DocReferenced.DOC_PATH_PROP_SCHEMA + "," +
                """
                "service": {
                  "type": "string",
                  "description": "Service name, who listening topic"
                },
                "listenType": {
                  "type": "string",
                  "enum": ["consume", "produce", "all"],
                  "description": "Information about how this service working with this topic. consume - just requesting message from broker, produce - just sending message to broker. all - requesting and sending."
                },
                "brokerType": {
                  "type": "string",
                  "enum": ["KAFKA", "JMS", "RABBITMQ", "UNDEFINED"],
                  "description": "Type of broker message, where available current topic. The value "undefined" means that an unknown type of message broker is being used."
                },
                "eventName": {
                  "type": "string",
                  "description": "Object component which used for interaction between service and message broker. Detail information about object`s json schema available in getEventJsonSchema resource."
                }
              }
          }""";

        public enum ListenType {
            consume,
            produce,
            all
        }

        private final String topic;
        private final String service;
        private final ListenType listenType;
        private final NodeDTO.BrokerTypeEnum brokerType;
        private final String eventName;

        public TopicListener(
                Collection<String> documentationPaths,
                String topic,
                String service,
                ListenType listenType,
                NodeDTO.BrokerTypeEnum brokerType,
                String eventName
        ) {
            super(documentationPaths);
            this.topic = topic;
            this.service = service;
            this.listenType = listenType;
            this.brokerType = brokerType;
            this.eventName = eventName;
        }
    }
}
