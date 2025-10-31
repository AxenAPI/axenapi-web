package pro.axenix_innovation.axenapi.web.service.docs.impl;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.*;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.Resource;
import pro.axenix_innovation.axenapi.web.config.ExportConfig;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.AxenApiException;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.GenerateDocxPost200Response;
import pro.axenix_innovation.axenapi.web.model.GenerateMarkdownPost200Response;
import pro.axenix_innovation.axenapi.web.model.GeneratePdfPost200Response;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.docs.ExportConstants;
import pro.axenix_innovation.axenapi.web.service.docs.ExportService;
import pro.axenix_innovation.axenapi.web.service.docs.docx.DOCXExportGenerator;
import pro.axenix_innovation.axenapi.web.service.docs.md.MDExportGenerator;
import pro.axenix_innovation.axenapi.web.service.docs.pdf.PDFExportGenerator;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExportServiceImplTest {

    private static final String ERROR_EXPORT_TYPE_MSG = "Export type is null";
    private static final String RESP_ERROR_MSG = "Internal error";

    @Mock
    private ExportConfig exportConfig;

    @Mock
    private PDFExportGenerator pdfExportGenerator;

    @Mock
    private DOCXExportGenerator docxExportGenerator;

    @Mock
    private MDExportGenerator mdExportGenerator;

    @Mock
    private LocalGitRepositoryService localGitRepositoryService;

    @Mock
    private GitCommandService gitCommandService;

    @Mock
    private MessageHelper messageHelper;

    @InjectMocks
    private ExportServiceImpl exportService;

    @TempDir
    Path tempDir;

    private EventGraphFacade eventGraph;
    private Git mockGit;
    private Repository mockRepository;

    @BeforeEach
    void setUp() throws Exception {
        lenient().when(exportConfig.getBasePath()).thenReturn(tempDir.toAbsolutePath() + "/");
        lenient().when(gitCommandService.hasChanged()).thenReturn(false);

        eventGraph = createEventGraphFixture("Test Project");

        mockGit = mock(Git.class);
        mockRepository = mock(Repository.class);
        lenient().when(localGitRepositoryService.getClonedLocalGit()).thenReturn(mockGit);
        lenient().when(mockGit.getRepository()).thenReturn(mockRepository);
        lenient().when(mockRepository.getBranch()).thenReturn("main");
        lenient().when(mockRepository.getFullBranch()).thenReturn("refs/heads/main");

        StoredConfig mockConfig = mock(StoredConfig.class);
        lenient().when(mockRepository.getConfig()).thenReturn(mockConfig);
        lenient().when(mockConfig.getString("remote", "origin", "url")).thenReturn("https://git.example.com/group/project.git");

        Ref mockRef = mock(Ref.class);
        ObjectId mockObjectId = ObjectId.fromString("abc1234500000000000000000000000000000000");
        lenient().when(mockRepository.findRef(anyString())).thenReturn(mockRef);
        lenient().when(mockRef.getObjectId()).thenReturn(mockObjectId);

        lenient().when(messageHelper.getMessage(AppCodeMessageKey.ERROR_EXPORT_TYPE_IS_NULL)).thenReturn(ERROR_EXPORT_TYPE_MSG);
        lenient().when(messageHelper.getMessage(AppCodeMessageKey.RESP_ERROR_REQUEST)).thenReturn(RESP_ERROR_MSG);
    }

    private EventGraphFacade createEventGraphFixture(String projectName) {
        EventGraphDTO dto = new EventGraphDTO();
        dto.setName(projectName);
        dto.setNodes(new java.util.ArrayList<>());
        dto.setLinks(new java.util.ArrayList<>());
        dto.setEvents(new java.util.ArrayList<>());
        dto.setTags(new java.util.HashSet<>());
        return new EventGraphFacade(dto);
    }

    private void withRevWalkMock(Runnable runnable) {
        try (MockedConstruction<RevWalk> ignored = mockConstruction(RevWalk.class, (mock, context) -> {
            RevCommit mockCommit = mock(RevCommit.class);
            ObjectId shortId = ObjectId.fromString("abc1234500000000000000000000000000000000");
            when(mock.parseCommit(any())).thenReturn(mockCommit);
            when(mockCommit.abbreviate(8)).thenReturn(AbbreviatedObjectId.fromObjectId(shortId));
        })) {
            runnable.run();
        }
    }

    @Test
    @DisplayName("generateMd: успешная генерация возвращает code 0 и ссылку на скачивание")
    void generateMd_shouldReturnSuccessResponse_whenGenerationSucceeds() {
        withRevWalkMock(() -> {
            List<UUID> serviceIds = Collections.singletonList(UUID.randomUUID());

            GenerateMarkdownPost200Response response = exportService.generateMd(eventGraph, serviceIds);

            assertEquals(0, response.getCode());
            assertNull(response.getMessage());
            assertNotNull(response.getDownloadLinks());
            assertTrue(response.getDownloadLinks().containsKey(ExportConstants.DOC_MD));
            assertTrue(response.getDownloadLinks().get(ExportConstants.DOC_MD)
                .startsWith(ExportServiceImpl.DOWNLOAD_LINK_TEMPLATE.split("%s")[0]));
            verify(mdExportGenerator).generate(anyString(), eq(eventGraph), eq(serviceIds));
        });
    }

    @Test
    @DisplayName("generateMd: при AxenApiException возвращает код и сообщение из исключения")
    void generateMd_shouldReturnAxenApiErrorResponse_whenAxenApiExceptionThrown() {
        AxenApiException ex = new BadRequestException(AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO);
        doThrow(ex).when(mdExportGenerator).generate(anyString(), any(), any());

        withRevWalkMock(() -> {
            GenerateMarkdownPost200Response response = exportService.generateMd(eventGraph, Collections.emptyList());

            assertEquals(AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO.getCode(), response.getCode());
        });
    }

    @Test
    @DisplayName("generateMd: при общем Exception возвращает code -1 и сообщение из MessageHelper")
    void generateMd_shouldReturnGenericErrorResponse_whenGenericExceptionThrown() {
        doThrow(new RuntimeException("Unexpected")).when(mdExportGenerator).generate(anyString(), any(), any());

        withRevWalkMock(() -> {
            GenerateMarkdownPost200Response response = exportService.generateMd(eventGraph, Collections.emptyList());

            assertEquals(-1, response.getCode());
            assertEquals(RESP_ERROR_MSG, response.getMessage());
        });
    }

    @Test
    @DisplayName("generateDocx: успешная генерация возвращает code 0 и ссылку на скачивание")
    void generateDocx_shouldReturnSuccessResponse_whenGenerationSucceeds() {
        withRevWalkMock(() -> {
            List<UUID> serviceIds = Collections.singletonList(UUID.randomUUID());

            GenerateDocxPost200Response response = exportService.generateDocx(eventGraph, serviceIds);

            assertEquals(0, response.getCode());
            assertNull(response.getMessage());
            assertNotNull(response.getDownloadLinks());
            assertTrue(response.getDownloadLinks().containsKey(ExportConstants.DOC_DOCX));
            verify(docxExportGenerator).generate(anyString(), eq(eventGraph), eq(serviceIds));
        });
    }

    @Test
    @DisplayName("generateDocx: при AxenApiException возвращает код и сообщение из исключения")
    void generateDocx_shouldReturnAxenApiErrorResponse_whenAxenApiExceptionThrown() {
        AxenApiException ex = new BadRequestException(AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO);
        doThrow(ex).when(docxExportGenerator).generate(anyString(), any(), any());

        withRevWalkMock(() -> {
            GenerateDocxPost200Response response = exportService.generateDocx(eventGraph, Collections.emptyList());

            assertEquals(AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO.getCode(), response.getCode());
        });
    }

    @Test
    @DisplayName("generateDocx: при общем Exception возвращает code -1")
    void generateDocx_shouldReturnGenericErrorResponse_whenGenericExceptionThrown() {
        doThrow(new RuntimeException("Unexpected")).when(docxExportGenerator).generate(anyString(), any(), any());

        withRevWalkMock(() -> {
            GenerateDocxPost200Response response = exportService.generateDocx(eventGraph, Collections.emptyList());

            assertEquals(-1, response.getCode());
            assertEquals(RESP_ERROR_MSG, response.getMessage());
        });
    }

    @Test
    @DisplayName("generatePdf: успешная генерация возвращает code 0 и ссылку на скачивание")
    void generatePdf_shouldReturnSuccessResponse_whenGenerationSucceeds() {
        withRevWalkMock(() -> {
            List<UUID> serviceIds = Collections.singletonList(UUID.randomUUID());

            GeneratePdfPost200Response response = exportService.generatePdf(eventGraph, serviceIds);

            assertEquals(0, response.getCode());
            assertNull(response.getMessage());
            assertNotNull(response.getDownloadLinks());
            assertTrue(response.getDownloadLinks().containsKey(ExportConstants.DOC_PDF));
            verify(pdfExportGenerator).generate(anyString(), eq(eventGraph), eq(serviceIds));
        });
    }

    @Test
    @DisplayName("generatePdf: при AxenApiException возвращает код и сообщение из исключения")
    void generatePdf_shouldReturnAxenApiErrorResponse_whenAxenApiExceptionThrown() {
        AxenApiException ex = new BadRequestException(AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO);
        doThrow(ex).when(pdfExportGenerator).generate(anyString(), any(), any());

        withRevWalkMock(() -> {
            GeneratePdfPost200Response response = exportService.generatePdf(eventGraph, Collections.emptyList());

            assertEquals(AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO.getCode(), response.getCode());
        });
    }

    @Test
    @DisplayName("generatePdf: при общем Exception возвращает code -1")
    void generatePdf_shouldReturnGenericErrorResponse_whenGenericExceptionThrown() {
        doThrow(new RuntimeException("Unexpected")).when(pdfExportGenerator).generate(anyString(), any(), any());

        withRevWalkMock(() -> {
            GeneratePdfPost200Response response = exportService.generatePdf(eventGraph, Collections.emptyList());

            assertEquals(-1, response.getCode());
            assertEquals(RESP_ERROR_MSG, response.getMessage());
        });
    }

    @Test
    @DisplayName("generateMd: при hasChanged true вызывается createCommit")
    void generateMd_shouldCreateCommit_whenHasChanged() {
        when(gitCommandService.hasChanged()).thenReturn(true);

        withRevWalkMock(() -> {
            exportService.generateMd(eventGraph, Collections.emptyList());

            verify(gitCommandService).createCommit();
        });
    }

    @Test
    @DisplayName("export: при exportType null выбрасывается IllegalArgumentException")
    void export_shouldThrow_whenExportTypeIsNull() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> exportService.export(null, "task-123"));

        assertEquals(ERROR_EXPORT_TYPE_MSG, ex.getMessage());
    }

    @Test
    @DisplayName("export: при существующем файле возвращается Resource для docx")
    void export_shouldReturnResource_whenDocxFileExists() throws IOException {
        String taskId = "task-docx-123";
        Path taskDir = tempDir.resolve(taskId);
        Files.createDirectories(taskDir);
        Path docxFile = taskDir.resolve(ExportConstants.DOC_DOCX);
        Files.writeString(docxFile, "fake docx");

        Resource resource = exportService.export(ExportService.ExportType.docx, taskId);

        assertNotNull(resource);
        assertTrue(resource.exists());
    }

    @Test
    @DisplayName("export: при существующем файле возвращается Resource для pdf")
    void export_shouldReturnResource_whenPdfFileExists() throws IOException {
        String taskId = "task-pdf-456";
        Path taskDir = tempDir.resolve(taskId);
        Files.createDirectories(taskDir);
        Path pdfFile = taskDir.resolve(ExportConstants.DOC_PDF);
        Files.writeString(pdfFile, "fake pdf");

        Resource resource = exportService.export(ExportService.ExportType.pdf, taskId);

        assertNotNull(resource);
        assertTrue(resource.exists());
    }

    @Test
    @DisplayName("export: при существующем файле возвращается Resource для markdown")
    void export_shouldReturnResource_whenMarkdownFileExists() throws IOException {
        String taskId = "task-md-789";
        Path taskDir = tempDir.resolve(taskId);
        Files.createDirectories(taskDir);
        Path mdFile = taskDir.resolve(ExportConstants.DOC_MD);
        Files.writeString(mdFile, "# Doc");

        Resource resource = exportService.export(ExportService.ExportType.markdown, taskId);

        assertNotNull(resource);
        assertTrue(resource.exists());
    }

    @Test
    @DisplayName("export: при отсутствующем файле выбрасывается IllegalArgumentException")
    void export_shouldThrow_whenFileDoesNotExist() {
        String taskId = "nonexistent-task";
        Path taskDir = tempDir.resolve(taskId);
        assertFalse(Files.exists(taskDir));

        assertThrows(IllegalArgumentException.class,
            () -> exportService.export(ExportService.ExportType.docx, taskId));
    }

    @Test
    @DisplayName("generateTaskId: одинаковые входные данные дают одинаковый taskId")
    void generateTaskId_shouldBeDeterministic_forSameInput() {
        List<UUID> serviceIds = List.of(
            UUID.fromString("550e8400-e29b-41d4-a716-446655440000")
        );

        withRevWalkMock(() -> {
            String taskId1 = exportService.generateMd(eventGraph, serviceIds).getDownloadLinks().get(ExportConstants.DOC_MD);
            String taskId2 = exportService.generateMd(eventGraph, serviceIds).getDownloadLinks().get(ExportConstants.DOC_MD);

            String id1 = taskId1.substring(taskId1.lastIndexOf("/") + 1);
            String id2 = taskId2.substring(taskId2.lastIndexOf("/") + 1);
            assertEquals(id1, id2);
        });
    }
}
