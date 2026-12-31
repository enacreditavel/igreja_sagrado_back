package com.enalab.igreja.liturgia.infrastructure;

import com.enalab.igreja.liturgia.domain.FonteLiturgica;
import com.enalab.igreja.liturgia.domain.LiturgiaIndisponivel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Component
class FonteLiturgicaV3 implements FonteLiturgica {
    private static final DateTimeFormatter CONSULTA = DateTimeFormatter.ofPattern("dd-MM-uuuu");
    private static final int LIMITE_BYTES = 1024 * 1024;
    private final RestClient http;
    private final JsonMapper json = JsonMapper.builder().build();

    FonteLiturgicaV3(@Value("${igreja.liturgia.url:https://liturgia.up.railway.app/v3}") String url,
                    @Value("${igreja.liturgia.timeout:4s}") Duration timeout) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeout);
        factory.setReadTimeout(timeout);
        http = RestClient.builder().requestFactory(factory).baseUrl(url).build();
    }

    @Override
    public JsonNode consultar(LocalDate data) {
        try {
            return http.get().uri("/{data}", data.format(CONSULTA)).accept(MediaType.APPLICATION_JSON)
                    .exchange((request, response) -> {
                        if (!response.getStatusCode().is2xxSuccessful()) throw new LiturgiaIndisponivel();
                        byte[] body = response.getBody().readNBytes(LIMITE_BYTES + 1);
                        if (body.length > LIMITE_BYTES) throw new LiturgiaIndisponivel();
                        try {
                            return json.readTree(body);
                        } catch (tools.jackson.core.JacksonException exception) {
                            throw new LiturgiaIndisponivel();
                        }
                    });
        } catch (RestClientException exception) {
            throw new LiturgiaIndisponivel();
        }
    }
}
