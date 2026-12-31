package com.enalab.igreja;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:liturgia;MODE=MySQL", "spring.datasource.username=sa",
        "spring.datasource.password=", "spring.jpa.properties.hibernate.type.preferred_uuid_jdbc_type=BINARY",
        "igreja.auth.jwt.secret=Zml4dHVyZS1saXR1cmdpYS1qdy1vbmx5LWZvci10ZXN0cw==",
        "igreja.liturgia.timeout=250ms"
})
class LiturgiaDiariaTests {
    private static final DateTimeFormatter DATA_RETORNO = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private static final DateTimeFormatter DATA_CONSULTA = DateTimeFormatter.ofPattern("dd-MM-uuuu");
    private static final ConcurrentHashMap<String, Integer> chamadas = new ConcurrentHashMap<>();
    private static final java.util.concurrent.ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();
    private static final HttpServer FONTE = iniciarFonte();

    @LocalServerPort int porta;
    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void propriedades(DynamicPropertyRegistry registry) {
        registry.add("igreja.liturgia.url", () -> "http://127.0.0.1:" + FONTE.getAddress().getPort() + "/v3");
    }

    @AfterAll
    static void pararFonte() {
        FONTE.stop(0);
        EXECUTOR.shutdownNow();
    }

    @Test
    void consultaHojeEmBrasiliaSemToken() throws Exception {
        var hoje = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        assertThat(consultar("", 200).path("data").asText()).isEqualTo(hoje.format(DATA_RETORNO));
        assertThat(chamadas).containsKey("/v3/" + hoje.format(DATA_CONSULTA));
    }

    @Test
    void preservaCelebracoesOrdemAlternativasEUsaCacheDaMesmaData() throws Exception {
        var primeira = consultar("?data=2026-04-04", 200);
        var celebracoes = primeira.path("celebracoes");
        assertThat(celebracoes.size()).isEqualTo(2);
        assertThat(celebracoes.get(0).path("principal").asBoolean()).isFalse();
        assertThat(celebracoes.get(1).path("principal").asBoolean()).isTrue();
        var leituras = celebracoes.get(1).path("leituras");
        assertThat(leituras.get(0).path("ordem").asInt()).isEqualTo(1);
        assertThat(leituras.get(1).path("rotulo").asText()).isEqualTo("Leitura alternativa");
        assertThat(leituras.get(1).path("opcoes").size()).isEqualTo(2);
        assertThat(leituras.get(1).path("opcoes").get(0).path("referencia").isNull()).isTrue();
        assertThat(leituras.get(1).path("opcoes").get(1).path("refrao").asText()).isEqualTo("Exemplo");
        assertThat(consultar("?data=2026-04-04", 200)).isEqualTo(primeira);
        assertThat(chamadas.get("/v3/04-04-2026")).isEqualTo(1);
    }

    @Test
    void recusaDataInvalida() throws Exception {
        for (String data : new String[]{"2026-02-29", "2026-4-04", "04-04-2026", "", "0000-01-01"}) {
            assertThat(consultar("?data=" + data, 400).path("code").asText()).isEqualTo("INVALID_DATE");
        }
    }

    @Test
    void removeDatasAntigasAoUltrapassarCapacidade() throws Exception {
        var inicio = LocalDate.of(2024, 1, 1);
        for (int i = 0; i <= 32; i++) consultar("?data=" + inicio.plusDays(i), 200);
        consultar("?data=" + inicio, 200);
        assertThat(chamadas.get("/v3/01-01-2024")).isEqualTo(2);
    }

    @Test
    void rejeitaFalhaTimeoutEDataDiferenteMesmoComOutroDiaEmCache() throws Exception {
        consultar("?data=2026-02-01", 200);
        for (String data : new String[]{"2026-02-02", "2026-02-03", "2026-02-04"}) {
            assertThat(consultar("?data=" + data, 503).path("code").asText()).isEqualTo("LITURGY_UNAVAILABLE");
        }
    }

    private JsonNode consultar(String parametros, int esperado) throws Exception {
        var requisicao = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + porta + "/api/liturgia-diaria" + parametros))
                .timeout(java.time.Duration.ofSeconds(4)).build();
        var resposta = http.send(requisicao, HttpResponse.BodyHandlers.ofString());
        assertThat(resposta.statusCode()).isEqualTo(esperado);
        return json.readTree(resposta.body());
    }

    private static HttpServer iniciarFonte() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v3/", LiturgiaDiariaTests::responder);
            server.setExecutor(EXECUTOR);
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static void responder(HttpExchange exchange) throws IOException {
        try (exchange) {
            var caminho = exchange.getRequestURI().getPath();
            chamadas.merge(caminho, 1, Integer::sum);
            if (caminho.endsWith("02-02-2026")) {
                exchange.sendResponseHeaders(502, -1);
                return;
            }
            if (caminho.endsWith("03-02-2026")) {
                try { Thread.sleep(900); } catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
            }
            var data = LocalDate.parse(caminho.substring("/v3/".length()), DATA_CONSULTA);
            if (caminho.endsWith("04-02-2026")) data = data.minusDays(1);
            var resposta = """
                    {"data":"%s","celebracoes":[
                      {"id":"opcional","liturgia":"Celebração fictícia A","principal":false},
                      {"id":"principal","liturgia":"Celebração fictícia B","principal":true,
                       "leituras":[{"ordem":1,"rotulo":"Abertura","opcoes":[{"texto":"Exemplo A"}]},
                       {"ordem":2,"rotulo":"Leitura alternativa","opcoes":[
                         {"texto":"Exemplo B","referencia":null},{"texto":"Exemplo C","refrao":"Exemplo"}]}]}]}
                    """.formatted(data.format(DATA_RETORNO)).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resposta.length);
            exchange.getResponseBody().write(resposta);
        }
    }
}
