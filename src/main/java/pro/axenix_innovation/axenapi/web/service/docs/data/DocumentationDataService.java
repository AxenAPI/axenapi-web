package pro.axenix_innovation.axenapi.web.service.docs.data;

import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;

import java.util.Collection;
import java.util.UUID;

/**
 * Сервис по подготовке данных для генерации документации.
 */
public interface DocumentationDataService {
    /**
     * Подготавливает данные для генерации документации на основе графа событий.
     *
     * @param eventGraph граф событий
     * @param serviceIds список идентификаторов сервисов для фильтрации
     * @return подготовленные данные
     */
    PreparedDocData prepare(EventGraphFacade eventGraph, Collection<UUID> serviceIds);
}
