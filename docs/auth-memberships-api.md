# Contrato da API de contas, organizações e vínculos

`GET /api/auth/me/profile` retorna `{username,name,email,phone,address,editableFields}` da conta autenticada. `PATCH /api/auth/me/profile` aceita `{name}` e retorna o mesmo formato. O nome é o campo editável nesta etapa. As operações não recebem ID de usuário, e contatos, cargos e permissões seguem seus próprios fluxos.

Para solicitar vínculo após o cadastro, consulte `GET /api/v1/organizations` e envie `POST /api/v1/membership-requests` com `{organizationId}`. O vínculo solicitado aparece em `GET /api/auth/me` com seu estado. Repetir uma solicitação para a mesma organização retorna 409.

## Sessão e perfis paroquiais

`GET /api/auth/me` mantém `id`, `username` e `authorities` e acrescenta:

- `parishRole`: `USER`, `ADMIN` (secretaria) ou `SUPERUSER`.
- `memberships`: solicitações e vínculos da própria conta, no formato descrito abaixo.
- `capabilities`: lista de `MANAGE_USERS`, `MANAGE_PROFILES`, `MANAGE_ORGANIZATIONS`, `APPROVE_ANY_MEMBERSHIP`, `ASSIGN_COORDINATORS` e `ASSIGN_ADMIN`. A última é exclusiva de superusuários. A coordenação e a liderança têm acesso local derivado de um vínculo aprovado com o cargo aplicável à organização.

`GET /api/v1/users`, `POST /api/v1/users` e a atualização dos perfis configuráveis preservam os campos existentes e retornam também `parishRole`. Novo cadastro começa em `USER`. O `POST` aceita o campo opcional `organizationIds`, uma lista de UUIDs (ausência equivale a nenhum vínculo solicitado). A conta e as solicitações pendentes são gravadas em uma transação. IDs inexistentes retornam `400`. Os perfis configuráveis continuam disponíveis e não concedem papéis paroquiais nem cargos locais.

`PUT /api/v1/users/{id}/parish-role` aceita `{"parishRole":"ADMIN"}` ou `{"parishRole":"USER"}` e retorna `200` com a conta. Exige superusuário e opera sobre contas que não são superusuárias. O perfil interno `ADMIN` do catálogo antigo permanece protegido. Ele é distinto do papel paroquial retornado em `parishRole`.

## Organizações

| Método e rota | Regra e resposta |
| --- | --- |
| `GET /api/v1/organizations` | Autenticado. `200` com o catálogo |
| `POST /api/v1/organizations` | Administrador ou superusuário. `201` com a organização criada |

Criação aceita `{name, type, movementId?}`. Tipo é `MOVEMENT`, `MUSIC_GROUP`, `PASTORAL` ou `MINISTRY`. Objeto de resposta `{id, name, type, musicMinistryId, movementId}`. `musicMinistryId` é definido pelo servidor para grupos musicais, sempre apontando para o Ministério de Música. Só um grupo musical pode informar `movementId` e ele precisa apontar para um movimento. Relações ausentes são `null`.

## Solicitações e vínculos

Objeto de resposta:

```json
{
  "id": "uuid-da-solicitacao",
  "userId": "uuid-da-conta",
  "username": "usuario",
  "organization": {"id":"uuid-da-organizacao","name":"Organização","type":"MOVEMENT","musicMinistryId":null,"movementId":null},
  "status": "PENDING",
  "role": null,
  "requestedAt": "2026-12-28T12:00:00Z",
  "approvedAt": null,
  "approvedBy": null
}
```

| Método e rota | Regra e resposta |
| --- | --- |
| `GET /api/v1/membership-requests` | `200` com os próprios pedidos e os pedidos das organizações coordenadas pelo ator. Administradores e superusuários veem todos |
| `GET /api/v1/membership-requests/{id}` | `200` com a solicitação, no mesmo escopo |
| `POST /api/v1/membership-requests` | Autenticado. Corpo `{organizationId}`. `201` com solicitação própria e pendente |
| `PUT /api/v1/membership-requests/{id}/approval` | Sem corpo. `200` com a solicitação aprovada. Administrador, superusuário ou coordenador ativo daquela organização. Repetir preserva o primeiro aprovador |
| `PUT /api/v1/membership-requests/{id}/role` | Administrador ou superusuário. Corpo `{role}` com `MEMBER` ou o cargo de liderança aplicável (`LEADER` para grupo musical e `COORDINATOR` para movimento, pastoral e ministério). `200` com o vínculo atualizado. Só funciona após aprovação |

`GET /api/v1/membership-requests` também aceita `organizationId` e `status` como filtros. `PENDING` tem cargo nulo e sem acesso. `APPROVED` tem cargo inicial `MEMBER` e informa quem aprovou. Em grupo musical, o cargo local `LEADER` representa a liderança do grupo. O cargo não concede coordenação do Ministério de Música nem de um movimento vinculado.

## Notificações internas

`GET /api/v1/membership-notifications` retorna `200` com `[{id, type, createdAt, membership}]`. O tipo é `MEMBERSHIP_REQUESTED` e `membership` tem o formato acima, no estado atual. Cada solicitação gera uma notificação persistente no momento do cadastro. O coordenador atual da organização pode consultá-la após aprovação. Um superusuário pode consultar todas. Uma secretaria que não coordena a organização acompanha as solicitações pelo endpoint de pedidos.

## Erros

`400` para entrada inválida ou referência inválida na criação de usuário, `401` sem sessão, `403` para operação fora do escopo, `404` para recurso inexistente e `409` para duplicata ou transição incompatível (por exemplo, atribuição de cargo pendente). Os endpoints existentes preservam seus status e payloads, com os acréscimos indicados. Consulte o [contrato do Calendário e das escalas](calendar-api.md) para as operações de agendamento e equipes.

## Catálogo e registros históricos

O [contrato de cadastro e gestão de contas](public-registration-api.md) documenta o primeiro login, o catálogo ativo, o arquivamento e a exclusão. Objetos de vínculo retornam também `active`. Depois que uma conta é excluída, os vínculos aprovados preservados aparecem com `active: false` e nome técnico anonimizado.

Grupos musicais usam "LEADER" ou "MEMBER". Nos demais tipos, use "COORDINATOR" ou "MEMBER". A V9 converte a coordenação musical legada. Para compatibilidade, pedidos antigos com "COORDINATOR" no grupo musical retornam "LEADER".
