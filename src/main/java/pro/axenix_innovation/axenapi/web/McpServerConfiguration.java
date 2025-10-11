package pro.axenix_innovation.axenapi.web;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pro.axenix_innovation.axenapi.web.service.mcp.McpToolService;

import java.util.List;

@Slf4j
@Configuration
public class McpServerConfiguration implements BeanPostProcessor {

    @Bean
    public ToolCallbackProvider mcpTools(List<McpToolService> mcpToolServices) {
        return MethodToolCallbackProvider.builder().toolObjects(mcpToolServices.toArray()).build();
    }
}
