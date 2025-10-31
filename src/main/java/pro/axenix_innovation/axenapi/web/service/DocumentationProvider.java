package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import pro.axenix_innovation.axenapi.web.entity.SearchResultWithTotal;
import pro.axenix_innovation.axenapi.web.model.DocumentationPageByUuidResponse;
import pro.axenix_innovation.axenapi.web.model.DocumentationPageInfo;
import pro.axenix_innovation.axenapi.web.model.DocumentationTreeLevel;
import pro.axenix_innovation.axenapi.web.model.DocumentationTreeResponse;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;

public interface DocumentationProvider {
    DocumentationPageInfo getPageInfoByContentPath(String path);
    DocumentationTreeResponse getTreeByPath(String pagePath) throws JsonProcessingException;
    DocumentationPageByUuidResponse getPageByUuid(UUID uuid) throws IOException;
    DocumentationTreeLevel getLevel(String levelPath);
    boolean hasChildren(String relativeDirPath);
    SearchResultWithTotal searchPagesWithTotal(String query, int page, int size);
    Path getBaseDir();
    byte[] getFileContent(String filePath);
    String getContentType(String fileName);
}