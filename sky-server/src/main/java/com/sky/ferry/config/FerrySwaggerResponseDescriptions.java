package com.sky.ferry.config;

import io.swagger.models.Operation;
import io.swagger.models.Response;
import io.swagger.models.Swagger;
import org.springframework.stereotype.Component;
import springfox.documentation.spi.DocumentationType;
import springfox.documentation.swagger2.web.SwaggerTransformationContext;
import springfox.documentation.swagger2.web.WebMvcSwaggerTransformationFilter;

import javax.servlet.http.HttpServletRequest;
import java.util.Map;

@Component
public class FerrySwaggerResponseDescriptions implements WebMvcSwaggerTransformationFilter {
    @Override
    public Swagger transform(SwaggerTransformationContext<HttpServletRequest> context) {
        Swagger swagger = context.getSpecification();
        if (swagger.getPaths() != null) {
            swagger.getPaths().forEach((path, definition) ->
                    definition.getOperations().forEach(operation -> localize(path, operation)));
        }
        return swagger;
    }

    private static void localize(String path, Operation operation) {
        Map<String, Response> responses = operation.getResponses();
        if (responses == null) {
            return;
        }
        if (responses.containsKey("200")) {
            removeDefaultResponse(responses, "201", "Created");
            removeDefaultResponse(responses, "204", "No Content");
        }
        responses.forEach((status, response) -> {
            switch (status) {
                case "200":
                    response.setDescription("操作成功");
                    break;
                case "401":
                    response.setDescription("/api/auth/login".equals(path)
                            ? "用户名或密码错误" : "登录凭据无效或会话已失效");
                    break;
                case "403":
                    response.setDescription("无权执行此操作");
                    break;
                case "404":
                    response.setDescription("请求的资源不存在");
                    break;
                default:
                    break;
            }
        });
    }

    private static void removeDefaultResponse(Map<String, Response> responses, String code, String title) {
        Response response = responses.get(code);
        if (response != null && title.equals(response.getDescription()) && response.getResponseSchema() == null) {
            responses.remove(code);
        }
    }

    @Override
    public boolean supports(DocumentationType type) {
        return DocumentationType.SWAGGER_2.equals(type);
    }
}
