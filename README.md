# Backend da Paróquia Sagrado Coração de Jesus

Execute o backend em `C:\enalab\igreja\back` com Java 21 e Maven. O módulo `auth` segue as camadas `domain`, `application` e `infrastructure` do [default-auth](https://github.com/enacreditavel/default-auth).

## Configuração local

Crie uma base vazia no MySQL e configure as variáveis de ambiente antes de rodar a aplicação.

| Variável | Valor |
| --- | --- |
| `IGREJA_DB_URL` | URL JDBC da base, por exemplo `jdbc:mysql://localhost:3306/igreja` |
| `IGREJA_DB_USERNAME` | Usuário do MySQL |
| `IGREJA_DB_PASSWORD` | Senha do MySQL |
| `IGREJA_JWT_SECRET` | Chave aleatória de pelo menos 32 bytes codificada em Base64 |
| `IGREJA_JWT_DURATION` | Duração opcional do token. Padrão de 10 horas |
| `IGREJA_ADMIN_USERNAME` | Nome de usuário do primeiro administrador |
| `IGREJA_ADMIN_EMAIL` | E-mail do primeiro administrador |
| `IGREJA_ADMIN_PASSWORD` | Senha do primeiro administrador com pelo menos 8 caracteres e até 72 bytes em UTF-8 |

O Flyway cria as tabelas do módulo na primeira execução. Em uma base vazia, informar as três variáveis do administrador cria a conta com o perfil `ADMIN` e a permissão `HOMELANDER`. Após a criação, as três variáveis podem ser removidas do ambiente.

```powershell
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

## Autenticação

- `POST /api/auth/login` recebe um JSON com `username` e `password`. Retorna `200`, o campo `token` e o cabeçalho `Authorization: Bearer <token>`. Credenciais incorretas retornam `401`.
- `GET /api/auth/me` recebe o cabeçalho `Authorization: Bearer <token>` e retorna `id`, `username` e `authorities`. A API consulta as permissões atuais no banco a cada requisição autenticada.

- Ao abrir "/api/auth/me" diretamente no navegador, inicie também o frontend. A navegação HTML aponta para a tela de sessão. Em desenvolvimento, o endereço padrão é "http://localhost:5173/sessao". A variável "IGREJA_FRONTEND_SESSION_URL" permite configurar outro endereço.

## Administração de usuários

Os endpoints abaixo exigem um token Bearer com a permissão `HOMELANDER`.

| Método e caminho | Corpo | Resposta |
| --- | --- | --- |
| `GET /api/v1/users` | | `200` com a lista de usuários e seus dados de contato |
| `POST /api/v1/users` | `name`, `username`, `email`, `phone`, `address` e `password` | `201` com a nova conta |
| `PUT /api/v1/users/{id}/password` | `password` | `204` após redefinir a senha |

O e-mail precisa ter formato válido. O telefone aceita de 8 a 15 dígitos, DDI opcional e formatação usual. O endereço é obrigatório para novas contas. A senha tem mínimo de 8 caracteres e máximo de 72 bytes em UTF-8. A nova conta pode fazer login e começa sem permissões administrativas.

A migração Flyway V2 preserva as contas existentes. Os campos de telefone e endereço podem estar vazios nessas contas. Redefinir a senha invalida os tokens anteriores da conta.

### Recuperar a senha do primeiro administrador

Se perder o acesso ao primeiro administrador, execute no diretório do backend com Java 21 e acesso ao MySQL:

```powershell
.\mvnw.cmd package
java -jar .\target\igreja-back-0.0.1-SNAPSHOT.jar --spring.main.web-application-type=none --igreja.auth.recovery.initial-admin=true
```

Digite e confirme a nova senha no terminal. A digitação fica oculta. O comando atualiza somente o primeiro administrador cadastrado pelo bootstrap e encerra sem subir o servidor HTTP.

## Perfis e permissões

Os administradores gerenciam perfis pelo módulo de autenticação.

| Método e caminho | Corpo | Resposta |
| --- | --- | --- |
| `GET /api/v1/permissions` | | Catálogo de permissões selecionáveis |
| `GET /api/v1/profiles` | | Perfis e suas permissões |
| `POST /api/v1/profiles` | `name`, `permissionIds` | `201` com o perfil criado |
| `PUT /api/v1/profiles/{id}/permissions` | `permissionIds` | `200` com o perfil atualizado |
| `PUT /api/v1/users/{id}/profiles` | `profileIds` | `200` com o usuário e os perfis atualizados |

Os conjuntos de IDs nos `PUT` substituem as seleções anteriores. Um conjunto vazio remove todas as permissões ou perfis selecionáveis. O perfil `ADMIN` e a permissão `HOMELANDER` ficam protegidos. Perfis protegidos já atribuídos são preservados.

A migração Flyway V3 insere o catálogo sem alterar as contas. A permissão `USER_READ` permite consultar a lista de usuários e seus dados de contato. As permissões de finanças, liturgia, música, calendário e avisos serão usadas pelos respectivos módulos quando estiverem disponíveis. A API consulta as permissões atuais a cada requisição autenticada.

## Contas paroquiais e organizações

O [contrato de contas e vínculos](docs/auth-memberships-api.md) documenta o catálogo de organizações, a solicitação e a aprovação de vínculos, as notificações e os cargos.

As migrações V4 e V5 preservam os usuários, senhas e perfis configuráveis. A conta criada pelo bootstrap do primeiro administrador é identificada pelo UUID fixo e pelo vínculo interno protegido. Só essa conta é migrada para superusuário automaticamente. As demais contas começam como usuários comuns.

Para provisionar um segundo superusuário, por exemplo a conta do padre, crie a conta primeiro e confira, com a pessoa responsável, o UUID que será provisionado. Em um terminal com acesso operacional ao backend e ao MySQL, execute a partir da raiz do backend:

```powershell
.\mvnw.cmd package
java -jar .\target\igreja-back-0.0.1-SNAPSHOT.jar --spring.main.web-application-type=none --igreja.auth.provision.superuser-id=UUID_DA_CONTA
```

A atribuição de superusuário é operacional e usa o UUID explícito. Pelo app, só o superusuário pode atribuir ou remover o papel paroquial de administrador. A recuperação de senha do administrador inicial continua documentada acima.

## Cadastro, primeiro login e gestão de contas

O [contrato de cadastro e primeiro login](docs/public-registration-api.md) descreve ambos os cadastros, a confirmação, o catálogo e a exclusão de contas. O cadastro não envia mensagens. Contas sem um contato comprovado precisam confirmar por e-mail ou SMS no próximo login por senha. Provas da versão anterior são preservadas pela V7. Os tokens legados continuam válidos até expirar ou serem revogados pela redefinição de senha ou exclusão.

O cadastro público guarda as escolhas de organizações até a confirmação. O administrativo continua criando os pedidos pendentes imediatamente. O catálogo público contém apenas organizações ativas. Uma organização arquivada preserva vínculos e notificações.

A V8 permite ao superusuário excluir contas com confirmação do nome de usuário e da própria senha. A conta inicial permanece protegida pelo comando local de recuperação. A exclusão anonimiza o registro necessário ao histórico, retira pedidos pendentes próprios e revoga sessões imediatamente.

### Configuração dos provedores

| Canal | Variáveis |
| --- | --- |
| Proteção da confirmação | `IGREJA_REGISTRATION_SECRET`, chave Base64 aleatória de pelo menos 32 bytes, distinta da JWT |
| E-mail | `IGREJA_SMTP_HOST`, `IGREJA_SMTP_PORT` (padrão 587), `IGREJA_SMTP_USERNAME`, `IGREJA_SMTP_PASSWORD`, `IGREJA_MAIL_FROM`. `IGREJA_SMTP_AUTH` e `IGREJA_SMTP_STARTTLS` são habilitados por padrão |
| SMS | `IGREJA_TWILIO_ACCOUNT_SID`, `IGREJA_TWILIO_AUTH_TOKEN` e `IGREJA_TWILIO_VERIFY_SERVICE_SID`. O serviço Verify deve usar seis dígitos e validade de dez minutos |

O desafio expira em 30 minutos. São permitidos até quatro envios separados por pelo menos 60 segundos e até cinco tentativas de código. Os limites usam a conexão registrada pelo servidor, sem confiar em cabeçalhos encaminhados. O e-mail substitui o código no reenvio. O [Twilio Verify](https://www.twilio.com/docs/verify/api/verification-check) pode manter o mesmo SMS durante a validade da verificação.



## Docker

Consulte o [guia de Docker](docs/docker-producao.md) para configurar o Compose, testar localmente e preparar o reaproveitamento do volume MySQL.
