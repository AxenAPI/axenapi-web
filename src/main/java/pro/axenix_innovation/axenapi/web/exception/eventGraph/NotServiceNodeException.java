package pro.axenix_innovation.axenapi.web.exception.eventGraph;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;

import java.util.UUID;

@Getter
public class NotServiceNodeException extends RuntimeException {

    private final UUID nodeId;

    public NotServiceNodeException(@NotNull @Valid UUID nodeId) {
        this.nodeId = nodeId;
    }

}
