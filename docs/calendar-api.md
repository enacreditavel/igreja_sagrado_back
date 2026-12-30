# API do Calendário

Base: `/api/v1/calendar`. Horários usam ISO 8601 com offset. A recorrência semanal mantém a hora local de `America/Maceio`. Intervalos são semiabertos [início, término). Datas da listagem usam filtros `from` e `to` (ISO 8601); sem filtros, a janela começa no dia corrente no fuso paroquial e cobre 31 dias.

| Operação | Método e caminho |
| --- | --- |
| Calendário público | `GET /public/events?from=&to=` |
| Calendário interno e pedidos visíveis | `GET /events?from=&to=&status=&participation=` |
| Ocorrência visível | `GET /events/{id}` |
| Campos para editar a ocorrência | `GET /events/{id}/edit`, exige permissão de edição |
| Diretório autenticado para selecionar o celebrante | `GET /directory?q=`, para o formulário do evento |
| Pessoas elegíveis para uma equipe | `GET /events/{id}/teams/{area}/directory?q=`, exige `canAssign` |
| Criar evento ou série | `POST /events` |
| Editar ocorrência ou série | `PUT /events/{id}?scope=OCCURRENCE` |
| Aprovar ocorrência ou série | `PUT /events/{id}/approval?scope=OCCURRENCE` |
| Cancelar ocorrência ou série | `PUT /events/{id}/cancellation?scope=OCCURRENCE` |
| Pedidos e equipes pendentes no período | `GET /pending?from=&to=` |
| Delegar equipe | `PUT /events/{id}/teams/{area}/delegation` com `{organizationId}`; nulo retoma atribuição direta |
| Indicar ou substituir integrantes | `PUT /events/{id}/teams/{area}/assignments` com `{assignments:[{userId,role}]}` |
| Confirmar equipe | `PUT /events/{id}/teams/{area}/confirmation` |
| Ver conflitos pessoais antes de responder | `GET /events/{id}/conflicts` |
| Responder convite para servir | `PUT /events/{id}/teams/{area}/response` com `{accepted:true}` |
| Responder comparecimento privado | `PUT /events/{id}/attendance` com `{accepted:true}` |
| Notificações internas do ator | `GET /notifications` |
| Histórico acessível a organizadores, secretaria e superusuários | `GET /events/{id}/history` |

Criação/edição usam nome, tipo, início, término ou duração, local, uso do prédio, visibilidade e áreas necessárias. Exemplo:

```json
{"name":"Missa dominical","type":"MASS","startsAt":"2027-01-10T08:00:00-03:00","durationMinutes":60,"location":"Igreja matriz","churchBuilding":true,"visibility":"PUBLIC","requiredAreas":["LITURGY","MUSIC","EUCHARIST"],"responseDeadline":"2027-01-09T18:00:00-03:00","host":{"userId":null,"guestName":"Celebrante convidado"},"transport":null,"organizationId":null,"recurrence":{"until":"2027-03-28"}}
```

Tipos: `MASS, ADORATION, FORMATION, OTHER`. Visibilidade: `PUBLIC, PRIVATE`. Privado exige movimento ativo. `organizationId` é a organização proponente. `host` é opcional e aceita somente um entre `userId` e `guestName`. Transporte opcional para evento externo: `{driver,departureAt,returnAt}`. A recorrência semanal é opcional e `until` é inclusivo. Apoiar `scope=SERIES` quando a ocorrência pertencer a uma série. Criação responde `201` com lista de ocorrências; alterações, aprovações e cancelamentos retornam lista atualizada. Por padrão a criação fica `PENDING`; superusuário aprova no endpoint próprio e secretaria registra aprovação depois de consultar o padre.

Calendário público retorna `[{id,name,location,startsAt,endsAt,hostName}]`, somente ocorrências públicas aprovadas. Interno retorna `EventView` com esses campos e `seriesId,type,churchBuilding,visibility,status,organizationId,creatorId,responseDeadline,transport,requiredAreas,teams,attendance,capabilities,warnings`, conforme permissão. Estados: `PENDING, APPROVED, CANCELLED`. Equipes: `PENDING, ASSIGNED, CONFIRMED`. Respostas: `PENDING, ACCEPTED, DECLINED`. Áreas: `LITURGY, MUSIC, EUCHARIST`. Funções: `READER, COMMENTARY_PRAYERS, PSALMIST, SINGER, INSTRUMENTALIST, SOUND_OPERATOR, EUCHARISTIC_MINISTER`. Papel de grupo musical: `LEADER`; os demais cargos seguem `COORDINATOR` e `MEMBER`.

Sobreposição impeditiva retorna `409 {"code":"CHURCH_TIME_CONFLICT","conflicts":[...]}`. Avisos usam `OVERLAP` ou `PERSONAL_OVERLAP`, com `massInvolved`; detalhes de eventos privados são omitidos onde não autorizados. Resposta afirmativa com conflito pessoal exige reenviar com `acknowledgeConflict:true`. Outros retornos: `400` validação, `401` sem login, `403` operação não permitida, `404` ocorrência indisponível, `409` transição inválida.

## Equipes e capacidades

`teams` é uma lista de `{area,organizationId,status,assignments,capabilities}`. Cada indicação inclui `userId`, `name`, `role` e `response`. As capacidades de equipe são booleanos em `canDelegate`, `canAssign`, `canConfirm` e `canRespond`. Em `EventView.capabilities`, use `canViewStatus`, `canEdit`, `canCancel`, `canApprove`, `canViewHistory` e `canRespondAttendance`. A ausência de uma capacidade equivale a falso.

Somente o criador, o superusuário e a secretaria consultam eventos pendentes ou cancelados e recebem `canViewStatus`. O campo `status` continua no contrato interno para controlar o fluxo. Em detalhes, `responseDeadline` é informado a coordenadores dos ministérios envolvidos e a líderes ou coordenadores da organização delegada. O formulário de edição recupera o valor existente pela rota própria.

O diretório de uma equipe retorna `[{id,name}]` e limita os resultados a integrantes com vínculo aprovado e ativo com a organização responsável. Na indicação direta, essa organização é o ministério da área. Após delegação, é o grupo musical ou movimento designado. A API valida esse mesmo conjunto ao salvar indicações. Uma pessoa que só consulta o evento não tem acesso ao diretório de equipe.

Respostas ficam em `assignment.response` e `attendance`. As ações de responder só ficam disponíveis para convites `PENDING`. Uma resposta idêntica pode ser repetida sem alterar o estado. Alterar uma resposta já registrada retorna `409 INVALID_STATE`. Se uma nova função for atribuída para a mesma pessoa na mesma equipe, ela abre uma resposta pendente sem alterar o histórico das indicações anteriores.

Notificações retornam `{id,eventId,eventName,type,actorId,actorName,createdAt,responseDeadline}`. Uma delegação gera `TEAM_DELEGATED_MUSIC` ou `TEAM_DELEGATED_LITURGY` para os líderes e coordenadores ativos da organização responsável, com o nome do evento quando visível. O prazo é informado nos pedidos, delegações e lembretes de escala quando definido e visível ao destinatário. A secretaria consulta o histórico administrativo. Histórico de escalas e respostas individuais permanece nas visões autorizadas das equipes e organizadores. Alterações de horário ou local notificam participantes que aceitaram. A remoção de uma área notifica quem estava indicado.

Conflitos pessoais incluem convites pendentes e aceitos, preservando os detalhes dos eventos privados conforme o acesso. A confirmação de comparecimento ou serviço com conflito retorna `PERSONAL_TIME_CONFLICT` até o cliente confirmar com `acknowledgeConflict:true`.

## Filtros da navegação mobile

`GET /api/v1/calendar/capabilities` exige sessão e retorna `{canManageSchedule,canCreateEvent}`. A permissão global de escala habilita o painel Pendências. As ações sobre cada equipe continuam sujeitas às permissões da própria ocorrência. A permissão de criação também cobre solicitações pelos coordenadores de organizações.

`participation` aceita `ALL` (padrão), `SERVING` e `PENDING_INVITATIONS`. `SERVING` retorna só ocorrências aprovadas com indicação própria aceita. `PENDING_INVITATIONS` retorna ocorrências aprovadas com indicação própria pendente ou confirmação de presença privada pendente de integrante ativo. Os filtros mantêm a janela, a visibilidade e as capacidades do ator. Visitantes usam o calendário público.

## Central de notificações

`GET /api/v1/notifications` exige sessão e retorna uma lista sem paginação, da notificação mais recente para a mais antiga. Cada item tem `{id,type,targetType,targetId,accessible,title,createdAt,responseDeadline,actorName,readAt}`. `readAt` é nulo até que a conta abra o item. Ao abrir um aviso, chame `PUT /api/v1/notifications/{id}/read` sem corpo. A operação retorna 204, mantém a primeira data de leitura e retorna 404 para um aviso fora da central da conta. Consultar a lista não altera o estado de leitura.

- `MEMBERSHIP_REQUEST` aponta para o ID da solicitação em `GET /api/v1/membership-requests/{id}`. As notificações seguem os destinatários do endpoint existente `GET /api/v1/membership-notifications`.
- `CALENDAR_EVENT` aponta para a ocorrência em `GET /api/v1/calendar/events/{id}`. Se o acesso ao evento tiver mudado, o aviso continua disponível com `accessible:false` e os campos `title`, `actorName` e `responseDeadline` nulos. A interface mantém o Calendário aberto e informa que o item está indisponível. Faça o mesmo para respostas `403` ou `404` do alvo após a consulta da central.
- `EVENT_PUBLISHED` é registrado no momento da aprovação para todas as contas ativas quando o evento é público e apenas para integrantes ativos da organização quando privado. Cada ocorrência e destinatário geram um único aviso de publicação. Mudança de público pode notificar destinatários novos. Aprovação, participação e escala continuam gerando os avisos específicos.

Os endpoints anteriores de notificação continuam disponíveis. A central não gera avisos retroativos para eventos já aprovados antes da atualização.
