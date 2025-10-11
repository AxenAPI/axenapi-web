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
    private Path baseDir;

    @PostConstruct
    public void init() {
        this.baseDir = Paths.get(LocalGitRepositoryService.DOC_REPOSITORY_PATH).toAbsolutePath().normalize();
    }

    public String addFileToDocumentPage(MultipartFile file, String targetFileDirectory) {
        FileDocumentValidator.validateFile(file);
        FileDocumentValidator.validateTargetDirectory(targetFileDirectory);

        try {
            Path sourceDir = baseDir.resolve(targetFileDirectory).normalize();
            if (!Files.exists(sourceDir) || !Files.isDirectory(sourceDir)) {
                log.info(messageHelper.getMessage("axenapi.error.add.doc.file.error", sourceDir));
                throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_ADD_FILE, "Directory does not exist");
            }

            Path targetDir = sourceDir.resolve(UPLOAD_SUBDIRECTORY);
            Files.createDirectories(targetDir);
            String fileName = file.getOriginalFilename();
            Path filePath = targetDir.resolve(fileName);
            Files.copy(file.getInputStream(), filePath, StandardCopyOption.REPLACE_EXISTING);

            return Paths.get(targetFileDirectory, UPLOAD_SUBDIRECTORY, fileName)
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
            Path filePath = baseDir.resolve(relativeFilePath);
            filePath = filePath.normalize();
            if (!Files.exists(filePath)) {
                throw new NotFoundException(AppCodeMessageKey.ERROR_FILE_NOT_FOUND, filePath.toString());
            }

            Files.delete(filePath);
        } catch (IOException e) {
            throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_DELETE_FILE, e.getMessage());
        } catch (NotFoundException e) {
            throw new NotFoundException(AppCodeMessageKey.ERROR_FILE_NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            throw new FileException(e.getMessage());
        }
    }

}
