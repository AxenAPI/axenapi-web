package pro.axenix_innovation.axenapi.web.service.docs;

import lombok.experimental.UtilityClass;

/**
 * Общие константы для экспорта документации.
 */
@UtilityClass
public class ExportConstants {

    // Имена файлов
    public static final String DOC_MD = "documentation.md";
    public static final String DOC_MD_TEMP = "documentation.md.temp";
    public static final String DOC_HTML = "documentation.html";
    public static final String DOC_PDF = "documentation.pdf";
    public static final String DOC_DOCX = "documentation.docx";

    // Значения по умолчанию и статусы
    public static final String EMPTY_VALUE = "—";
    public static final String YES = "да";
    public static final String NO = "нет";
    public static final String REQUIRED = "Обязательное";
    public static final String OPTIONAL = "Необязательное";
    public static final String DIRECTION_IN = "Входящий";
    public static final String DIRECTION_OUT = "Исходящий";

    // Типы параметров
    public static final String PARAM_HEADER = "header";
    public static final String PARAM_QUERY = "query";
    public static final String PARAM_PATH = "path";
    public static final String PARAM_COOKIE = "cookie";

    // Ключи разделов для якорей
    public static final String SECTION_HTTP = "http";
    public static final String SECTION_TOPICS = "topics";
    public static final String SECTION_MODELS = "models";

    // Шрифты и ресурсы
    public static final String FONT_ARIAL_PATH = "/fonts/arial.ttf";
    public static final String FONT_ARIAL_NAME = "Arial";
    public static final String TITLE_PAGE_TEMPLATE = "templates/titlePage.mustache";

    // Префиксы для якорей и ключей
    public static final String ANCHOR_TOPIC_PREFIX = "topic_";
    public static final String ANCHOR_MODEL_PREFIX = "model_";
    public static final String ANCHOR_ENDPOINT_PREFIX = "endpoint_";
    public static final String ANCHOR_SERVICE_PREFIX = "service_";
    public static final String KEY_PAGE_PREFIX = "page:";
    public static final String KEY_ENDPOINT_PREFIX = "endpoint:";
    public static final String KEY_TOPIC_PREFIX = "topic:";
    public static final String KEY_MODEL_PREFIX = "model:";
    public static final String KEY_APPENDIX_PREFIX = "appendix:";
    public static final String KEY_SERVICE_PREFIX = "appendix:service:";

    // Сообщения логов
    public static final String LOG_EXISTS_TEMPLATE = "{} документация для taskId {} уже существует, возвращаю существующий файл";

    // Заголовки и тексты
    public static final String TOC_TITLE = "Содержание";
    public static final String SLUG_SECTION_PREFIX = "section_";

}
