package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.slf4j.LoggerFactory;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import org.springframework.test.util.ReflectionTestUtils;
import pro.axenix_innovation.axenapi.web.exception.file.FileException;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static pro.axenix_innovation.axenapi.web.service.EventGraphService.EVENT_GRAPH_DIRECTORY;
import static pro.axenix_innovation.axenapi.web.service.EventGraphService.EVENT_GRAPH_FILE_NAME;

public class EventGraphServiceTest {

    @Mock
    ObjectMapper objectMapperMock;
    @Mock
    private MessageHelper messageHelper;
    @Mock
    private GraphManipulationService graphManipulationService;

    private EventGraphService eventGraphService;

    private final Path targetDir = Path.of("documentation/articles/eventgraph");
    private final String relativeFilePath = "eventgraph/eventgraph.json";

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        Logger logger = (Logger) LoggerFactory.getLogger(EventGraphService.class);
        logger.setLevel(Level.DEBUG);

        LocalGitRepositoryService localGitRepositoryService = mock(LocalGitRepositoryService.class);

        // Настройка: возвращаем путь к репозиторию
        when(localGitRepositoryService.getRepositoryLocalPath())
                .thenReturn("documentation/articles");

        eventGraphService = new EventGraphService(localGitRepositoryService, messageHelper, graphManipulationService);

        // Устанавливаем только objectMapper (если он используется)
        ReflectionTestUtils.setField(eventGraphService, "objectMapper", objectMapperMock);
    }

    private EventGraphDTO createTestEventGraphDTO() {
        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("Test Graph");
        List<NodeDTO> nodes = new ArrayList<>();
        NodeDTO node = mock(NodeDTO.class);
        when(node.toString()).thenReturn("NodeDTO");
        nodes.add(node);
        graph.setNodes(nodes);

        return graph;
    }

    @Test
    public void saveEventGraphToRepositorySuccess() {
        EventGraphDTO eventGraphDTO = createTestEventGraphDTO();

        try (MockedStatic<Files> filesMock = mockStatic(Files.class)) {
            Path expectedPath = Path.of("eventgraph", "eventgraph.json");

            filesMock.when(() -> Files.exists(expectedPath)).thenReturn(false);
            filesMock.when(() -> Files.createDirectories(expectedPath.getParent()))
                    .thenReturn(expectedPath.getParent());

            String result = eventGraphService.saveEventGraphToRepository(eventGraphDTO);

            assertNotNull(result);
            String expectedNormalized = expectedPath.toString().replace("\\", "/");
            assertThat(result).isEqualTo(expectedNormalized);
        }
    }
    @Test
    public void saveEventGraphToRepositoryWithEventGraphDtoIsNull() {
        FileException exception = assertThrows(FileException.class,
                () -> eventGraphService.saveEventGraphToRepository(null));

        assertThat(exception).isNotNull();
        assertThat(exception.getMessage()).isEqualTo("EventGraphDTO cannot be null");
        assertThat(exception).isInstanceOf(FileException.class);
    }
}
