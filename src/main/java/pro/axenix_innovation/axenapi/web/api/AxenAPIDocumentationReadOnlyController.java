package pro.axenix_innovation.axenapi.web.api;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.SearchResultWithTotal;
import pro.axenix_innovation.axenapi.web.exception.AxenApiException;
import pro.axenix_innovation.axenapi.web.exception.InvalidRequestException;
import pro.axenix_innovation.axenapi.web.exception.PageNotFoundException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.DocumentationProvider;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

@Controller
@Slf4j
@RequiredArgsConstructor
public class AxenAPIDocumentationReadOnlyController implements DocumentationReadOnlyApi{

    private final MessageHelper messageHelper;
    private final DocumentationProvider documentationProvider;




    @Override
    public ResponseEntity documentationPageUuidGet(java.util.UUID uuid) {
        try {
            DocumentationPageByUuidResponse resp = documentationProvider.getPageByUuid(uuid);
            return ResponseEntity.ok(resp);
        } catch (pro.axenix_innovation.axenapi.web.exception.PageNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    new DocumentationPageUuid404Response()
                            .status("ERROR")
                            .message(messageHelper.getMessage(e))
                            .uuid(uuid)
            );
        } catch (Exception e) {
            BaseResponse error = new BaseResponse(
                    AppCodeMessageKey.RESP_UNEXPECTED_ERROR.getCode(),
                    messageHelper.getMessage(AppCodeMessageKey.RESP_UNEXPECTED_ERROR.getMessageKey(), e.getMessage()),
                    "ERROR"
            );
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }

    @Override
    public ResponseEntity documentationTreeByPathPost(@Valid @RequestBody DocumentationTreeByPathPostRequest body) {
        try {
            if (body == null) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                        BaseResponse.builder()
                                .status("ERROR")
                                .code(AppCodeMessageKey.RESP_INVALID_PATH.getCode())
                                .message(messageHelper.getMessage(AppCodeMessageKey.RESP_INVALID_PATH.getMessageKey(), "pagePath"))
                                .build()
                );
            }
            DocumentationTreeResponse resp = documentationProvider.getTreeByPath(body.getPagePath());
            return ResponseEntity.ok(resp);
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
    public ResponseEntity documentationTreeLevelPost(@Valid @RequestBody DocumentationTreeLevelPostRequest body) {
        try {
            String levelPath = body != null ? body.getLevelPath() : null;
            if (levelPath == null) levelPath = "";
            DocumentationTreeLevel resp = documentationProvider.getLevel(levelPath);
            return ResponseEntity.ok(resp);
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
    public ResponseEntity<PageDocumentationSearchResult> searchDocumentationPages(
            @RequestParam String query,
            @RequestParam(defaultValue = "0") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {

        // === Валидация query ===
        if (query == null || query.trim().isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(PageDocumentationSearchResult.builder()
                            .content(List.of())
                            .totalElements(0L)
                            .totalPages(0)
                            .size(size)
                            .number(page)
                            .first(true)
                            .last(true)
                            .numberOfElements(0)
                            .build());
        }

        if (query.length() > 100) {
            return ResponseEntity.badRequest()
                    .body(PageDocumentationSearchResult.builder()
                            .content(List.of())
                            .totalElements(0L)
                            .totalPages(0)
                            .size(size)
                            .number(page)
                            .first(true)
                            .last(true)
                            .numberOfElements(0)
                            .build());
        }

        // === Валидация page и size ===
        int actualPage = Math.max(0, page != null ? page : 0);
        int actualSize = Math.min(Math.max(size != null ? size : 10, 1), 100);

        try {
            // === Выполняем поиск ===
            // Предполагается, что ваш сервис возвращает результаты и общее количество
            SearchResultWithTotal result = documentationProvider.searchPagesWithTotal(query.trim(), actualPage, actualSize);

            List<DocumentationSearchResult> content = result.getContent();
            long totalElements = result.getTotalElements();

            // Рассчитываем totalPages
            int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / actualSize);
            int numberOfElements = content.size();
            boolean first = (actualPage == 0);
            boolean last = (actualPage >= totalPages - 1) || (totalPages == 0);

            PageDocumentationSearchResult response = PageDocumentationSearchResult.builder()
                    .content(content)
                    .totalElements(totalElements)
                    .totalPages(totalPages)
                    .size(actualSize)
                    .number(actualPage)
                    .first(first)
                    .last(last)
                    .numberOfElements(numberOfElements)
                    .build();

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("Unexpected error during documentation search", e);

            // Возвращаем пустой, но валидный объект при ошибке
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(PageDocumentationSearchResult.builder()
                            .content(List.of())
                            .totalElements(0L)
                            .totalPages(0)
                            .size(actualSize)
                            .number(actualPage)
                            .first(true)
                            .last(true)
                            .numberOfElements(0)
                            .build());
        }
    }

    @Override
    public ResponseEntity<Resource> documentationPagesFileGet(String filePath) {
        try {
            if (filePath == null || filePath.trim().isEmpty()) {
                return ResponseEntity.badRequest().build();
            }

            // Получаем содержимое файла через сервис
            byte[] fileContent = documentationProvider.getFileContent(filePath);

            // Определяем тип контента на основе имени файла
            String contentType = documentationProvider.getContentType(filePath);

            ByteArrayResource resource = new ByteArrayResource(fileContent);

            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(contentType))
                    .contentLength(resource.contentLength())
                    .body(resource);
        } catch (IllegalArgumentException e) {
            // Файл не найден или неверный путь
            log.warn("File not found or invalid path: {}", e.getMessage());
            return ResponseEntity.notFound().build();
        } catch (IllegalStateException e) {
            // Сервис не настроен
            log.error("Documentation provider not properly configured: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        } catch (Exception e) {
            log.error("Unexpected error when getting file: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }
}
