package pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.impl.yandexTracker;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class YandexTrackerTaskLinkBuilderTest {

    private YandexTrackerTaskLinkBuilder linkBuilder;

    @BeforeEach
    void setUp() {
        linkBuilder = new YandexTrackerTaskLinkBuilder();
    }

    @Test
    void shouldReturnCorrectTrackerType() {
        assertEquals(TrackerType.YANDEX_TRACKER, linkBuilder.getSupportedType());
    }

    @Test
    void shouldBuildCorrectLinkWithDefaultBaseUrl() {
        String taskId = "AXENAPI-591";
        String expectedLink = "https://tracker.yandex.ru/" + taskId;
        
        String actualLink = linkBuilder.buildLink(null, null, taskId);
        
        assertEquals(expectedLink, actualLink);
    }

    @Test
    void shouldBuildCorrectLinkWithCustomBaseUrl() {
        String taskId = "AXENAPI-591";
        String baseUrl = "https://tracker.yandex.ru";
        String expectedLink = baseUrl + "/" + taskId;
        
        String actualLink = linkBuilder.buildLink(baseUrl, null, taskId);
        
        assertEquals(expectedLink, actualLink);
    }

    @Test
    void shouldBuildCorrectLinkWithBaseUrlEndingSlash() {
        String taskId = "AXENAPI-591";
        String baseUrl = "https://tracker.yandex.ru/";
        String expectedLink = "https://tracker.yandex.ru/" + taskId;
        
        String actualLink = linkBuilder.buildLink(baseUrl, null, taskId);
        
        assertEquals(expectedLink, actualLink);
    }

    @Test
    void shouldBuildCorrectLinkWithMultipleSlashesAtBaseUrlEnd() {
        String taskId = "AXENAPI-591";
        String baseUrl = "https://tracker.yandex.ru//";
        String expectedLink = "https://tracker.yandex.ru/" + taskId;
        
        String actualLink = linkBuilder.buildLink(baseUrl, null, taskId);
        
        assertEquals(expectedLink, actualLink);
    }

    @Test
    void shouldThrowExceptionWhenTaskIdIsNull() {
        assertThrows(IllegalArgumentException.class, () -> {
            linkBuilder.buildLink("https://tracker.yandex.ru", null, null);
        });
    }

    @Test
    void shouldThrowExceptionWhenTaskIdIsEmpty() {
        assertThrows(IllegalArgumentException.class, () -> {
            linkBuilder.buildLink("https://tracker.yandex.ru", null, "");
        });
    }

    @Test
    void shouldThrowExceptionWhenTaskIdIsBlank() {
        assertThrows(IllegalArgumentException.class, () -> {
            linkBuilder.buildLink("https://tracker.yandex.ru", null, "   ");
        });
    }

    @Test
    void shouldBuildCorrectLinkForDifferentTaskIds() {
        String[] taskIds = {"AXENAPI-1", "TEST-123", "BUG-999", "FEATURE-456"};
        
        for (String taskId : taskIds) {
            String expectedLink = "https://tracker.yandex.ru/" + taskId;
            String actualLink = linkBuilder.buildLink(null, null, taskId);
            
            assertEquals(expectedLink, actualLink, "Failed for task ID: " + taskId);
        }
    }
}