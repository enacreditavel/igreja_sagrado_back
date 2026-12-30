# Ambiente local sem confirmação de conta

O perfil opt-in `first-login-local` atende em `127.0.0.1:8081` e usa a base dedicada `igreja_first_login_local` no MySQL da máquina. O Vite local usa a porta `5173`. O gateway público e o backend normal usam `4173` e `8080` com a política de verificação habitual.

## H2 persistente

Na pasta de trabalho **App Igreja**, execute .\backend-local-8081\start-h2-local.ps1 para iniciar o H2 com os perfis first-login-local e dev-h2. O launcher lê o segredo de bootstrap protegido por DPAPI e cria o superusuário apenas na primeira execução de uma base vazia. O banco fica em backend-local-8081/h2-runtime/igreja_dev.mv.db. Preserve também o arquivo de chaves protegidas no mesmo diretório para abrir a base após reiniciar.

O JAR local é compilado com Java 21 e o comando mvn -Pdev-h2 package. Copie o JAR gerado para backend-local-8081/target/igreja-dev-h2.jar. Execute .\backend-local-8081\stop-h2-local.ps1 para parar só o backend H2. No frontend, use npm run dev -- --mode first-login-local.

O endpoint público `GET /api/auth/registration/options` retorna `{ "profileDetailsRequired": false }` com os perfis locais H2 ativos. Nesse ambiente, `POST /api/auth/registration` e `POST /api/v1/users` aceitam apenas `username` e `password`. Nome, contatos, endereço parcial ou completo e organizações podem ser omitidos. CEP, número, UF e contatos informados continuam sendo validados; campos em branco não geram prova de contato. No perfil normal e no modo local MySQL, a resposta é `true`. Trate falhas ou a ausência dessa rota como campos obrigatórios.

## Base nova de demonstração

Encerre o backend de desenvolvimento e execute, na pasta **App Igreja**:

```powershell
.\backend-local-8081\stop-h2-local.ps1
.\backend-local-8081\start-h2-local.ps1 -Database demonstracao
```

A base nomeada fica em `backend-local-8081/h2-runtime-demonstracao`. Na primeira inicialização sem contas, o bootstrap cria o superusuário e as 36 contas de demonstração na mesma transação. Bases que já tenham qualquer usuário, inclusive apenas o superusuário, preservam seus dados. Para voltar à base anterior, pare o backend e execute o launcher sem `-Database`.

Nas contas fictícias abaixo, o nome completo, o usuário e a senha usam o mesmo identificador. O bootstrap do superusuário continua usando sua senha DEV protegida. `_int_1`, `_int_2` e `_int_3` são integrantes ativos da organização indicada.

| Organização | Coordenação ou liderança | Integrantes |
| --- | --- | --- |
| Ministério de Música | `musica_coord` | `musica_int_1`, `musica_int_2`, `musica_int_3` |
| Ministério de Liturgia | `liturgia_coord` | `liturgia_int_1`, `liturgia_int_2`, `liturgia_int_3` |
| Ministério da Eucaristia | `euca_coord` | `euca_int_1`, `euca_int_2`, `euca_int_3` |
| Pastoral da Acolhida | `acolhida_coord` | `acolhida_int_1`, `acolhida_int_2`, `acolhida_int_3` |
| Terço dos Homens | `terco_coord` | `terco_int_1`, `terco_int_2`, `terco_int_3` |
| EJC | `ejc_coord` | `ejc_int_1`, `ejc_int_2`, `ejc_int_3` |
| Grupo Musical do Terço dos Homens | `terco_musica_lider` | `terco_musica_int_1`, `terco_musica_int_2`, `terco_musica_int_3` |
| Grupo Musical do EJC | `ejc_musica_lider` | `ejc_musica_int_1`, `ejc_musica_int_2`, `ejc_musica_int_3` |
| Mãe Rainha | `mae_rainha_lider` | `mae_rainha_int_1`, `mae_rainha_int_2`, `mae_rainha_int_3` |

Na Liturgia, delegue ao Terço dos Homens ou ao EJC. Os coordenadores indicam os integrantes de seu movimento, de modo que as duas equipes tenham responsáveis e pessoas distintos. O catálogo atual não tem um tipo próprio para equipe litúrgica. Os grupos musicais do Terço e do EJC estão vinculados a seus respectivos movimentos. Mãe Rainha é um grupo musical de demonstração independente, vinculado ao Ministério de Música.

## Alternativa com MySQL local

1. Crie a base de teste se ainda não existir com `CREATE DATABASE IF NOT EXISTS igreja_first_login_local CHARACTER SET utf8mb4;`.
2. O perfil usa por padrão as credenciais MySQL do `.env`. Para usar credenciais exclusivas da base de teste, configure `IGREJA_LOCAL_DB_USERNAME` e `IGREJA_LOCAL_DB_PASSWORD`. A porta MySQL é `3306` por padrão e pode ser ajustada via `IGREJA_LOCAL_DB_PORT`.
3. Configure `IGREJA_LOCAL_JWT_SECRET` com pelo menos 32 bytes aleatórios em Base64, usando uma chave distinta da produção. Opcionalmente configure `IGREJA_LOCAL_ADMIN_USERNAME`, `IGREJA_LOCAL_ADMIN_PASSWORD` e `IGREJA_LOCAL_ADMIN_EMAIL` para o superusuário do teste.
4. No diretório do backend, execute com Java 21 `mvn spring-boot:run "-Dspring-boot.run.profiles=first-login-local"`. No IntelliJ, use `--spring.profiles.active=first-login-local` nos argumentos do programa.
5. Inicie o frontend local com o proxy da API apontando para `http://127.0.0.1:8081` e abra [o ambiente de teste](http://127.0.0.1:5173/).

O cadastro cria as solicitações de vínculo no estado pendente. O login emite sessão após validar a senha, sem iniciar desafio por e-mail ou SMS. É possível cadastrar contas de teste com contatos iguais. A confirmação não grava prova de posse de contato.

## Encerrar

Pare somente a execução do perfil na porta `8081`. Para voltar a exigir confirmação, encerre o perfil de teste e use a instância normal. Saia da conta de teste no navegador antes de fazer login no ambiente normal.
