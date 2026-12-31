# Liturgia Diária

`GET /api/liturgia-diaria` é público. Por padrão, retorna o dia corrente em `America/Sao_Paulo`. Use `?data=AAAA-MM-DD` para consultar uma data do calendário. O módulo funciona de forma independente dos eventos.

Em caso de sucesso, o JSON mantém o formato da fonte V3. `data` é `DD/MM/AAAA` e `celebracoes` mantém a ordem recebida. A celebração padrão é identificada por `principal:true`. Cada celebração preserva `leituras`, `ordem`, `rotulo`, `opcoes` e os campos opcionais da fonte. [Contrato da fonte V3](https://github.com/Dancrf/liturgia-diaria/blob/main/docs/v3/README.md)

| HTTP | Corpo |
| --- | --- |
| 200 | Objeto V3 para a data solicitada |
| 400 | `{"code":"INVALID_DATE"}` |
| 503 | `{"code":"LITURGY_UNAVAILABLE"}` |

A integração usa limite de conexão e de leitura de quatro segundos por operação. As respostas bem-sucedidas ficam em memória por até seis horas, em um cache de até 32 datas. Uma resposta de outra data ou indisponibilidade da fonte nunca é substituída pelo texto de outro dia.

As propriedades `igreja.liturgia.url` e `igreja.liturgia.timeout` permitem configurar o endereço e o timeout do provedor. Os testes de integração usam uma fonte HTTP local com conteúdo fictício.
