# Cadastro, primeiro login e catálogo de organizações

## Payload compartilhado do cadastro

`POST /api/auth/registration` (público) e `POST /api/v1/users` (administração) aceitam:

```json
{
  "name": "Nome da pessoa",
  "username": "usuario",
  "password": "<senha>",
  "email": "pessoa@example.test",
  "phone": "(11) 91234-5678",
  "address": {
    "postalCode": "01.234-567",
    "street": "Rua Exemplo",
    "number": "S/N",
    "complement": "Apartamento 2",
    "neighborhood": "Bairro",
    "city": "São Paulo",
    "state": "SP"
  },
  "organizationIds": []
}
```

O complemento e `organizationIds` são opcionais. CEP nos formatos `99999999`, `99999-999` ou `99.999-999`, celular brasileiro com DDD e DDI +55 opcional, UF brasileira e número ou `S/N`. A API armazena o CEP sem hífen, o celular em E.164 e mantém o endereço de exibição no cadastro. A criação administrativa também aceita `address` textual e telefone no formato legado. A confirmação da senha pertence à interface. Nenhum cadastro envia código automaticamente.

- Autocadastro retorna `201 {"state":"ACCOUNT_CREATED"}`. As indicações de organizações só viram pedidos pendentes após a primeira confirmação. Nome de usuário indisponível gera `409 {"code":"REGISTRATION_UNAVAILABLE"}`.
- Cadastro administrativo continua retornando `201` com o usuário criado. As indicações viram pedidos pendentes nesse momento, como antes.
- `GET /api/auth/registration/organizations` é público e retorna somente `[{id,name,type}]` para organizações ativas. `GET /api/v1/organizations` retorna o catálogo ativo para usuários autenticados.

## Login e confirmação

`POST /api/auth/login` recebe `{username,password}`:

- `200 {"token":"..."}` se a conta já tem um contato verificado. O cabeçalho Bearer permanece.
- `202 {"state":"VERIFICATION_REQUIRED","attemptId":"uuid","expiresAt":"ISO-8601","channels":[{"channel":"EMAIL","maskedDestination":"p***@e***"},{"channel":"SMS","maskedDestination":"+55 •••••••1234"}]}` se precisa confirmar. Nenhum token é emitido. Só são listados os canais com contato utilizável e provedor configurado.
- `409 {"code":"NO_VERIFICATION_CHANNEL"}` se a conta não pode usar nenhum canal. `401` para credenciais incorretas.

As rotas abaixo recebem a tentativa opaca emitida após a autenticação por senha. Use apenas os destinos da conta, sem enviar contatos nas ações.

| Método e caminho | Corpo e resposta |
| --- | --- |
| `POST /api/auth/login/verification/{attemptId}/send` | `{"channel":"EMAIL"}` ou `{"channel":"SMS"}`. `202` com o desafio |
| `POST /api/auth/login/verification/{attemptId}/resend` | Sem corpo. `202` com o desafio atualizado |
| `POST /api/auth/login/verification/{attemptId}/verify` | `{"code":"012345"}`, sempre string de seis dígitos. `200 {"token":"..."}` e cabeçalho Bearer |

O desafio contém `{attemptId,channel,maskedDestination,expiresAt,resendAvailableAt}` e horários ISO 8601. É possível trocar de canal com `send`, respeitando o intervalo. Use `resend` para o canal já escolhido. A sessão normal se inicia só após a confirmação. Tentativas expiram em 30 minutos e são invalidadas pela troca de senha. A API antiga de envio e confirmação em `/api/auth/registration/{id}` foi substituída pelas rotas acima.

| Status | Código |
| --- | --- |
| `400` | `INVALID_INPUT` ou `INVALID_CODE` |
| `404` | `VERIFICATION_NOT_FOUND` |
| `409` | `VERIFICATION_UNAVAILABLE` (tentativa encerrada ou confirmação indisponível) ou `NO_VERIFICATION_CHANNEL` |
| `410` | `VERIFICATION_EXPIRED` (código ou tentativa expirados) |
| `429` | `LIMIT_REACHED` |
| `503` | `DELIVERY_UNAVAILABLE` |

## Gestão de organizações

Tipos existentes `MOVEMENT`, `MUSIC_GROUP`, `PASTORAL` e `MINISTRY`. Resposta autenticada `{id,name,type,musicMinistryId,movementId,active}`.

| Método e caminho | Regra e resposta |
| --- | --- |
| `GET /api/v1/organizations/manage?type=&active=` | Só superusuário. Ambos os filtros são opcionais; sem filtros lista ativas e arquivadas |
| `POST /api/v1/organizations` | Criação existente para administração e superusuário. Recebe `{name,type,movementId?}`, retorna `201` com organização ativa |
| `PUT /api/v1/organizations/manage/{id}` | Só superusuário. Recebe `{name,movementId?}`, retorna `200` com organização atualizada. Tipo e ID são fixos |
| `PUT /api/v1/organizations/manage/{id}/state` | Só superusuário. Recebe `{active:false}` para arquivar ou `{active:true}` para reativar. Retorna `200` com a organização |

O Ministério de Música de referência permanece ativo. Um movimento com grupo musical ativo vinculado não pode ser arquivado, e um grupo não pode ser reativado enquanto seu movimento estiver arquivado. Nenhum arquivamento apaga históricos, vínculos, pedidos ou notificações. Operações proibidas retornam `403`, alvos inexistentes retornam `404`, referências inválidas retornam `400` e conflitos de estado/nome retornam `409`. A sessão de superusuário informa a capacidade `MANAGE_ORGANIZATION_CATALOG` para a nova área.

## Exclusão de contas

`DELETE /api/v1/users/{id}` é exclusivo de `SUPERUSER` autenticado. Corpo `{"username":"nome-exato-da-conta","password":"senha-do-operador"}`. O ID da URL e o nome digitado devem apontar para a mesma conta. A senha é do operador. A resposta de sucesso é `204` sem corpo. A operação invalida login, sessões e confirmações do alvo. A conta some das listas ativas. Pedidos pendentes do próprio alvo são retirados da fila. Vínculos aprovados da conta e aprovações feitas por ela mantêm referências técnicas anonimizadas.

| Status | Código |
| --- | --- |
| 400 | `INVALID_INPUT` ou `USERNAME_MISMATCH` |
| 401 | Sem sessão válida |
| 403 | Sem permissão ou `CONFIRMATION_FAILED` |
| 404 | `USER_NOT_FOUND` (inclui conta já excluída) |
| 409 | `SELF_DELETION` ou `PROTECTED_ACCOUNT` |
| 429 | `LIMIT_REACHED` |

A conta de bootstrap fica preservada porque o comando local de recuperação tem um alvo fixo. A operação nunca permite autoexclusão. A sessão de superusuário também anuncia a capacidade `DELETE_USERS`.