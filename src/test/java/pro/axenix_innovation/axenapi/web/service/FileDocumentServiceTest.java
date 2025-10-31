package pro.axenix_innovation.axenapi.web.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;
import pro.axenix_innovation.axenapi.web.exception.file.FileStorageException;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

public class FileDocumentServiceTest {

    @Mock
    private Path baseDir = Path.of("documentation/articles");

    @Mock
    private MultipartFile multipartFileMock;

    @Mock
    private MessageHelper messageHelperMock;

    @InjectMocks
    private FileDocumentService fileDocumentService;

    @Mock
    private LocalGitRepositoryService localGitRepositoryService;
    private final String fileName = "test.pdf";
    private final String targetFileDirectory = "section1/directory";
    private final String relativeFilePath = "section1/directory/files/test.pdf";
    private final Path sourceDir = Path.of("documentation/articles/section1/directory");


    @BeforeEach
    void setUp() throws NoSuchFieldException, IllegalAccessException {
        MockitoAnnotations.openMocks(this);
        fileDocumentService = new FileDocumentService(messageHelperMock, localGitRepositoryService);
        ReflectionTestUtils.setField(fileDocumentService, "baseDir", baseDir);
    }

    @Test
    public void testAddFileToDocSuccess() throws IOException {
        Files.createDirectories(sourceDir);
        InputStream inputStreamMock = mock(InputStream.class);

        when(multipartFileMock.getOriginalFilename()).thenReturn(fileName);
        when(multipartFileMock.getInputStream()).thenReturn(inputStreamMock);
        when(baseDir.resolve(targetFileDirectory)).thenReturn(baseDir);
        when(baseDir.normalize()).thenReturn(sourceDir);

        try (MockedStatic<Files> filesMock = mockStatic(Files.class)) {
            filesMock.when(() -> Files.exists(any(Path.class))).thenReturn(true);
            filesMock.when(() -> Files.isDirectory(any(Path.class))).thenReturn(true);
            filesMock.when(() -> Files.createDirectories(any(Path.class))).thenReturn(mock(Path.class));
            filesMock.when(() -> Files.copy(inputStreamMock, Path.of(relativeFilePath), StandardCopyOption.REPLACE_EXISTING)).thenReturn(1L);
        }
        String result = fileDocumentService.addFileToDocumentPage(multipartFileMock, targetFileDirectory);

        assertThat(result).isEqualTo(relativeFilePath);
        verify(multipartFileMock, times(2)).getOriginalFilename();
        verify(multipartFileMock, times(1)).getInputStream();
    }

    @Test
    public void testAddFileToDocPageNoDirectory() {
        when(multipartFileMock.getOriginalFilename()).thenReturn(fileName);
        when(baseDir.resolve(targetFileDirectory)).thenReturn(baseDir);
        when(baseDir.normalize()).thenReturn(sourceDir);
        try (MockedStatic<Files> filesMock = mockStatic(Files.class)) {
            filesMock.when(() -> Files.exists(sourceDir)).thenReturn(false);
            FileStorageException exception = assertThrows(FileStorageException.class,
                    () -> fileDocumentService.addFileToDocumentPage(multipartFileMock, targetFileDirectory));

            verify(multipartFileMock, times(1)).getOriginalFilename();
            assertThat(exception.getMessage()).contains("Directory does not exist");
        }
    }

    @Test
    public void testDeleteFileFromDocPageSuccess() throws IOException {
        Files.createDirectories(sourceDir);

        when(baseDir.resolve(relativeFilePath)).thenReturn(baseDir);
        when(baseDir.normalize()).thenReturn(sourceDir);
        try (MockedStatic<Files> filesMock = mockStatic(Files.class)) {
            filesMock.when(() -> Files.exists(sourceDir)).thenReturn(true);
            filesMock.when(() -> Files.delete(sourceDir)).thenAnswer(invocation -> null);

            fileDocumentService.deleteFileFromDocumentPage(relativeFilePath);

            filesMock.verify(() -> Files.exists(sourceDir), times(1));
            filesMock.verify(() -> Files.delete(sourceDir), times(1));
            verify(baseDir).resolve(relativeFilePath);
            verify(baseDir).normalize();
        }
    }

    @Test
    public void testDeleteFileFromDocPageNoFile() {
        when(baseDir.resolve(relativeFilePath)).thenReturn(baseDir);
        when(baseDir.normalize()).thenReturn(sourceDir);
        try (MockedStatic<Files> filesMock = mockStatic(Files.class)) {
            filesMock.when(() -> Files.exists(sourceDir)).thenReturn(false);
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> fileDocumentService.deleteFileFromDocumentPage(relativeFilePath));

            assertThat(exception.getMessage()).contains(sourceDir.toString());
        }
    }

    @AfterEach
    void cleanup() throws IOException {
        Path filePath = Paths.get("documentation/articles/section1/directory/files/" + fileName);
        if (Files.exists(filePath)) {
            Files.delete(filePath);
            deleteParentDirectoriesIfEmpty(filePath);
        }
    }

    private void deleteParentDirectoriesIfEmpty(Path filePath) throws IOException {
        Path parentDir = filePath.getParent();
        if (parentDir != null && Files.exists(parentDir) && Files.isDirectory(parentDir)) {
            try (var stream = Files.list(parentDir)) {
                if (stream.findAny().isEmpty()) {
                    Files.deleteIfExists(parentDir);
                    deleteParentDirectoriesIfEmpty(parentDir);
                }
            }
        }
    }
}
