package pro.axenix_innovation.axenapi.web.api;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.*;
import pro.axenix_innovation.axenapi.web.exception.git.GitExceptionNoChanges;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.*;
import pro.axenix_innovation.axenapi.web.service.docs.AllServicePdfGenerationService;
import pro.axenix_innovation.axenapi.web.service.docs.ExportService;
import pro.axenix_innovation.axenapi.web.service.docs.SpecService;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.util.EventGraphStorage;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_EMPTY_ARCHIVE_GEN;

@Slf4j
@Validated
@RestController
@RequiredArgsConstructor
@Profile("local")
public class AxenAPIDocumentationController implements DocumentationApi {

    private final MessageHelper messageHelper;
    private final SpecService specService;
    private final CodeService codeService;
    private final AllServicePdfGenerationService allServicePdfGenerationService;
    private final LocalDocumentationProvider localDocumentationProvider;
    private final FileDocumentService fileDocumentService;
    private final GitCommandService gitCommandService;
    private final EventGraphStorage eventGraphStorage;
    private final ExportService exportService;

    @Override
    public ResponseEntity documentationPagesPost(@Valid @RequestBody CreateDocumentPageRequest createDocumentPageRequest) {
        try {
            CreateDocumentPageResponse response = localDocumentationProvider.createPage(createDocumentPageRequest);

            HttpHeaders headers = new HttpHeaders();
            headers.add("Location", response.getRelativePath());

            DocumentationPageInfo pageInfo = localDocumentationProvider.getPageInfoByContentPath(response.getRelativePath());
            return ResponseEntity.status(HttpStatus.CREATED).headers(headers).body(pageInfo);

        } catch (PageConflictException e) {
            BaseResponse error = new BaseResponse(
                    e.getAppCodeMessageKey().getCode(),
                    e.getAppCodeMessageKey().getMessageKey(),
                    "ERROR"
            );
            return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
        } catch (InvalidRequestException e) {
            BaseResponse error = new BaseResponse(
                    e.getAppCodeMessageKey().getCode(),
                    e.getAppCodeMessageKey().getMessageKey(),
                    "ERROR"
            );
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
        } catch (BadRequestException e) {
            BaseResponse error = new BaseResponse(
                    e.getAppCodeMessageKey().getCode(),
                    e.getAppCodeMessageKey().getMessageKey(),
                    "ERROR"
            );
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
        } catch (AxenApiException e) {
            BaseResponse error = new BaseResponse(
                    e.getAppCodeMessageKey().getCode(),
                    e.getAppCodeMessageKey().getMessageKey(),
                    "ERROR"
            );
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        } catch (Exception e) {
            BaseResponse error = new BaseResponse(500, "Внутренняя ошибка при создании страницы", "ERROR");
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }

    @Override
    public ResponseEntity generateSpecPost(
            @Valid @RequestBody EventGraphDTO eventGraphDTO,
            @RequestParam(value = "format", required = false, defaultValue = "json") String format
    ) {
        GenerateSpecPost200Response response = specService.generateSpec(eventGraphDTO, format);

        return ResponseEntity.ok(response);
    }

    @Override
    public ResponseEntity<Resource> generateCodePost(
            @Valid @RequestBody GenerateCodeRequest request) {

        EventGraphDTO eventGraph = request.getEventGraph();
        List<UUID> serviceIds = request.getServiceIds();
        Map<String, String> brokerUrls = request.getBrokerUrls();

        List<String> nodeNames = eventGraph.getNodes().stream()
                .map(NodeDTO::getName)
                .toList();

        log.info(messageHelper.getMessage("axenapi.info.obtain.graph.node.link",
                eventGraph.getNodes().size(),
                eventGraph.getLinks().size(),
                nodeNames));

        byte[] generatedCode = codeService.generateCode(eventGraph, serviceIds, brokerUrls);

        if (generatedCode == null || generatedCode.length == 0) {
            log.warn(messageHelper.getMessage(WARN_EMPTY_ARCHIVE_GEN));
            return ResponseEntity.noContent().build();
        }

        log.info(messageHelper.getMessage("axenapi.info.method.generate.code.return.archive", generatedCode.length));

        ByteArrayResource resource = new ByteArrayResource(generatedCode);

        HttpHeaders httpHeaders = new HttpHeaders();
        httpHeaders.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        httpHeaders.setContentDispositionFormData("attachment", "archive.zip");

        return ResponseEntity.ok()
                .headers(httpHeaders)
                .body(resource);
    }

    @Override
    public ResponseEntity<GenerateMarkdownPost200Response> generateMarkdownPost(
        @Valid @RequestBody EventGraphDTO graph,
        @RequestParam(value = "serviceIds", required = false) List<UUID> serviceIds) {

        return ResponseEntity.ok(
            exportService.generateMd(
                new EventGraphFacade(graph),
                serviceIds
            )
        );
    }

    @Override
    public ResponseEntity<GenerateDocxPost200Response> generateDocxPost(
        @Valid @RequestBody EventGraphDTO graph,
        @RequestParam(value = "serviceIds", required = false) List<UUID> serviceIds) {

        return ResponseEntity.ok(
            exportService.generateDocx(
                new EventGraphFacade(graph),
                serviceIds
            )
        );
    }

    @Override
    public ResponseEntity<GeneratePdfPost200Response> generatePdfPost(
        @Valid @RequestBody EventGraphDTO graph,
        @RequestParam(value = "serviceIds", required = false) List<UUID> serviceIds) {

        return ResponseEntity.ok(
            exportService.generatePdf(
                new EventGraphFacade(graph),
                serviceIds
            )
        );
    }

    @Override
    public ResponseEntity<Resource> generateAllServicePdfPost(@Valid @RequestBody EventGraphDTO eventGraphDTO) {
        AllServicePdf allPdf = allServicePdfGenerationService.generateAllServicesPDF(eventGraphDTO);
        byte[] pdfBytes = allPdf.getCombinedPdfBytes();

        String filename = "documentation_" + UUID.randomUUID() + ".pdf";

        ByteArrayResource resource = new ByteArrayResource(pdfBytes);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(resource);
    }

    @Override
    public ResponseEntity documentationPagesRenamePost(
            @Valid @RequestBody RenameDocumentPageRequest renameDocumentPageRequest
    ) {
        try {
            RenameDocumentPageResponse response = localDocumentationProvider.renamePage(renameDocumentPageRequest);

            HttpHeaders headers = new HttpHeaders();
            headers.add("Content-Location", response.getRelativePath());
            return ResponseEntity.ok().headers(headers).body(response);

        } catch (PageNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (PageConflictException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (InvalidRequestException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (AxenApiException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(AppCodeMessageKey.RESP_ERROR_SERVER_RENAME_PAGE.getCode())
                            .message(messageHelper.getMessage(
                                    AppCodeMessageKey.RESP_ERROR_SERVER_RENAME_PAGE.getMessageKey(),
                                    e.getMessage()
                            ))
                            .build()
            );
        }
    }

    @Override
    public ResponseEntity documentationPagesMovePost(
            @Valid @RequestBody MoveDocumentPageRequest request
    ) {
        try {
            MoveDocumentPageResponse response = localDocumentationProvider.movePage(request);

            HttpHeaders headers = new HttpHeaders();
            headers.add("Content-Location", response.getRelativePath());
            return ResponseEntity.ok().headers(headers).body(response);

        } catch (PageNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (InvalidRequestException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (Exception e) {
            log.error("Ошибка при перемещении страницы", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(AppCodeMessageKey.RESP_ERROR_SERVER_MOVE_PAGE.getCode())
                            .message(messageHelper.getMessage(
                                    AppCodeMessageKey.RESP_ERROR_SERVER_MOVE_PAGE.getMessageKey(),
                                    e.getMessage()
                            ))
                            .build()
            );
        }
    }

    @Override
    public ResponseEntity documentationPagesDelete(
            @Valid @RequestBody DeleteDocumentPageRequest request
    ) {
        try {
            DeleteDocumentPageResponse response = localDocumentationProvider.deletePage(request);

            HttpHeaders headers = new HttpHeaders();
            headers.add("X-Parent-Has-Children", String.valueOf(response.getParentHasChildren()));
            return ResponseEntity.ok().headers(headers).body(response);

        } catch (PageNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (InvalidRequestException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (Exception e) {
            log.error("Ошибка при удалении страницы", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(AppCodeMessageKey.RESP_ERROR_SERVER_DELETE_PAGE.getCode())
                            .message(messageHelper.getMessage(
                                    AppCodeMessageKey.RESP_ERROR_SERVER_DELETE_PAGE.getMessageKey(),
                                    e.getMessage()
                            ))
                            .build()
            );
        }
    }

    @Override
    public ResponseEntity documentationPagesLinkPost(
            @Valid @RequestBody AddPageLinkRequest addPageLinkRequest) {
        try {
            if (addPageLinkRequest.getEventGraph() == null) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                        BaseResponse.builder()
                                .status("ERROR")
                                .code(AppCodeMessageKey.RESP_ERROR_VALID_EVENT_GRAPH_NULL.getCode())
                                .message(messageHelper.getMessage(AppCodeMessageKey.RESP_ERROR_VALID_EVENT_GRAPH_NULL.getMessageKey()))
                                .build()
                );
            }

            EventGraphDTO updatedGraph = localDocumentationProvider.linkPageToGraph(addPageLinkRequest);
            eventGraphStorage.save(updatedGraph);
            return ResponseEntity.ok(updatedGraph);

        } catch (PageNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (InvalidRequestException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (BadRequestException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (AxenApiException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(AppCodeMessageKey.RESP_UNEXPECTED_ERROR.getCode())
                            .message(messageHelper.getMessage(AppCodeMessageKey.RESP_UNEXPECTED_ERROR.getMessageKey(), e.getMessage()))
                            .build()
            );
        }
    }

    @Override
    public ResponseEntity documentationPagesLinksValidatePost(Object body) {
        try {
            ValidateLinksResponse resp = localDocumentationProvider.validateLinks();
            return ResponseEntity.ok(resp);
        } catch (BadRequestException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (AxenApiException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(e.getAppCodeMessageKey().getCode())
                            .message(messageHelper.getMessage(e))
                            .build()
            );
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    BaseResponse.builder()
                            .status("ERROR")
                            .code(AppCodeMessageKey.RESP_UNEXPECTED_ERROR.getCode())
                            .message(messageHelper.getMessage(AppCodeMessageKey.RESP_UNEXPECTED_ERROR.getMessageKey(), e.getMessage()))
                            .build()
            );
        }
    }

    @Override
    public ResponseEntity<AddFileDocumentPageResponse> documentationPagesFilePost(String targetFileDirectory, MultipartFile file) {
        log.info(messageHelper.getMessage("axenapi.info.add.doc.file.start", targetFileDirectory));
        String relativeFilePath = fileDocumentService.addFileToDocumentPage(file, targetFileDirectory);

        try {
            gitCommandService.addFile(relativeFilePath);
            log.info(messageHelper.getMessage("axenapi.info.add.doc.file.success", relativeFilePath));
        } catch (GitExceptionNoChanges e) {
            log.info(messageHelper.getMessage("axenapi.info.add.doc.file.success", relativeFilePath));
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(
                AddFileDocumentPageResponse.builder()
                        .relativeFilePath(relativeFilePath)
                        .build()
        );
    }

    @Override
    public ResponseEntity documentationPagesFileDelete(@Valid @RequestBody DeleteFileDocumentPageRequest request) {
        String relativeFilePath = request.getRelativeFilePath();

        log.info(messageHelper.getMessage("axenapi.info.delete.doc.file.start", relativeFilePath));
        fileDocumentService.deleteFileFromDocumentPage(relativeFilePath);
        
        try {
            gitCommandService.addFile(relativeFilePath);
            log.info(messageHelper.getMessage("axenapi.info.delete.doc.file.success", relativeFilePath));
        } catch (GitExceptionNoChanges e) {
            // Если файл уже удален из git или не изменился, это не ошибка для удаления
            log.info(messageHelper.getMessage("axenapi.info.delete.doc.file.success", relativeFilePath));
        }

        return ResponseEntity.ok().build();
    }

}
