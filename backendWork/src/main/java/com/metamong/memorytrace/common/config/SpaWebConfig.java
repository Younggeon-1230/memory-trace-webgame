package com.metamong.memorytrace.common.config;

import java.io.IOException;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * jar에 담긴 React 화면을 제공한다 (docs/backend_design.md 10.4).
 * 화면 경로에서 새로고침해도 index.html을 돌려주고, 라우팅은 React가 한다.
 */
@Configuration
public class SpaWebConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .resourceChain(false)
                .addResolver(new SpaResourceResolver());
    }

    private static final class SpaResourceResolver extends PathResourceResolver {

        @Override
        protected Resource getResource(String resourcePath, Resource location) throws IOException {
            Resource file = super.getResource(resourcePath, location);
            if (file != null) {
                return file;
            }
            // 없는 API는 JSON 404, 없는 파일(확장자가 있는 경로)은 404로 남긴다
            if (resourcePath.equals("api") || resourcePath.startsWith("api/")
                    || resourcePath.substring(resourcePath.lastIndexOf('/') + 1).contains(".")) {
                return null;
            }
            return super.getResource("index.html", location);
        }
    }
}
