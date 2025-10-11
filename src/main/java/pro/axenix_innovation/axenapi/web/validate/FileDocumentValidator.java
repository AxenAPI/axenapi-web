package pro.axenix_innovation.axenapi.web.validate;

import lombok.extern.slf4j.Slf4j;
import org.springframework.web.multipart.MultipartFile;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.file.FileStorageException;

@Slf4j
public class FileDocumentValidator {

    public static void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_ADD_FILE, "Empty file");
        }

        if (file.getOriginalFilename().trim().isEmpty()) {
            throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_ADD_FILE, "File name is empty");
        }

    }

    public static void validateTargetDirectory(String targetFileDirectory) {
        if (targetFileDirectory == null || targetFileDirectory.trim().isEmpty()) {
            throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_ADD_FILE, "Target directory is empty");
        }
    }

    public static void validateRelativeFilePath(String relativeFilePath) {
        if (relativeFilePath == null || relativeFilePath.trim().isEmpty()) {
            throw new FileStorageException(AppCodeMessageKey.RESP_ERROR_ADD_FILE, "Relative file path is empty");
        }
    }
}
