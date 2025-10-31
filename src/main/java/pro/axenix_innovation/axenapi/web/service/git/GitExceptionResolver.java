package pro.axenix_innovation.axenapi.web.service.git;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.exception.git.GitNetworkException;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.RESP_ERROR_HOST_NOT_FOUND;

@Slf4j
@Service
public class GitExceptionResolver {

    public void handleNetworkException(Throwable t) {
        Throwable cur = t;
        while (cur != null) {
            String name = cur.getClass().getName();
            String msg = cur.getMessage() != null ? cur.getMessage().toLowerCase() : "";
            if (name.contains("UnknownHostException") ||
                    name.contains("ConnectException") ||
                    name.contains("SocketTimeoutException") ||
                    name.contains("NoRouteToHostException") ||
                    name.contains("SSLException") ||
                    msg.contains("unknown host") ||
                    msg.contains("timed out") ||
                    msg.contains("connection")) {

                log.error("Network exception. Host not found: {}", t.getMessage(), t);
                throw new GitNetworkException(
                        t.getMessage(),
                        RESP_ERROR_HOST_NOT_FOUND
                );
            }
            cur = cur.getCause();
        }
    }
}
