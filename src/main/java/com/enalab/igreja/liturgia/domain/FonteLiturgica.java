package com.enalab.igreja.liturgia.domain;

import tools.jackson.databind.JsonNode;
import java.time.LocalDate;

public interface FonteLiturgica {
    JsonNode consultar(LocalDate data);
}
