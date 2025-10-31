package pro.axenix_innovation.axenapi.web.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO для представления проекта в трекере
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KanboardProject {
    
    /**
     * ID проекта в трекере
     */
    private String id;
    
    /**
     * Название проекта
     */
    private String name;
    
    /**
     * Короткий идентификатор проекта (опционально)
     */
    private String identifier;
    
    /**
     * Описание проекта (опционально)
     */
    private String description;
}
