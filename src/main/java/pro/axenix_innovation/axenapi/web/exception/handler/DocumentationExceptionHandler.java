package pro.axenix_innovation.axenapi.web.exception.handler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import pro.axenix_innovation.axenapi.web.exception.DocumentationOperationException;
import pro.axenix_innovation.axenapi.web.model.BaseResponse;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

@Slf4j
@ControllerAdvice
@RequiredArgsConstructor
public class DocumentationExceptionHandler {

    private final MessageHelper messageHelper;

    @ExceptionHandler(DocumentationOperationException.class)
    public ResponseEntity<BaseResponse> handleDocumentationOperationException(DocumentationOperationException ex) {
        log.error("Documentation operation failed: {}", ex.getMessage(), ex);
        BaseResponse errorResponse = BaseResponse.builder()
                .code(ex.getAppCodeMessageKey().getCode())
                .message(messageHelper.getMessage(ex.getAppCodeMessageKey().getMessageKey(), ex.getArgs()))
                .status("ERROR")
                .build();
        return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
