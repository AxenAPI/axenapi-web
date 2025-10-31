package pro.axenix_innovation.axenapi.web.util.openapi.generator;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.context.MessageSource;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class OpenApiGeneratorFacadeTest {
    private EventGraphFacade eventGraph;
    private NodeDTO serviceNode1;
    private NodeDTO serviceNode2;
    private MessageHelper messageHelper;
    @Mock
    private OpenApiGeneratorFacade openApiGeneratorFacade;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        eventGraph = new EventGraphFacade(eventGraphDTO);

        serviceNode1 = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>())
                .build();

        serviceNode2 = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("ServiceB")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>())
                .build();

        eventGraph.addNode(serviceNode1);
        eventGraph.addNode(serviceNode2);

        messageHelper = mock(MessageHelper.class);
        when(messageHelper.getMessage(anyString(), any())).thenReturn("stub message");
        when(messageHelper.getMessage(any(AppCodeMessageKey.class), any())).thenReturn("stub message");
    }

    @Test
    void testGetOpenAPISpecifications() throws JsonProcessingException {
        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class))).thenReturn(new HashMap<>(Map.of("ServiceA", new OpenAPI(), "ServiceB", new OpenAPI())));

        // Act
        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        // Assert
        assertEquals(2, result.size());
        assertTrue(result.containsKey("ServiceA"));
        assertTrue(result.containsKey("ServiceB"));
    }

    @Test
    void testGetOpenAPISpecByServiceId() throws JsonProcessingException {
        when(openApiGeneratorFacade.getOpenAPISpecByServiceId(any(EventGraphFacade.class), eq(serviceNode1.getId()))).thenReturn(new OpenAPI().info(new Info().title("ServiceA")));

        // Act
        OpenAPI result = openApiGeneratorFacade.getOpenAPISpecByServiceId(eventGraph, serviceNode1.getId());

        // Assert
        assertNotNull(result);
        assertEquals("ServiceA", result.getInfo().getTitle());
    }

    @Test
    void testGetOpenAPISpecByServiceId_NotFound() throws JsonProcessingException {
        when(openApiGeneratorFacade.getOpenAPISpecByServiceId(any(EventGraphFacade.class), any(UUID.class))).thenReturn(null);

        // Act
        OpenAPI result = openApiGeneratorFacade.getOpenAPISpecByServiceId(eventGraph, UUID.randomUUID());

        // Assert
        assertNull(result);
    }
}
