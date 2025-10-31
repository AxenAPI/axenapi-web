package pro.axenix_innovation.axenapi.web.service;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.AxenApiException;

import java.util.Locale;
import java.util.Map;

/**
 * Хелпер для сообщений интернационализации.
 * Использует внедренный MessageSource для получения сообщений.
 * По умолчанию Locale будет английская и сообщения берутся из messages.properties,
 * при передаче ru локали будут браться из messages_ru.properties.
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class MessageHelper {

    private final MessageSource messageSource;
    private static MessageSource staticMessageSource;

    @PostConstruct
    public void init() {
        staticMessageSource = messageSource;
    }

    public String getMessage(AppCodeMessageKey item, Locale locale, Object... args) {
        String formatMessage = messageSource.getMessage(item.getMessageKey(), args, locale);
        return String.format("Code: [%s], message: %s", item.getCode(), formatMessage);
    }

    public String getMessage(AppCodeMessageKey item, Object... args) {
        String formatMessage = messageSource.getMessage(item.getMessageKey(), args, Locale.ENGLISH);
        return String.format("Code: [%s], message: %s", item.getCode(), formatMessage);
    }

    public String getMessage(String messageKey, Locale locale, Object... args) {
        return messageSource.getMessage(messageKey, args, locale);
    }

    public String getMessage(String messageKey, Object... args) {
        return messageSource.getMessage(messageKey, args, Locale.ENGLISH);
    }

    public String getMessage(AxenApiException e) {
        if (e == null) return "";

        Map<String, String> args = e.getArgs() != null ? e.getArgs() : Map.of();
        Object[] argsArray = args != null && !args.isEmpty() ? args.values().toArray() : new Object[0];

        String template = messageSource.getMessage(
                e.getAppCodeMessageKey().getMessageKey(),
                argsArray,
                Locale.ENGLISH
        );

        return String.format("Code: [%s], message: %s", e.getAppCodeMessageKey().getCode(), template);
    }

    public static String getStaticMessage(String messageKey, Object... args) {
        if (staticMessageSource == null) {
            return messageKey;
        }
        return staticMessageSource.getMessage(messageKey, args, Locale.ENGLISH);
    }

    public static String getStaticMessage(AppCodeMessageKey item, Object... args) {
        if (staticMessageSource == null) {
            return item.getMessageKey();
        }
        String formatMessage = staticMessageSource.getMessage(item.getMessageKey(), args, Locale.ENGLISH);
        return String.format("Code: [%s], message: %s", item.getCode(), formatMessage);
    }
}
