package semo.back.service.support;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import jakarta.servlet.Filter;

import semo.back.service.SemoBackServiceApplication;
import semo.back.service.database.pub.repository.DashboardWidgetCatalogRepository;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;

/** Disposable H2 server for HTTP/browser journeys. Never included in the production jar. */
public final class JourneyTestServer {
    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(SemoBackServiceApplication.class, JourneyConfiguration.class);
        application.setAdditionalProfiles("test");
        application.addListeners((ApplicationListener<ApplicationReadyEvent>) event -> {
            var context = event.getApplicationContext();
            TestCatalogSeeder.seedFeatureCatalogs(context.getBean(FeatureCatalogRepository.class));
            TestCatalogSeeder.seedDashboardWidgetCatalogs(context.getBean(DashboardWidgetCatalogRepository.class));
            TestCatalogSeeder.seedPositionPermissions(context.getBean(semo.back.service.database.pub.repository.FeaturePermissionCatalogRepository.class));
        });
        application.run(args);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class JourneyConfiguration {
        @Bean
        FilterRegistrationBean<Filter> journeyFixtureMarker() {
            Filter marker = (request, response, chain) -> {
                response.setContentType("application/json");
                response.getWriter().write("{\"fixture\":\"semo-disposable-h2\"}");
            };
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();
            registration.setFilter(marker);
            registration.addUrlPatterns("/api/semo/v1/__journey-fixture");
            return registration;
        }
    }
}
