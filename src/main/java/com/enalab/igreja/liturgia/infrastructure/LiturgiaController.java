package com.enalab.igreja.liturgia.infrastructure;

import com.enalab.igreja.liturgia.application.ConsultarLiturgia;
import com.enalab.igreja.liturgia.domain.LiturgiaIndisponivel;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

@RestController
@RequiredArgsConstructor
class LiturgiaController {
    private final ConsultarLiturgia liturgia;

    @GetMapping("/api/liturgia-diaria")
    ResponseEntity<JsonNode> consultar(@RequestParam(required = false) String data) {
        if (data != null && (!data.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || data.startsWith("0000-"))) {
            throw new DateTimeParseException("Data inválida", data, 0);
        }
        LocalDate solicitada = data == null ? null : LocalDate.parse(data);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(liturgia.executar(solicitada));
    }

    @ExceptionHandler(DateTimeParseException.class)
    ResponseEntity<Erro> dataInvalida() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(new Erro("INVALID_DATE"));
    }

    @ExceptionHandler(LiturgiaIndisponivel.class)
    ResponseEntity<Erro> indisponivel() {
        return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).body(new Erro("LITURGY_UNAVAILABLE"));
    }

    record Erro(String code) {}
}
