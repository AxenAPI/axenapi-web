package pro.axenix_innovation.axenapi.web.service;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.file.FileException;
import pro.axenix_innovation.axenapi.web.exception.file.FileStorageException;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.validate.FileDocumentValidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileDocumentService {

    private static final String UPLOAD_SUBDIRECTORY = "files";

    private final MessageHelper messageHelper;
    private final LocalGitRepositoryService localGitRepositoryService;
    private Path baseDir;

    @PostConstruct
    public void init() {
        String repoPath = localGitRepositoryService.getRepositoryLocalPath();
        if (repoPath == null || repoPath.isBlank()) {
            // Без корректного репозитория загрузка/удаление файлов недопустима
            this.baseDir = null;
            return;
        }
        this.baseDir = Paths.get(repoPath).toAbsolutePath().normalize();
    }

    public String addFileToDocumentPage(MultipartFile file, String targetFileDirectory) {
        FileDocumentValidator.validateFile(file);
        FileDocumentValidator.validateTargetDirectory(targetFileDirectory);

        try {
            if (baseDir == null) {
                throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_ADD_FILE, "Repository not cloned or local path not configured");
            }
            
            // Обработка случая, когда targetFileDirectory равен "/" или начинается с "/"
            String normalizedTargetDir = targetFileDirectory;
            if (normalizedTargetDir.startsWith("/")) {
                normalizedTargetDir = normalizedTargetDir.substring(1);
            }
            if (normalizedTargetDir.isEmpty()) {
                normalizedTargetDir = ".";
            }
            
            // Используем безопасное объединение путей
            Path sourceDir = baseDir;
            if (!".".equals(normalizedTargetDir)) {
                // Простая проверка безопасности: убедимся, что путь не содержит '../'
                if (normalizedTargetDir.contains("../") || normalizedTargetDir.startsWith("../") || 
                    normalizedTargetDir.contains("..\\") || normalizedTargetDir.startsWith("..\\") ||
                    normalizedTargetDir.equals("..") || normalizedTargetDir.equals("../") || normalizedTargetDir.equals("..\\") ||
                    normalizedTargetDir.contains("/../") || normalizedTargetDir.contains("\\..\\") ||
                    normalizedTargetDir.contains("/..") || normalizedTargetDir.contains("\\..")) {
                    throw new FileException("Invalid target directory: path escapes base directory");
                }
                
                sourceDir = baseDir.resolve(normalizedTargetDir).normalize();
            }
            
            if (!Files.exists(sourceDir) || !Files.isDirectory(sourceDir)) {
                log.info(messageHelper.getMessage("axenapi.error.add.doc.file.error", sourceDir));
                throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_ADD_FILE, "Directory does not exist");
            }

            Path targetDir = sourceDir.resolve(UPLOAD_SUBDIRECTORY);
            Files.createDirectories(targetDir);
            String fileName = file.getOriginalFilename();
            Path filePath = targetDir.resolve(fileName);
            Files.copy(file.getInputStream(), filePath, StandardCopyOption.REPLACE_EXISTING);

            return Paths.get(normalizedTargetDir, UPLOAD_SUBDIRECTORY, fileName)
                    .toString().replace("\\", "/");
        } catch (IOException | FileStorageException e) {
            throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_ADD_FILE, e.getMessage());
        } catch (Exception e) {
            throw new FileException(e.getMessage());
        }
    }

    public void deleteFileFromDocumentPage(String relativeFilePath) {
        FileDocumentValidator.validateRelativeFilePath(relativeFilePath);

        try {
            if (baseDir == null) {
                throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_DELETE_FILE, "Repository not cloned or local path not configured");
            }
            
            // Простая проверка безопасности: убедимся, что путь не содержит '../'
            if (relativeFilePath.contains("../") || relativeFilePath.startsWith("../") || 
                relativeFilePath.contains("..\\") || relativeFilePath.startsWith("..\\") ||
                relativeFilePath.equals("..") || relativeFilePath.equals("../") || relativeFilePath.equals("..\\") ||
                relativeFilePath.contains("/../") || relativeFilePath.contains("\\..\\") ||
                relativeFilePath.contains("/..") || relativeFilePath.contains("\\..")) {
                throw new FileException("Invalid file path: path escapes base directory");
            }
            
            // Обеспечиваем, что путь остается внутри репозитория
            // Убираем начальный слэш, если он есть, чтобы избежать интерпретации как абсолютный путь
            String normalizedPath = relativeFilePath.startsWith("/") ? relativeFilePath.substring(1) : relativeFilePath;
            Path filePath = baseDir.resolve(normalizedPath).normalize();
            
            if (!Files.exists(filePath)) {
                // Если путь безопасен, но файл не существует, выбрасываем NotFoundException
                throw new NotFoundException(AppCodeMessageKey.ERROR_FILE_NOT_FOUND, filePath.toString());
            }

            Files.delete(filePath);
        } catch (IOException e) {
            throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_DELETE_FILE, e.getMessage());
        } catch (NotFoundException e) {
            throw e; // выбрасываем NotFoundException как есть
        } catch (Exception e) {
            throw new FileException(e.getMessage());
        }
    }

}
