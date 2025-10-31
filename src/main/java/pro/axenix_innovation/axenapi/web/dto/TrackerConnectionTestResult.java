package pro.axenix_innovation.axenapi.web.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO для результата проверки подключения к трекеру
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrackerConnectionTestResult {
    
    /**
     * Успешно ли подключение
     */
    private Boolean success;
    
    /**
     * Сообщение об ошибке (если success = false)
     */
    private String error;
    
    /**
     * Список доступных проектов (если success = true)
     */
    private List<KanboardProject> projects;
}
