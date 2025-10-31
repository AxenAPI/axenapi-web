package pro.axenix_innovation.axenapi.web.service.docs;

import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;

import javax.validation.constraints.NotNull;
import java.util.Collection;
import java.util.Collections;
import java.util.UUID;

/**
 * Генератор документации для экспорта
 */
public interface ExportGenerator {

    /**
     * Генерация ссылки на экспортируемый документ собранный по графу.
     * @param taskId идентификатор задачи на генерацию, для изоляции/объединению подготавливаемых документ по контексту задачи
     * @param eventGraph граф для сборки документ
     * @return ссылка на экспортируемый документ
     */
    default String generate(@NotNull String taskId, @NotNull EventGraphFacade eventGraph) {
        return generate(taskId, eventGraph, Collections.emptyList());
    }

    /**
     * Генерация ссылки на экспортируемый документ собранный по графу.
     * Метод позволяет выделить подграф для генерации.
     * @param taskId идентификатор задачи на генерацию, для изоляции/объединению подготавливаемых документ по контексту задачи
     * @param eventGraph граф для сборки документ
     * @param serviceIds идентификаторы сервисов графа для выделения в подграф
     * @return ссылка на экспортируемый документ
     */
    String generate(@NotNull String taskId, @NotNull EventGraphFacade eventGraph, @NotNull Collection<UUID> serviceIds);
}
