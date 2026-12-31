# Docker da aplicação paroquial

Use Docker Engine com Docker Compose **v2.30 ou mais recente**, para ler o arquivo privativo do MySQL em formato `raw`. Execute o Compose no repositório do backend. Por padrão, o contexto do frontend é `../front` e deve conter o seu Dockerfile.

| Serviço Compose | Acesso |
| --- | --- |
| `db` | MySQL 8.4.13, `db:3306` na rede Compose |
| `backend` | Spring Boot com Java 21, `backend:8080` na rede Compose |
| `frontend` | Nginx, `frontend:8080`, publicado em `127.0.0.1:4173` |

O Nginx encaminha `/api` ao backend. O Cloudflare Tunnel continua no host e aponta para `http://127.0.0.1:4173`. O desenvolvimento nativo continua em `5173/8081` com H2.

## Configuração privada no host Linux

Prepare os dois arquivos fora dos repositórios. Mantenha as credenciais no host, com acesso restrito.

1. **Backend**. Use o arquivo de propriedades Spring existente, incluindo `IGREJA_DB_USERNAME`, `IGREJA_DB_PASSWORD`, JWT, bootstrap e canais de entrega conforme usados no ambiente. O Compose monta o arquivo em `/app/.env` como somente leitura. O Spring mantém o próprio parsing, incluindo referências entre propriedades. O endereço JDBC do contêiner será `jdbc:mysql://db:3306/igreja`.
2. **MySQL**. Use outro arquivo com apenas a configuração da imagem, como `MYSQL_DATABASE=igreja`, `MYSQL_USER`, `MYSQL_PASSWORD` e, para volumes novos, `MYSQL_ROOT_PASSWORD`. No formato `raw`, escreva valores literais sem adicionar aspas ou usar referências. Para o volume existente, configure o mesmo usuário e senha da aplicação. Variáveis de inicialização da imagem não redefinem senhas nem permissões em um volume já inicializado. O usuário precisa conseguir consultar a base pela rede e executar as migrações pendentes. O healthcheck testa uma consulta autenticada no schema `igreja`. [Imagem oficial do MySQL](https://hub.docker.com/_/mysql)

O backend roda com UID e GID primários `10001` e recebe o GID suplementar do arquivo. Use modo `0640` e um grupo que possa ler o arquivo. O arquivo do MySQL pode ter modo `0600`; só o operador do Compose precisa lê-lo.

```sh
export COMPOSE_DISABLE_ENV_FILE=1
export BACKEND_ENV_FILE=/caminho/privado/backend.env
export MYSQL_ENV_FILE=/caminho/privado/mysql.env
export BACKEND_ENV_GID="$(stat -c '%g' "$BACKEND_ENV_FILE")"
docker compose -f compose.yaml config --quiet
```

Mantenha `COMPOSE_DISABLE_ENV_FILE=1` no shell que executa o Compose. Isso impede que o Compose carregue automaticamente um `.env` do diretório de trabalho. O arquivo montado continua sendo lido pelo Spring.

`FRONTEND_BUILD_CONTEXT`, `FRONTEND_HOST_PORT` e `MYSQL_VOLUME_NAME` permitem escolher contexto, porta local e volume. Seus padrões são, respectivamente, `../front`, `4173` e `igreja-mysql-data`. `BACKEND_IMAGE` e `FRONTEND_IMAGE` permitem usar tags próprias, por exemplo uma por release. Use `config --quiet` em verificações com arquivos privados, pois a configuração renderizada pode mostrar valores de ambiente. [Referência do Docker Compose](https://docs.docker.com/reference/compose-file/services/)

O backend inicia com heap de 128 MiB, limite de heap de 384 MiB e limite de contêiner de 640 MiB. Para a t3.small, acompanhe `docker stats` durante a subida e as migrações. Considere a memória do MySQL, do host e do túnel além da JVM. `BACKEND_MEMORY_LIMIT` permite ajustar o limite do contêiner se a medição justificar.

## Preparar a troca preservando o volume existente

1. Confirme a instalação, a porta e o volume. Registre as versões dos dois aplicativos e do MySQL. Confira quais unidades antigas mantêm os serviços ativos e se o contêiner antigo do banco é `igreja-mysql`. Valide imagem e volume sem listar o ambiente do contêiner.

   ```sh
   docker volume inspect igreja-mysql-data --format '{{.Name}}'
   docker inspect igreja-mysql --format '{{.Config.Image}} {{range .Mounts}}{{.Name}}:{{.Destination}} {{end}}'
   docker compose -f compose.yaml build
   ```

2. Em janela autorizada, pare as unidades antigas do frontend e do backend usando os nomes confirmados no host. Pare o MySQL anterior de forma ordenada com `docker stop --time 120 igreja-mysql`. Confira `docker ps --filter volume=igreja-mysql-data` e confirme que o volume ficou sem escritor. Preserve o contêiner anterior desligado até concluir a validação.
3. Faça um backup frio antes de subir o Compose. O exemplo usa o volume original como somente leitura. Guarde o arquivo e sua soma de verificação em local restrito.

   ```sh
   umask 077
   docker run --rm --mount type=volume,source=igreja-mysql-data,target=/data,readonly \
     alpine:3.22 tar -C /data -czf - . > igreja-mysql-pre-compose.tar.gz
   tar -tzf igreja-mysql-pre-compose.tar.gz >/dev/null
   sha256sum igreja-mysql-pre-compose.tar.gz
   ```

4. Suba o Compose e confira os três serviços e a resposta do frontend e do proxy. A dependência por saúde aguarda a consulta do MySQL e o backend após o Flyway. O serviço `db` usa nome gerado pelo Compose.

   ```sh
   docker compose -f compose.yaml up -d --no-build --wait --wait-timeout 240
   docker compose -f compose.yaml ps
   curl -fsS -o /dev/null http://127.0.0.1:4173/
   curl -fsS -o /dev/null http://127.0.0.1:4173/api/auth/registration/organizations
   ```

5. Em caso de falha, inspecione os logs no host com acesso restrito e pare a pilha com `docker compose -f compose.yaml down`, preservando o volume externo. Se o Flyway tiver executado migrações incompatíveis com a versão anterior, restaure o backup em outro volume e aponte a versão anterior para essa cópia. Preserve o volume migrado para análise. Em particular, o JAR V8 pode falhar lendo cargos convertidos em `LEADER` pela V9. Só reative unidades antigas depois de confirmar que o Compose está parado e que a versão anterior usará um schema compatível. [Volumes externos no Docker Compose](https://docs.docker.com/reference/compose-file/volumes/)

## Teste isolado

Use arquivos exclusivos com credenciais fictícias, outro projeto Compose, outro volume e uma porta livre. Configure a mesma conta nas duas configurações. O JWT de teste precisa de pelo menos 32 bytes aleatórios em Base64. Crie o volume antes do `up`, pois ele é externo.

```sh
export MYSQL_VOLUME_NAME=igreja-mysql-smoke
export FRONTEND_HOST_PORT=14173
export BACKEND_IMAGE=igreja/backend:smoke
export FRONTEND_IMAGE=igreja/frontend:smoke
docker volume create "$MYSQL_VOLUME_NAME"
docker compose -p igreja-smoke -f compose.yaml config --quiet
docker compose -p igreja-smoke -f compose.yaml up -d --build --wait --wait-timeout 240
curl -fsS -o /dev/null http://127.0.0.1:14173/
curl -fsS -o /dev/null http://127.0.0.1:14173/api/auth/registration/organizations
docker compose -p igreja-smoke -f compose.yaml down
# Depois de conferir o nome e o uso do volume descartável:
docker volume rm igreja-mysql-smoke
```
