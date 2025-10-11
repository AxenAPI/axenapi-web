package pro.axenix_innovation.axenapi.web.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.service.DocumentationService;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AxenAPIDocumentationTreeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DocumentationService documentationService;

    @MockitoBean
    private GitRepositoryService gitRepositoryService;

    @MockitoBean
    private LocalGitRepositoryService localGitRepositoryService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setup() throws Exception {
        // Mock repository readiness
        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
        when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);

        // Point service baseDir to sample axenapidoc_new_flow
        Path sample = Paths.get("axenapidoc_new_flow").toAbsolutePath().normalize();
        Field baseDirField = DocumentationService.class.getDeclaredField("baseDir");
        baseDirField.setAccessible(true);
        baseDirField.set(documentationService, sample);
    }

    @Test
    @DisplayName("Level root: returns first level items from sample root _index.json")
    void documentationTreeLevel_root_ok() throws Exception {
        String body = "{\"levelPath\":\"\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pages", notNullValue()))
                .andExpect(jsonPath("$.pages", hasSize(5)))
                // Expect specific titles from axenapidoc_new_flow/_index.json
                .andExpect(jsonPath("$.pages[*].title", hasItems("API", "Руководства", "Справочник", "Примеры", "Быстрый старт")))
                .andExpect(jsonPath("$.pages[*].pagePath", everyItem(endsWith(".md"))))
                // Verify sorting by order field
                .andExpect(jsonPath("$.pages[0].title", is("API")))
                .andExpect(jsonPath("$.pages[1].title", is("Руководства")))
                .andExpect(jsonPath("$.pages[2].title", is("Справочник")))
                .andExpect(jsonPath("$.pages[3].title", is("Примеры")))
                .andExpect(jsonPath("$.pages[4].title", is("Быстрый старт")));
    }

    @Test
    @DisplayName("Level API: returns API children in correct order and paths")
    void documentationTreeLevel_api_ok() throws Exception {
        String body = "{\"levelPath\":\"API\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pages", notNullValue()))
                .andExpect(jsonPath("$.pages", hasSize(3)))
                .andExpect(jsonPath("$.pages[*].title", hasItems("Аутентификация", "Заказы", "Справочники")))
                .andExpect(jsonPath("$.pages[*].pagePath", everyItem(endsWith(".md"))))
                // Verify sorting by order field
                .andExpect(jsonPath("$.pages[0].title", is("Аутентификация")))
                .andExpect(jsonPath("$.pages[1].title", is("Заказы")))
                .andExpect(jsonPath("$.pages[2].title", is("Справочники")));
    }

    @Test
    @DisplayName("ByPath: returns levels chain for API/Аутентификация/Аутентификация.md")
    void documentationTreeByPath_ok() throws Exception {
        String body = "{\"pagePath\":\"API/Аутентификация/Аутентификация.md\"}";

        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.levels", notNullValue()))
                .andExpect(jsonPath("$.levels", hasSize(3)))
                // Root level contains top sections
                .andExpect(jsonPath("$.levels[0].pages", hasSize(5)))
                .andExpect(jsonPath("$.levels[0].pages[*].title", hasItems("API", "Руководства", "Справочник")))
                // API level contains expected children
                .andExpect(jsonPath("$.levels[1].pages", hasSize(3)))
                .andExpect(jsonPath("$.levels[1].pages[*].title", hasItems("Аутентификация", "Заказы", "Справочники")));
    }

    @Test
    @DisplayName("ByPath: invalid path (no .md) -> 400")
    void documentationTreeByPath_invalidPath_400() throws Exception {
        String body = "{\"pagePath\":\"API/Аутентификация\"}";
        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Level: not found -> 404")
    void documentationTreeLevel_notFound_404() throws Exception {
        String body = "{\"levelPath\":\"NO_SUCH_DIR\"}";
        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Level root: pages sorted by order field ascending")
    void documentationTreeLevel_root_sortedByOrder() throws Exception {
        String body = "{\"levelPath\":\"\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pages", notNullValue()))
                .andExpect(jsonPath("$.pages[0].title", is("API")))
                .andExpect(jsonPath("$.pages[1].title", is("Руководства")))
                .andExpect(jsonPath("$.pages[2].title", is("Справочник")))
                .andExpect(jsonPath("$.pages[3].title", is("Примеры")));
    }

    @Test
    @DisplayName("Level root: all items have required fields (id, title, tags, linkedObjects)")
    void documentationTreeLevel_root_hasRequiredFields() throws Exception {
        String body = "{\"levelPath\":\"\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pages[*].id", everyItem(notNullValue())))
                .andExpect(jsonPath("$.pages[*].title", everyItem(notNullValue())))
                .andExpect(jsonPath("$.pages[*].tags", everyItem(notNullValue())))
                .andExpect(jsonPath("$.pages[*].linked_objects", everyItem(notNullValue())))
                .andExpect(jsonPath("$.pages[*].has_children", everyItem(notNullValue())))
                .andExpect(jsonPath("$.pages[*].pagePath", everyItem(notNullValue())));
    }

    @Test
    @DisplayName("Level API: has_children flag matches actual children presence")
    void documentationTreeLevel_api_hasChildrenFlag() throws Exception {
        String body = "{\"levelPath\":\"API\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pages", notNullValue()))
                // Заказы has children (has subdirectory "Схема объекта заказа")
                .andExpect(jsonPath("$.pages[?(@.title=='Заказы')].has_children", contains(true)))
                // Аутентификация and Справочники are leaf pages
                .andExpect(jsonPath("$.pages[?(@.title=='Аутентификация')].has_children", contains(false)))
                .andExpect(jsonPath("$.pages[?(@.title=='Справочники')].has_children", contains(false)));
    }

    @Test
    @DisplayName("Level: all pagePaths end with .md extension")
    void documentationTreeLevel_pagePathsEndWithMd() throws Exception {
        String body = "{\"levelPath\":\"API\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pages[*].pagePath", everyItem(endsWith(".md"))));
    }

    @Test
    @DisplayName("Level: handles Cyrillic characters in path correctly")
    void documentationTreeLevel_cyrillicPath_ok() throws Exception {
        String body = "{\"levelPath\":\"API/Аутентификация\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pages", notNullValue()));
    }

    @Test
    @DisplayName("Level: rejects path with '..' (path traversal)")
    void documentationTreeLevel_pathTraversal_400() throws Exception {
        String body = "{\"levelPath\":\"API/../etc\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Level: rejects path starting with '/'")
    void documentationTreeLevel_absolutePath_400() throws Exception {
        String body = "{\"levelPath\":\"/API\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("ByPath: returns multiple levels for nested path")
    void documentationTreeByPath_nestedPath_multipleLevels() throws Exception {
        String body = "{\"pagePath\":\"API/Заказы/Схема объекта заказа/Схема объекта заказа.md\"}";

        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.levels", notNullValue()))
                .andExpect(jsonPath("$.levels", hasSize(4)))
                // Root level
                .andExpect(jsonPath("$.levels[0].pages", hasSize(5)))
                .andExpect(jsonPath("$.levels[0].pages[*].title", hasItems("API", "Руководства", "Справочник")))
                // API level
                .andExpect(jsonPath("$.levels[1].pages", hasSize(3)))
                .andExpect(jsonPath("$.levels[1].pages[*].title", hasItems("Аутентификация", "Заказы", "Справочники")))
                // Заказы level
                .andExpect(jsonPath("$.levels[2].pages", hasSize(1)))
                .andExpect(jsonPath("$.levels[2].pages[*].title", hasItem("Схема объекта заказа")));
    }

    @Test
    @DisplayName("ByPath: all levels have items with required fields")
    void documentationTreeByPath_allLevelsHaveRequiredFields() throws Exception {
        String body = "{\"pagePath\":\"API/Аутентификация/Аутентификация.md\"}";

        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.levels[*].pages[*].id", everyItem(notNullValue())))
                .andExpect(jsonPath("$.levels[*].pages[*].title", everyItem(notNullValue())))
                .andExpect(jsonPath("$.levels[*].pages[*].pagePath", everyItem(notNullValue())));
    }

    @Test
    @DisplayName("ByPath: rejects path with '..'")
    void documentationTreeByPath_pathTraversal_400() throws Exception {
        String body = "{\"pagePath\":\"API/../etc/passwd.md\"}";

        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("ByPath: rejects path starting with '/'")
    void documentationTreeByPath_absolutePath_400() throws Exception {
        String body = "{\"pagePath\":\"/API/Аутентификация/Аутентификация.md\"}";

        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("ByPath: handles Cyrillic characters correctly")
    void documentationTreeByPath_cyrillic_ok() throws Exception {
        String body = "{\"pagePath\":\"Руководства/Руководства.md\"}";

        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.levels", notNullValue()))
                .andExpect(jsonPath("$.levels", hasSize(greaterThanOrEqualTo(1))));
    }

    @Test
    @DisplayName("ByPath: returns 404 for non-existent page")
    void documentationTreeByPath_notFound_404() throws Exception {
        String body = "{\"pagePath\":\"API/NonExistent/page.md\"}";

        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Level: empty levelPath returns root level")
    void documentationTreeLevel_emptyPath_returnsRoot() throws Exception {
        String body = "{\"levelPath\":\"\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pages", hasSize(greaterThanOrEqualTo(4))))
                .andExpect(jsonPath("$.pages[*].title", hasItems("API", "Руководства", "Справочник", "Примеры")));
    }

    @Test
    @DisplayName("Level API: items are sorted by order then title")
    void documentationTreeLevel_api_sortedByOrderThenTitle() throws Exception {
        String body = "{\"levelPath\":\"API\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pages", notNullValue()))
                // Verify order: Аутентификация (order 1), Заказы (order 2), Справочники (order 3)
                .andExpect(jsonPath("$.pages[0].title", is("Аутентификация")))
                .andExpect(jsonPath("$.pages[1].title", is("Заказы")))
                .andExpect(jsonPath("$.pages[2].title", is("Справочники")));
    }

    @Test
    @DisplayName("ByPath: null pagePath returns first level tree")
    void documentationTreeByPath_nullPath_returnsFirstLevel() throws Exception {
        String body = "{\"pagePath\":null}";

        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.levels", notNullValue()))
                .andExpect(jsonPath("$.levels", hasSize(1)))
                // Root level contains top sections
                .andExpect(jsonPath("$.levels[0].pages", hasSize(greaterThanOrEqualTo(4))))
                .andExpect(jsonPath("$.levels[0].pages[*].title", hasItems("API", "Руководства", "Справочник", "Примеры")));
    }

    @Test
    @DisplayName("ByPath: empty pagePath returns first level tree")
    void documentationTreeByPath_emptyPath_returnsFirstLevel() throws Exception {
        String body = "{\"pagePath\":\"\"}";

        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.levels", notNullValue()))
                .andExpect(jsonPath("$.levels", hasSize(1)))
                // Root level contains top sections
                .andExpect(jsonPath("$.levels[0].pages", hasSize(greaterThanOrEqualTo(4))))
                .andExpect(jsonPath("$.levels[0].pages[*].title", hasItems("API", "Руководства", "Справочник", "Примеры")));
    }

    @Test
    @DisplayName("ByPath: blank pagePath (spaces) returns first level tree")
    void documentationTreeByPath_blankPath_returnsFirstLevel() throws Exception {
        String body = "{\"pagePath\":\"   \"}";

        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.levels", notNullValue()))
                .andExpect(jsonPath("$.levels", hasSize(1)))
                // Root level contains top sections
                .andExpect(jsonPath("$.levels[0].pages", hasSize(greaterThanOrEqualTo(4))))
                .andExpect(jsonPath("$.levels[0].pages[*].title", hasItems("API", "Руководства", "Справочник", "Примеры")));
    }

    @Test
    @DisplayName("ByPath: returns tree for QuickStart/Быстрый старт.md page")
    void documentationTreeByPath_quickStart_ok() throws Exception {
        String body = "{\"pagePath\":\"QuickStart/Быстрый старт.md\"}";

        mockMvc.perform(post("/documentation/tree/byPath")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.levels", notNullValue()))
                .andExpect(jsonPath("$.levels", hasSize(greaterThanOrEqualTo(1))))
                // Root level contains "Быстрый старт"
                .andExpect(jsonPath("$.levels[0].pages", hasSize(5)))
                .andExpect(jsonPath("$.levels[0].pages[*].title", hasItem("Быстрый старт")))
                .andExpect(jsonPath("$.levels[0].pages[?(@.title=='Быстрый старт')].pagePath", contains("QuickStart/Быстрый старт.md")));
    }

    @Test
    @DisplayName("Level QuickStart: returns children of 'Быстрый старт' page")
    void documentationTreeLevel_quickStart_ok() throws Exception {
        String body = "{\"levelPath\":\"QuickStart\"}";

        mockMvc.perform(post("/documentation/tree/level")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pages", notNullValue()))
                .andExpect(jsonPath("$.pages", hasSize(1)))
                // Verify child page "Установка зависимостей"
                .andExpect(jsonPath("$.pages[0].title", is("Установка зависимостей")))
                .andExpect(jsonPath("$.pages[0].pagePath", is("QuickStart/InstallDeps/Установка зависимостей.md")))
                .andExpect(jsonPath("$.pages[0].has_children", is(false)))
                .andExpect(jsonPath("$.pages[0].id", is("b2c3d4e5-f6a7-8901-bcde-f12345678901")));
    }
}
