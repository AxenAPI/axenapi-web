package pro.axenix_innovation.axenapi.web.exception.api;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pro.axenix_innovation.axenapi.web.exception.*;
import pro.axenix_innovation.axenapi.web.exception.docs.*;
import pro.axenix_innovation.axenapi.web.exception.downloadFile.DownloadFileException;
import pro.axenix_innovation.axenapi.web.exception.downloadFile.FileNotFoundException;
import pro.axenix_innovation.axenapi.web.exception.eventGraph.CalculatePathException;
import pro.axenix_innovation.axenapi.web.exception.eventGraph.NotServiceNodeException;
import pro.axenix_innovation.axenapi.web.exception.eventGraph.OpenAPISpecParseException;
import pro.axenix_innovation.axenapi.web.exception.file.FileException;
import pro.axenix_innovation.axenapi.web.exception.file.FileStorageException;
import pro.axenix_innovation.axenapi.web.exception.git.*;
import pro.axenix_innovation.axenapi.web.model.BaseResponse;
import pro.axenix_innovation.axenapi.web.model.ErrorDTO;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import static org.eclipse.jetty.http.HttpStatus.Code.BAD_REQUEST;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class ControllerExceptionHandler {

    private final MessageHelper messageHelper;

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<BaseResponse> handleIllegalArgumentException(IllegalArgumentException e) {
        BaseResponse errorResponse = BaseResponse.builder()
                .status("ERROR")
                .message(e.getMessage())
                .build();

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(SpecGenerationException.class)
    public ResponseEntity handleSpecGenerationException(SpecGenerationException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getResponse());
    }

    @ExceptionHandler(DocsGenerationException.class)
    public ResponseEntity handleDocsGenerationException(DocsGenerationException e) {
        log.error("Generation error: {}", e.getMessage());

        var appCodeMessageKey = e.getAppCodeMessageKey();
        var error = BaseResponse.builder()
                .status("ERROR")
                .code(appCodeMessageKey.getCode())
                .message( messageHelper.getMessage(appCodeMessageKey.getMessageKey()))
                .build();

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
    }

    @ExceptionHandler(AllPdfGenerationException.class)
    public ResponseEntity handleAllPdfGenerationException(AllPdfGenerationException e) {
        log.error("All Service PDF generation error: {}", e.getMessage());

        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .header("Content-Type", "application/json")
                .body(new ByteArrayResource(e.getMessage().getBytes()));
    }

    @ExceptionHandler(FileNotFoundException.class)
    public ResponseEntity handleFileNotFoundException(FileNotFoundException e) {
        log.warn(messageHelper.getMessage(WARN_FILE_NOT_FOUND, e.getFileId(), e.getMessage()));
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                BaseResponse.builder()
                        .code(WARN_FILE_NOT_FOUND.getCode())
                        .message(messageHelper.getMessage(
                                WARN_FILE_NOT_FOUND.getMessageKey(), e.getFileId(), e.getMessage())
                        )
                        .build()
        );
    }

    @ExceptionHandler(DownloadFileException.class)
    public ResponseEntity handleDownloadFileException(DownloadFileException e) {
        log.error(messageHelper.getMessage(e.getAppCodeMessageKey(), e.getFileId(), e.getMessage()), e);

        var appCodeMessageKey = e.getAppCodeMessageKey();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                BaseResponse.builder()
                        .code(appCodeMessageKey.getCode())
                        .message(messageHelper.getMessage(
                                appCodeMessageKey.getMessageKey(), e.getFileId(), e.getMessage())
                        )
                        .build()
        );
    }

    @ExceptionHandler(CalculatePathException.class)
    public ResponseEntity handleCalculatePathException(CalculatePathException e) {
        log.error(messageHelper.getMessage(ERROR_CALCULATE_PATH), e);

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                BaseResponse.builder()
                        .code(RESP_ERROR_CALCULATE_PATH.getCode())
                        .message(messageHelper.getMessage(RESP_ERROR_CALCULATE_PATH.getMessageKey(), e.getMessage()))
                        .build()
        );
    }

    @ExceptionHandler(OpenAPISpecParseException.class)
    public ResponseEntity handleOpenAPISpecParseExceptionException(OpenAPISpecParseException e) {
        var appCodeMessageKey = e.getAppCodeMessageKey();
        if (e.getEventGraphDTO() == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    BaseResponse.builder()
                            .code(appCodeMessageKey.getCode())
                            .message(messageHelper.getMessage(appCodeMessageKey.getMessageKey(), e.getMessage()))
                            .build()
            );
        }

        var updatedGraph = e.getEventGraphDTO();
        ErrorDTO error = ErrorDTO.builder()
                .fileName(e.getFileName())
                .errorMessage(e.getMessage())
                .build();
        updatedGraph.addErrorsItem(error);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(updatedGraph);
    }

    @ExceptionHandler(NotServiceNodeException.class)
    public ResponseEntity handleNotServiceNodeException(NotServiceNodeException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(null);
    }

    @ExceptionHandler(MarkdownException.class)
    public ResponseEntity handleMarkdownException(MarkdownException e) {
        BaseResponse error = new BaseResponse();
        error.setMessage(e.getMessage());
        return new ResponseEntity(error, e.getHttpStatus());
    }

    @ExceptionHandler(GitCloneException.class)
    public ResponseEntity handleGitCloneException(GitCloneException e) {
        log.error(messageHelper.getMessage("axenapi.resp.error.clone.doc.internal"), e);

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(BaseResponse.builder()
                        .code(ERROR_CLONE_DOC_INTERNAL.getCode())
                        .message(messageHelper.getMessage(ERROR_CLONE_DOC_INTERNAL.getMessageKey()))
                        .build());
    }

    @ExceptionHandler(GitBranchesException.class)
    public ResponseEntity handleGitBranchesException(GitBranchesException e) {
        var appCodeMessageKey = e.getAppCodeMessageKey();
        String msg = e.getMessage() != null ? e.getMessage() : "";
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        if ("Network error".equalsIgnoreCase(msg)) {
            status = HttpStatus.SERVICE_UNAVAILABLE;
        } else if ("Git API error".equalsIgnoreCase(msg)) {
            status = HttpStatus.BAD_GATEWAY;
        } else if ("IO error".equalsIgnoreCase(msg)) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }

        // Sanitize logs; do not log stacktrace to avoid noisy logs and sensitive details
        log.warn("GitBranchesException occurred (code={}, key={}, type={})", appCodeMessageKey.getCode(), appCodeMessageKey.getMessageKey(), msg);

        var error = BaseResponse.builder()
                .code(appCodeMessageKey.getCode())
                .message(messageHelper.getMessage(appCodeMessageKey.getMessageKey()))
                .build();

        return ResponseEntity.status(status).body(error);
    }

    @ExceptionHandler(GitException.class)
    public ResponseEntity handleGitException(GitException e) {
        var appCodeMessageKey = e.getAppCodeMessageKey();
        log.error(messageHelper.getMessage(appCodeMessageKey.getMessageKey(), e.getMessage()), e);

        return ResponseEntity.status(e.getHttpStatus()).body(
                BaseResponse.builder()
                        .code(appCodeMessageKey.getCode())
                        .message(messageHelper.getMessage(appCodeMessageKey.getMessageKey(), e.getMessage()))
                        .build()
        );
    }

    @ExceptionHandler(GitAuthorizationException.class)
    public ResponseEntity handleGitAuthorizationException(GitAuthorizationException e) {
        var appCodeMessageKey = e.getAppCodeMessageKey();
        String msg = e.getMessage() != null ? e.getMessage().toLowerCase() : "";

        HttpStatus status;
        if (msg.contains("forbidden") || msg.contains("permission denied") || msg.contains("access denied") || msg.contains("insufficient")) {
            status = HttpStatus.FORBIDDEN; // 403
            log.warn("Git authorization: forbidden (insufficient permissions)");
        } else {
            status = HttpStatus.UNAUTHORIZED; // 401
            log.warn("Git authorization: unauthorized (invalid token or authentication failed)");
        }

        var error = BaseResponse.builder()
                .code(appCodeMessageKey.getCode())
                .message(messageHelper.getMessage(appCodeMessageKey.getMessageKey()))
                .build();

        return ResponseEntity.status(status).body(error);
    }


    @ExceptionHandler(GitRepositoryException.class)
    public ResponseEntity<?> handleGitRepositoryException(GitRepositoryException e) {
        String message = e.getMessage();

        // Случай 1: невалидный URL
        if (message != null && message.contains("valid URL")) {
            return ResponseEntity.badRequest().body(
                    BaseResponse.builder()
                            .code(RESP_BAD_REQUEST.getCode())
                            .message(messageHelper.getMessage(RESP_BAD_REQUEST.getMessageKey(), message))
                            .build()
            );
        }

        // Случай 2: Недействительный или истекший токен
        if (message != null && message.contains("Invalid or expired Git token")) {
            return ResponseEntity.badRequest().body(
                    BaseResponse.builder()
                            .code(ERROR_INVALID_GIT_TOKEN.getCode())
                            .message(message)
                            .build()
            );
        }

        // Случай 3: URL уже существует
        if (message != null && message.contains("Repository with this URL already exists")) {
            return ResponseEntity.badRequest().body(
                    BaseResponse.builder()
                            .code(RESP_BAD_REQUEST.getCode())
                            .message(message)
                            .build()
            );
        }

        // Случай 3: local_path не уникален
        if (message != null && message.contains("local_path must be unique")) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(
                    BaseResponse.builder()
                            .code(RESP_CONFLICT.getCode())
                            .message(messageHelper.getMessage(RESP_CONFLICT.getMessageKey(), message))
                            .build()
            );
        }

        // Случай 4: всё остальное — действительно неожиданная ошибка
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                BaseResponse.builder()
                        .code(RESP_UNEXPECTED_ERROR.getCode())
                        .message(messageHelper.getMessage(RESP_UNEXPECTED_ERROR.getMessageKey(), message))
                        .build()
        );
    }

    @ExceptionHandler({NotFoundException.class, BadRequestException.class, FileStorageException.class})
    public ResponseEntity handleException(AxenApiException e) {
        var appCodeMessageKey = e.getAppCodeMessageKey();
        log.error(messageHelper.getMessage(appCodeMessageKey.getMessageKey(), e.getMessage()));

        var error = BaseResponse.builder()
                .code(appCodeMessageKey.getCode())
                .message(messageHelper.getMessage(appCodeMessageKey.getMessageKey(), e.getMessage()))
                .build();

        if (e instanceof NotFoundException) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
        }

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(RepositoryNotFoundException.class)
    public ResponseEntity handleRepositoryNotFoundExceptionException(RepositoryNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(BaseResponse.builder()
                        .code(e.getCode())
                        .message(messageHelper.getMessage(e.getMessageKey(), e.getMessage()))
                        .build());
    }

    @ExceptionHandler(CloneRepositoryNotFoundException.class)
    public ResponseEntity handleCloneRepositoryNotFoundException(CloneRepositoryNotFoundException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(BaseResponse.builder()
                        .code(RESP_ERROR_CLONE_DOC_REP.getCode())
                        .message(messageHelper.getMessage(e.getMessage()))
                        .build());
    }

    @ExceptionHandler(CloneBranchNotFoundException.class)
    public ResponseEntity handleCloneBranchNotFoundException(CloneBranchNotFoundException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(BaseResponse.builder()
                        .code(BRANCHES_ERROR_NOT_FOUND.getCode())
                        .message(messageHelper.getMessage(e.getMessage()))
                        .build());
    }

    @ExceptionHandler(GitExceptionNoChanges.class)
    public ResponseEntity<BaseResponse> handleGitExceptionNoChanges(GitExceptionNoChanges e) {
        return ResponseEntity.status(e.getStatus())
                .body(BaseResponse.builder()
                        .code(e.getAppCodeMessageKey().getCode())
                        .message(messageHelper.getMessage(e.getAppCodeMessageKey().getMessageKey(), e.getMessage()))
                        .build());
    }

    @ExceptionHandler(FileException.class)
    public ResponseEntity<BaseResponse> handleFileException(FileException e) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(BaseResponse.builder()
                        .message(messageHelper.getMessage(e.getMessage()))
                        .build());
    }

    @ExceptionHandler(GitRebaseException.class)
    public ResponseEntity<BaseResponse> handleGitRebaseException(GitRebaseException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(BaseResponse.builder()
                        .message(e.getMessage())
                        .build());
    }

    @ExceptionHandler(GitNetworkException.class)
    public ResponseEntity<BaseResponse> handleGitNetworkException(GitNetworkException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                .body(BaseResponse.builder()
                        .code(e.getAppCodeMessageKey().getCode())
                        .message(messageHelper.getMessage(e.getAppCodeMessageKey().getMessageKey(), e.getMessage()))
                        .build());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<BaseResponse> handleIllegalState(IllegalStateException e) {
        String messageKey = e.getMessage();
        BaseResponse error = BaseResponse.builder()
                .code(RESP_ERROR_REQUEST.getCode()) // например, 50000
                .message(messageHelper.getMessage(messageKey))
                .status("ERROR")
                .build();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
    }

    @ExceptionHandler(org.eclipse.jgit.errors.TransportException.class)
    public ResponseEntity<BaseResponse> handleTransportException(org.eclipse.jgit.errors.TransportException e) {
        log.warn("JGit transport error: {}", e.getMessage());

        BaseResponse error = BaseResponse.builder()
                .code(RESP_ERROR_UPDATE_REPOSITORY.getCode()) // используем специфический код для ошибок репозитория
                .message(messageHelper.getMessage("axenapi.error.network.connection.failed"))
                .status("ERROR")
                .build();

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(error);
    }

    @ExceptionHandler({java.net.ConnectException.class, java.net.UnknownHostException.class})
    public ResponseEntity<BaseResponse> handleNetworkExceptions(Exception e) {
        log.warn("Network connection error: {}", e.getMessage());

        BaseResponse error = BaseResponse.builder()
                .code(RESP_ERROR_UPDATE_REPOSITORY.getCode())
                .message(messageHelper.getMessage("axenapi.error.network.connection.failed"))
                .status("ERROR")
                .build();

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(error);
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<BaseResponse> handleRuntime(RuntimeException e) {
        String messageKey = e.getMessage();
        if (messageKey != null && messageKey.startsWith("axenapi.")) {
            BaseResponse error = BaseResponse.builder()
                    .code(RESP_ERROR_REQUEST.getCode())
                    .message(messageHelper.getMessage(messageKey))
                    .status("ERROR")
                    .build();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
        BaseResponse error = BaseResponse.builder()
                .code(RESP_ERROR_REQUEST.getCode())
                .message(messageHelper.getMessage("axenapi.error.unexpected"))
                .status("ERROR")
                .build();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
    }
}