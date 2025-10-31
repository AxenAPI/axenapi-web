package pro.axenix_innovation.axenapi.web.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessage;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.docs.SpecService;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.validate.CalculateAllPathsValidator;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.REPOSITORY_NOT_CLONED;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.RESP_ERROR_INVALID_REQ_PARAMS;

@Service
@RequiredArgsConstructor
public class EventGraphActionsService {

    private final EventGraphService eventGraphService;
    private final PathsService pathsService;
    private final SpecService specService;
    private final MessageHelper messageHelper;
    private final LocalGitRepositoryService localGitRepositoryService;
    private final GitCommandService gitCommandService;

    public EventGraphDTO addServiceToGraph(List<MultipartFile> files, EventGraphDTO eventGraph) {
        return eventGraphService.addServiceToGraph(files, eventGraph);
    }

    public CalculateAllPathsPost200Response calculateAllPaths(CalculateAllPathsPostRequest request) {
        if (CalculateAllPathsValidator.isInvalid(request)) {
            throw new BadRequestException(RESP_ERROR_INVALID_REQ_PARAMS);
        }

        GenerateSpecPost200Response validationResponse = specService.validateAndGenerateSpec(request.getEventGraph(), "json");

        if (!"OK".equals(validationResponse.getStatus())) {
            // This is not ideal, we are throwing a generic exception.
            // A more specific exception should be created and handled.
            throw new RuntimeException(validationResponse.getMessage());
        }

        List<List<LinkDTO>> paths = pathsService.findAllPaths(
                request.getEventGraph(),
                request.getFrom(),
                request.getTo()
        );

        Set<String> uniqueTags = pathsService.extractUniqueTags(paths);

        AppCodeMessage codeMessage = paths.isEmpty()
                ? AppCodeMessageKey.RESP_OK_PATH_NO_FOUND_FROM_TO.withArgs(request.getFrom(), request.getTo())
                : AppCodeMessageKey.RESP_OK_PATH_FOUND_FROM_TO.withArgs(paths.size(), request.getFrom(), request.getTo());

        return CalculateAllPathsPost200Response.builder()
                .paths(paths)
                .uniqueTags(uniqueTags)
                .code(codeMessage.getEnumItem().getCode())
                .message(messageHelper.getMessage(codeMessage.getEnumItem().getMessageKey(), codeMessage.getArgs()))
                .build();
    }

    public GetServiceSpecificationPost200Response getServiceSpecification(GetServiceSpecificationPostRequest request) {
        String specByServiceId = specService.getSpecByServiceId(request.getEventGraph(), request.getServiceNodeId());
        return GetServiceSpecificationPost200Response.builder()
                .serviceNodeId(request.getServiceNodeId())
                .specification(specByServiceId)
                .build();
    }

    public EventGraphDTO updateServiceSpecification(UpdateServiceSpecificationPostRequest request) {
        return eventGraphService.updateServiceSpecification(request);
    }

    public SaveEventGraphToRepoResponse saveEventGraphToRepository(EventGraphDTO eventGraphDTO) {
        if (!localGitRepositoryService.isRepositoryExists()) {
            throw new BadRequestException(REPOSITORY_NOT_CLONED);
        }
        String relativeFilePath = eventGraphService.saveEventGraphToRepository(eventGraphDTO);
        gitCommandService.addFile(relativeFilePath);
        return SaveEventGraphToRepoResponse.builder()
                .relativeFilePath(relativeFilePath)
                .build();
    }
}
