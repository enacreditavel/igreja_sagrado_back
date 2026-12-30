package com.enalab.igreja.auth.infrastructure;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.util.ClassUtils;

import java.util.Set;

@Configuration(proxyBeanMethods = false)
@Profile({"first-login-local", "dev-h2"})
class LocalFirstLoginConfiguration {
    @Bean
    static BeanFactoryPostProcessor requireIsolatedFirstLogin(Environment environment) {
        return factory -> {
            if (!ClassUtils.isPresent("org.h2.Driver", LocalFirstLoginConfiguration.class.getClassLoader())) {
                throw new IllegalStateException("Os perfis locais exigem o artefato de desenvolvimento.");
            }
            boolean h2Mode = environment.matchesProfiles("dev-h2");
            if (h2Mode && !environment.matchesProfiles("first-login-local")) {
                throw new IllegalStateException("O perfil dev-h2 exige first-login-local.");
            }
            String url = environment.getRequiredProperty("spring.datasource.url");
            boolean isolatedMysql = url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]{1,5}/igreja_first_login_local");
            boolean inMemoryTest = url.equals("jdbc:h2:mem:igreja_first_login_local;MODE=MySQL");
            boolean fileH2 = url.matches("jdbc:h2:file:[A-Za-z]:/[^;\\r\\n]+/igreja_dev;MODE=MySQL");
            boolean allowedPort = "8081".equals(environment.getProperty("server.port"))
                    || (inMemoryTest && "0".equals(environment.getProperty("server.port")));
            if (!"127.0.0.1".equals(environment.getProperty("server.address"))
                    || !allowedPort || !(inMemoryTest || (h2Mode ? fileH2 : isolatedMysql))) {
                throw new IllegalStateException("O perfil first-login-local exige a porta 8081 no loopback "
                        + "e o banco dedicado correspondente ao modo selecionado.");
            }
            for (String property : Set.of("spring.flyway.url", "spring.flyway.schemas",
                    "spring.flyway.default-schema", "spring.datasource.hikari.jdbc-url",
                    "spring.datasource.hikari.catalog", "spring.datasource.hikari.schema",
                    "spring.datasource.hikari.connection-init-sql", "spring.datasource.jndi-name")) {
                if (environment.containsProperty(property)) {
                    throw new IllegalStateException("O perfil first-login-local não permite sobrescrever " + property);
                }
            }
            String localSecret = environment.getRequiredProperty("igreja.auth.jwt.secret");
            if (localSecret.equals(environment.getProperty("IGREJA_JWT_SECRET"))) {
                throw new IllegalStateException("O perfil first-login-local exige uma chave JWT própria.");
            }
        };
    }
}
