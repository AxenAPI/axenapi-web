package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.eventGraph.NotServiceNodeException;
import pro.axenix_innovation.axenapi.web.exception.eventGraph.OpenAPISpecParseException;
import pro.axenix_innovation.axenapi.web.exception.file.FileException;
import pro.axenix_innovation.axenapi.web.exception.file.FileStorageException;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.util.ProcessingFiles;
import pro.axenix_innovation.axenapi.web.util.SolidOpenAPITranslator;
import pro.axenix_innovation.axenapi.web.validate.EventGraphDTOValidator;
import pro.axenix_innovation.axenapi.web.validate.OpenApiValidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class EventGraphService {

    public static final String EVENT_GRAPH_DIRECTORY = "eventgraph";
    public static final String EVENT_GRAPH_FILE_NAME = "eventgraph.json";

    private final ObjectMapper objectMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private final LocalGitRepositoryService localGitRepositoryService;
    private final MessageHelper messageHelper;
    private final GraphManipulationService graphManipulationService;

    public EventGraphDTO addServiceToGraph(List<MultipartFile> files, EventGraphDTO eventGraph) {
        EventGraphDTO updatedGraph = initGraph(eventGraph);
        List<ErrorDTO> errors = new ArrayList<>();

        for (MultipartFile file : files) {
            try {
                if (file.isEmpty()) {
                    errors.add(new ErrorDTO("File: " + file.getOriginalFilename(), "File is empty"));
                    continue;
                }

                if (!OpenApiValidator.validateOpenApiSpec(file)) {
                    errors.add(new ErrorDTO("File: " + file.getOriginalFilename(), "Invalid OpenAPI format"));
                    continue;
                }

                ObjectMapper fileObjectMapper = getObjectMapperByFilename(file.getOriginalFilename());

                EventGraphDTO newGraph = ProcessingFiles.processFile(file, fileObjectMapper, messageHelper);
                if (newGraph == null) {
                    continue;
                }
                updatedGraph = addGraphToService(updatedGraph, newGraph, errors);
            } catch (IllegalArgumentException e) {
                errors.add(new ErrorDTO("File: " + file.getOriginalFilename(),
                        "Invalid OpenAPI format"));
                log.warn(messageHelper.getMessage(WARN_INVALID_OPEN_API_FORMAT_TITLE, file.getOriginalFilename()), e);
            } catch (Exception e) {
                errors.add(new ErrorDTO("File: " + file.getOriginalFilename(),
                        "Unknown error occurred"));
                log.error(messageHelper.getMessage(ERROR_UNKNOWN_ERROR_PROC_FILE, file.getOriginalFilename()), e);
            }
        }

        return handleResult(updatedGraph, errors, files.size(), eventGraph);
    }

    private EventGraphDTO addGraphToService(EventGraphDTO oldGraph, EventGraphDTO newGraph, List<ErrorDTO> errors) {
        String serviceName = newGraph.getName();

        if (serviceName == null || serviceName.isEmpty()) {
            errors.add(new ErrorDTO("File: some_file", "Service name is missing"));
            return null;
        }

        boolean serviceExists = oldGraph.getNodes() != null && oldGraph.getNodes().stream()
                .anyMatch(node -> NodeDTO.TypeEnum.SERVICE.equals(node.getType()) && serviceName.equals(node.getName()));

        if (serviceExists) {
            log.info(messageHelper.getMessage("axenapi.info.updating.exist.service", serviceName));
            oldGraph = graphManipulationService.removeServiceByName(oldGraph, serviceName);
        }

        return EventGraphFacade.merge(oldGraph, newGraph, messageHelper);
    }

    public EventGraphDTO updateServiceSpecification(UpdateServiceSpecificationPostRequest request) throws OpenAPISpecParseException, NotServiceNodeException {
        if (request.getSpecification() == null || request.getSpecification().trim().isEmpty()) {
            log.error("Specification is empty");
            throw new OpenAPISpecParseException("Specification is empty", ERROR_PARSE_OPEN_API_SPEC_FAIL);
        }
        EventGraphDTO updatedGraph = initGraph(request.getEventGraph());
        List<ErrorDTO> errors = new ArrayList<>();
        EventGraphFacade graphFacade = new EventGraphFacade(updatedGraph);
        NodeDTO nodeById = graphFacade.getNodeById(request.getServiceNodeId());
        if (nodeById == null || nodeById.getType() != NodeDTO.TypeEnum.SERVICE) {
            throw new NotServiceNodeException(request.getServiceNodeId());
        }
        EventGraphFacade eventGraphFacade = SolidOpenAPITranslator.parseOPenAPI(request.getSpecification(), request.getServiceNodeId(), messageHelper);
        if (eventGraphFacade == null || eventGraphFacade.eventGraph() == null || eventGraphFacade.eventGraph().getName() == null || eventGraphFacade.eventGraph().getName().trim().isEmpty()) {
            log.error("Service name is missing in specification");
            throw new OpenAPISpecParseException("Service name is missing in specification", ERROR_PARSE_OPEN_API_SPEC_FAIL);
        }
        try {
            updatedGraph = graphManipulationService.removeService(updatedGraph, request.getServiceNodeId(), "");
            updatedGraph = graphManipulationService.filterUnusedEvents(updatedGraph);
            EventGraphDTO result = addGraphToService(updatedGraph, eventGraphFacade.eventGraph(), errors);
            return handleResult(result, errors, 1, request.getEventGraph());
        } catch (OpenAPISpecParseException e) {
            throw new OpenAPISpecParseException(e.getMessage(), request.getEventGraph(), null, ERROR_PARSE_OPEN_API_SPEC_FAIL);
        } catch (NotServiceNodeException e) {
            throw new NotServiceNodeException(request.getServiceNodeId());
        }
    }

    public String saveEventGraphToRepository(EventGraphDTO eventGraphDTO) {
        try {
            if (eventGraphDTO == null) {
                throw new IllegalArgumentException("EventGraphDTO cannot be null");
            }

            Path repoBaseDir = Paths
                    .get(localGitRepositoryService.getRepositoryLocalPath())
                    .toAbsolutePath()
                    .normalize()
                    .resolve(EVENT_GRAPH_DIRECTORY);

            if (!Files.exists(repoBaseDir)) {
                Files.createDirectories(repoBaseDir);
            }

            Path filePath = repoBaseDir.resolve(EVENT_GRAPH_FILE_NAME);
            objectMapper.writeValue(filePath.toFile(), eventGraphDTO);

            return Paths.get(EVENT_GRAPH_DIRECTORY, EVENT_GRAPH_FILE_NAME).toString().replace("\\", "/");

        } catch (IOException e) {
            throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_SAVE_EVENT_GRAPH, e.getMessage());
        } catch (Exception e) {
            throw new FileException(e.getMessage());
        }
    }


    private EventGraphDTO initGraph(EventGraphDTO existingGraph) {
        return existingGraph != null ? existingGraph : new EventGraphDTO();
    }

    private EventGraphDTO handleResult(EventGraphDTO updatedGraph, List<ErrorDTO> errors,
                                       int totalItems, EventGraphDTO originalGraph) {
        if (errors.size() == totalItems) {
            log.warn(messageHelper.getMessage(WARN_ALL_ITEMS_HAD_ERRORS));
            originalGraph.setErrors(errors);
            return originalGraph;
        }

        errors.addAll(EventGraphDTOValidator.collectEventGraphErrors(updatedGraph));
        if (!errors.isEmpty()) {
            updatedGraph.setErrors(errors);
        }

        return updatedGraph;
    }

    private ObjectMapper getObjectMapperByFilename(String filename) {
        if (filename != null && (filename.endsWith(".yaml") || filename.endsWith(".yml"))) {
            return new ObjectMapper(new YAMLFactory());
        } else {
            return new ObjectMapper();
        }
    }
}
