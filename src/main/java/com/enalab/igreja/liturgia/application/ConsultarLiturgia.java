package com.enalab.igreja.liturgia.application;

import com.enalab.igreja.liturgia.domain.FonteLiturgica;
import com.enalab.igreja.liturgia.domain.LiturgiaIndisponivel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;

@Service
@RequiredArgsConstructor
public class ConsultarLiturgia {
    private static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DATA_FONTE = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private static final Duration VALIDADE = Duration.ofHours(6);
    private static final int CAPACIDADE = 32;

    private final FonteLiturgica fonte;
    private final Map<LocalDate, Entrada> cache = new LinkedHashMap<>(CAPACIDADE, 0.75f, true);
    private final Semaphore consultasSimultaneas = new Semaphore(8);

    public JsonNode executar(LocalDate solicitada) {
        LocalDate data = solicitada == null ? LocalDate.now(BRASILIA) : solicitada;
        synchronized (cache) {
            var entrada = cache.get(data);
            if (entrada != null && Instant.now().isBefore(entrada.validade())) return entrada.resposta().deepCopy();
        }
        if (!consultasSimultaneas.tryAcquire()) throw new LiturgiaIndisponivel();
        try {
            var resposta = fonte.consultar(data);
            if (resposta == null || !resposta.isObject()
                    || !data.format(DATA_FONTE).equals(resposta.path("data").asText())
                    || !resposta.path("celebracoes").isArray() || resposta.path("celebracoes").isEmpty()) {
                throw new LiturgiaIndisponivel();
            }
            synchronized (cache) {
                cache.put(data, new Entrada(resposta.deepCopy(), Instant.now().plus(VALIDADE)));
                if (cache.size() > CAPACIDADE) cache.remove(cache.keySet().iterator().next());
            }
            return resposta;
        } finally {
            consultasSimultaneas.release();
        }
    }

    private record Entrada(JsonNode resposta, Instant validade) {}
}
