package pro.axenix_innovation.axenapi.web.api;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessage;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.EventGraphService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.PathsService;
import pro.axenix_innovation.axenapi.web.service.docs.SpecService;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.util.EventGraphStorage;
import pro.axenix_innovation.axenapi.web.validate.CalculateAllPathsValidator;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

@Slf4j
@Validated
@RestController
@RequiredArgsConstructor
public class AxenAPIEventGraphController implements EventGraphApi {

    private final MessageHelper messageHelper;
    private final MessageSource messageSource;
    private final SpecService specService;
    private final EventGraphStorage storage;
    private final EventGraphService eventGraphService;
    private final GitCommandService gitCommandService;
    private final LocalGitRepositoryService localGitRepositoryService;
    private final PathsService pathsService;

    /**
     * Uploads a list of files and returns the event graph.
     * files should be json or yaml (yml) file. Content - openapi specification >= 3.0.0 version.
     * Specification should be in AxenAPI format
     *
     * @param files (required)
     * @return graph by specifications
     */

    @Override
    public ResponseEntity<EventGraphDTO> addServiceToGraphPost(
            @RequestPart("files") List<MultipartFile> files,
            @RequestPart("eventGraph") @Valid EventGraphDTO eventGraph) {

        EventGraphDTO updatedGraph = eventGraphService.addServiceToGraph(files, eventGraph);

        if (updatedGraph.equals(eventGraph)) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(updatedGraph);
        }

        return ResponseEntity.ok(updatedGraph);
    }

    @Override
    public ResponseEntity calculateAllPathsPost(
            @Valid CalculateAllPathsPostRequest request
    ) {
        if (CalculateAllPathsValidator.isInvalid(request)) {
            return ResponseEntity.badRequest().body(
                    BaseResponse.builder()
                            .message(messageHelper.getMessage(RESP_ERROR_INVALID_REQ_PARAMS.getMessageKey()))
                            .code(RESP_ERROR_INVALID_REQ_PARAMS.getCode())
                            .build()
            );
        }

        GenerateSpecPost200Response validationResponse = specService.validateAndGenerateSpec(request.getEventGraph(), "json");

        if (!"OK".equals(validationResponse.getStatus())) {
            return ResponseEntity.badRequest().body(
                    BaseResponse.builder()
                            .message(validationResponse.getMessage())
                            .code(validationResponse.getCode())
                            .build()
            );
        }

        List<List<LinkDTO>> paths = pathsService.findAllPaths(
                request.getEventGraph(),
                request.getFrom(),
                request.getTo()
        );

        Set<String> uniqueTags = pathsService.extractUniqueTags(paths);

        AppCodeMessage codeMessage = paths.isEmpty()
                ? RESP_OK_PATH_NO_FOUND_FROM_TO.withArgs(request.getFrom(), request.getTo())
                : RESP_OK_PATH_FOUND_FROM_TO.withArgs(paths.size(), request.getFrom(), request.getTo());

        return ResponseEntity.ok(
                CalculateAllPathsPost200Response.builder()
                        .paths(paths)
                        .uniqueTags(uniqueTags)
                        .code(codeMessage.getEnumItem().getCode())
                        .message(messageHelper.getMessage(codeMessage.getEnumItem().getMessageKey(),
                                codeMessage.getArgs()))
                        .build()
        );
    }

    @Override
    public ResponseEntity getServiceSpecificationPost(
            @Valid GetServiceSpecificationPostRequest getServiceSpecificationPostRequest) {
        EventGraphDTO eventGraph = getServiceSpecificationPostRequest.getEventGraph();
        UUID serviceNodeId = getServiceSpecificationPostRequest.getServiceNodeId();

        String specByServiceId = specService.getSpecByServiceId(eventGraph, serviceNodeId);
        return ResponseEntity.status(HttpStatus.OK).body(GetServiceSpecificationPost200Response.builder()
                .serviceNodeId(serviceNodeId)
                .specification(specByServiceId)
                .build());
    }

    @Override
    public ResponseEntity<EventGraphDTO> updateServiceSpecificationPost(
            @Valid @RequestBody UpdateServiceSpecificationPostRequest request) {

        EventGraphDTO updatedGraph;
        updatedGraph = eventGraphService.updateServiceSpecification(request);

        return ResponseEntity.ok(updatedGraph);
    }

    @Override
    public ResponseEntity<BaseResponse> saveEventGraph(EventGraphDTO eventGraphDTO
    ) {
        if (eventGraphDTO == null || eventGraphDTO.getNodes() == null || eventGraphDTO.getLinks() == null) {
            BaseResponse errorResponse = new BaseResponse();
            errorResponse.setCode(AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO.getCode());
            errorResponse.setMessage(messageSource.getMessage(
                    AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO.getMessageKey(),
                    null,
                    LocaleContextHolder.getLocale()
            ));
            errorResponse.setStatus("ERROR");
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
        }

        storage.save(eventGraphDTO);

        BaseResponse successResponse = new BaseResponse();
        successResponse.setCode(AppCodeMessageKey.SUCCESS_EVENT_GRAPH_SAVED.getCode());
        successResponse.setMessage(messageSource.getMessage(
                AppCodeMessageKey.SUCCESS_EVENT_GRAPH_SAVED.getMessageKey(),
                null,
                LocaleContextHolder.getLocale()
        ));
        successResponse.setStatus("OK");

        return ResponseEntity.status(HttpStatus.CREATED).body(successResponse);
    }

    @Override
    public ResponseEntity<SaveEventGraphToRepoResponse> saveEventGraphToRepositoryPost(EventGraphDTO eventGraphDTO) {
        log.info(messageHelper.getMessage("axenapi.info.save.event.graph.start"));
        if (!localGitRepositoryService.isRepositoryExists()) {
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_CLONED);
        }
        String relativeFilePath = eventGraphService.saveEventGraphToRepository(eventGraphDTO);
        gitCommandService.addFile(relativeFilePath);
        log.info(messageHelper.getMessage("axenapi.info.save.event.graph.success", relativeFilePath));

        return ResponseEntity.ok().body(
                SaveEventGraphToRepoResponse.builder()
                        .relativeFilePath(relativeFilePath)
                        .build()
        );
    }
}