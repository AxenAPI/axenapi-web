package pro.axenix_innovation.axenapi.web.service.http;

import pro.axenix_innovation.axenapi.web.model.HttpContentTypeItem;

import java.util.List;

/**
 * Сервис для поддержки работ с http нодами
 */
public interface HttpNodeService {
    
    /**
     * Метод возвращает список доступных, для работ в рамках http нод, типов (content-type),
     * включая информацию о поддержке системой заданного поведения
     * @return список доступных типов (content-type)
     */
    List<HttpContentTypeItem> getAvailableContentTypes();
}
