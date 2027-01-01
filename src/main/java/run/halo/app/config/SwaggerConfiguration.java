package run.halo.app.config;

import static run.halo.app.model.support.HaloConst.ADMIN_TOKEN_HEADER_NAME;
import static run.halo.app.model.support.HaloConst.ADMIN_TOKEN_QUERY_NAME;
import static run.halo.app.model.support.HaloConst.API_ACCESS_KEY_HEADER_NAME;
import static run.halo.app.model.support.HaloConst.API_ACCESS_KEY_QUERY_NAME;
import static run.halo.app.model.support.HaloConst.HALO_VERSION;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Springdoc OpenAPI configuration (replaces Springfox for Spring Boot 3 / Jakarta).
 */
@Configuration
@ConditionalOnProperty(
    value = "springfox.documentation.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class SwaggerConfiguration {

    private static final String ADMIN_SCHEME = "AdminToken";
    private static final String CONTENT_SCHEME = "ContentAccessKey";

    @Bean
    public OpenAPI haloOpenAPI() {
        return new OpenAPI()
            .info(new Info()
                .title("Halo API Documentation")
                .description("Documentation for Halo API")
                .version(HALO_VERSION)
                .termsOfService("https://github.com/halo-dev")
                .contact(new Contact().name("halo-dev")
                    .url("https://github.com/halo-dev/halo/issues")
                    .email("hi@halo.run"))
                .license(new License().name("GNU General Public License v3.0")
                    .url("https://github.com/halo-dev/halo/blob/master/LICENSE")))
            .components(new Components()
                .addSecuritySchemes(ADMIN_SCHEME,
                    apiKeyScheme(ADMIN_TOKEN_HEADER_NAME, SecurityScheme.In.HEADER))
                .addSecuritySchemes(ADMIN_SCHEME + "Query",
                    apiKeyScheme(ADMIN_TOKEN_QUERY_NAME, SecurityScheme.In.QUERY))
                .addSecuritySchemes(CONTENT_SCHEME,
                    apiKeyScheme(API_ACCESS_KEY_HEADER_NAME, SecurityScheme.In.HEADER))
                .addSecuritySchemes(CONTENT_SCHEME + "Query",
                    apiKeyScheme(API_ACCESS_KEY_QUERY_NAME, SecurityScheme.In.QUERY)));
    }

    private SecurityScheme apiKeyScheme(String name, SecurityScheme.In in) {
        return new SecurityScheme()
            .type(SecurityScheme.Type.APIKEY)
            .in(in)
            .name(name);
    }

    @Bean
    public GroupedOpenApi haloDefaultApi() {
        return GroupedOpenApi.builder()
            .group("content")
            .packagesToScan("run.halo.app.controller.content.api")
            .pathsToMatch("/api/content/**")
            .addOpenApiCustomizer(openApi -> {
                openApi.addSecurityItem(new SecurityRequirement().addList(CONTENT_SCHEME));
                openApi.addSecurityItem(
                    new SecurityRequirement().addList(CONTENT_SCHEME + "Query"));
            })
            .build();
    }

    @Bean
    public GroupedOpenApi haloAdminApi() {
        return GroupedOpenApi.builder()
            .group("admin")
            .packagesToScan("run.halo.app.controller.admin")
            .pathsToMatch("/api/admin/**")
            .addOpenApiCustomizer(openApi -> {
                openApi.addSecurityItem(new SecurityRequirement().addList(ADMIN_SCHEME));
                openApi.addSecurityItem(new SecurityRequirement().addList(ADMIN_SCHEME + "Query"));
            })
            .build();
    }
}
