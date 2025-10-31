package pro.axenix_innovation.axenapi.web.util;

import java.net.ConnectException;
import java.net.UnknownHostException;

/**
 * Утилитный класс для проверки исключений на предмет сетевых ошибок
 */
public class NetworkExceptionUtils {
    
    /**
     * Проверяет, является ли исключение сетевой ошибкой
     * @param e исключение для проверки
     * @return true, если исключение является сетевой ошибкой
     */
    public static boolean isNetworkException(Exception e) {
        // Проверяем, является ли исключение сетевой ошибкой
        Throwable current = e;
        while (current != null) {
            if (current instanceof org.eclipse.jgit.errors.TransportException) {
                return true;
            }
            if (current instanceof ConnectException || 
                current instanceof UnknownHostException ||
                current instanceof java.rmi.ConnectException) {
                return true;
            }
            // Проверяем сообщение об ошибке на наличие сетевых терминов
            if (current.getMessage() != null) {
                String msg = current.getMessage().toLowerCase();
                if (msg.contains("cannot open git-upload-pack") || 
                    msg.contains("connection timed out") || 
                    msg.contains("network is unreachable") ||
                    msg.contains("connection refused") ||
                    msg.contains("host is unreachable") ||
                    msg.contains("failed to connect") ||
                    msg.contains("connection reset") ||
                    msg.contains("ssl connection error")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }
}