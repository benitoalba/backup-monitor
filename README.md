# backup-monitor

[![CI](https://github.com/benitoalba/backup-monitor/actions/workflows/ci.yml/badge.svg)](https://github.com/benitoalba/backup-monitor/actions/workflows/ci.yml)

A small service that watches server backups. Each server reports the result of its backup, and
an email warns when a good one is missing or much smaller than usual.

A script that fails can send an error, but a script that never ran says nothing. That is why this
service looks for the reports that did **not** arrive.

This is a personal project. All the servers and data in it are invented.

*[Versión en español más abajo](#espanol)*

![Grafana dashboard with six backup jobs: one without a good backup for three days and one much smaller than usual](docs/grafana-dashboard.png)

## How it works

```mermaid
flowchart LR
    linux["Linux server<br/>backup.sh"] -->|"HTTP + token"| app
    windows["Windows server<br/>backup.ps1"] -->|"HTTP + token"| app
    app["backup-monitor<br/>Java 25"] --> db[("PostgreSQL")]
    prometheus["Prometheus<br/>alert rules"] -->|"reads /metrics"| app
    prometheus --> alertmanager["Alertmanager"] -->|"email"| mailpit["Mailpit<br/>test inbox"]
    grafana["Grafana"] --> prometheus
    grafana -->|"read-only user"| db
    app -->|"log file"| filebeat["Filebeat"] --> elasticsearch["Elasticsearch"]
    jenkins["Jenkins"] -->|"builds, tests, deploys"| app
```

| Folder or file | Contents |
|---|---|
| `src/` | The Java service and its tests |
| `pom.xml`, `build.gradle.kts`, `build.xml` + `ivy.xml` | The same code built with Maven, Gradle and Ant |
| `clients/` | The Bash and PowerShell scripts that make a backup and report it |
| `ansible/` | Prepares Linux servers to send their backups, and three servers to test it |
| `Jenkinsfile`, `jenkins/` | The pipeline, and Jenkins itself configured as code |
| `prometheus/` | Alert rules and their tests |
| `alertmanager/` | Who gets an email, and how often |
| `grafana/` | Data sources and dashboard, loaded from files |
| `elasticsearch/` | Filebeat settings and saved searches |
| `compose.yaml` | The whole stack |
| `scripts/` | Smoke test, comparison of the three builds and other checks |

## Running it

You need Git and Docker, and nothing else: Java and the build tools run in containers. Clone the
repository (Jenkins reads its Git history, so a ZIP is not enough), create the settings file and
change the passwords in it:

```
git clone https://github.com/benitoalba/backup-monitor.git
cd backup-monitor
cp .env.example .env
```

One command starts everything:

```
docker compose up -d --build --wait
```

| Service | Address | User |
|---|---|---|
| backup-monitor | http://localhost:8080/metrics | |
| Jenkins | http://localhost:8081 | `admin`, `JENKINS_ADMIN_PASSWORD` |
| Prometheus | http://localhost:9090/alerts | |
| Alertmanager | http://localhost:9093 | |
| Mailpit, the test inbox | http://localhost:8025 | |
| Grafana | http://localhost:3000 | `admin`, `GRAFANA_ADMIN_PASSWORD` |
| Elasticsearch | http://localhost:9200 | `elastic`, `ELASTIC_PASSWORD` |

The stack uses about 3 GB of memory, and about 6 GB while the pipeline runs with Oracle.
On Linux, set `DOCKER_GID` in `.env` too, as explained there. `docker compose down` stops
everything, and `docker compose down -v` also deletes the data.

### Seeing an alert

This loads two weeks of invented backups for five servers:

```
docker compose exec db psql -U backup_monitor -d backup_monitor -f /demo/sample-history.sql
```

After about a minute and a half, two alerts fire: `mail-01` has had no good backup for three days, and the last
backup of `files-01` is almost empty. Half a minute later, one email about each arrives in the test inbox,
http://localhost:8025:

![Email with the alert about the missing backup of mail-01](docs/alert-email.png)

### Reporting a backup

```bash
export BACKUP_TOKEN=...   # the one in .env
clients/bash/backup.sh clients/sample-data backups
```

```powershell
$env:BACKUP_TOKEN = '...'
clients\powershell\backup.ps1 -Source clients\sample-data -Destination backups
```

Both scripts send this to `POST /api/backups`, with the token in the `Authorization: Bearer` header:

```json
{
  "server": "web-01",
  "job": "files",
  "status": "success",
  "sizeBytes": 862640000,
  "durationSeconds": 19,
  "checksum": "SHA-256 of the file"
}
```

## Preparing Linux servers with Ansible

The script has to be installed and scheduled on every server. The playbook in [`ansible/`](ansible) does
it on all of them at once. On each server it:

1. installs `backup.sh` and the packages that it needs;
2. creates a system user for the backups, which can't sign in;
3. stores the address of the service and the token in a file that only that user and root can read;
4. schedules a daily backup with a systemd timer;
5. makes the first backup. backup-monitor can't miss a server that it doesn't know, and a wrong address or
   token is seen now and not at night.

To try it you need Docker 28 or newer and the `.env` file. Three containers act as servers (Debian 13, Ubuntu 26.04 and
AlmaLinux 10, with systemd and SSH). A fourth one has Ansible, so it isn't installed on your computer.
They use their own copy of the service, so the main stack doesn't need to be running:

```
docker compose --env-file .env -f ansible/test/compose.yaml up -d --build --wait
docker compose --env-file .env -f ansible/test/compose.yaml exec control ansible-playbook playbook.yml
```

Run the second command again: every server says `changed=0`, because everything is already as it should be.

`scripts/check-ansible.sh` tests it from zero in about a minute. It checks that the second run changes nothing, that the
backup of each server is in the database with the same SHA-256 as its file, that other users can't
read the token, and that the timer starts backups by itself. GitHub Actions runs it on every push,
after `ansible-lint`.

To use other servers, change [`hosts.yml`](ansible/inventory/hosts.yml) and
[`backup_clients.yml`](ansible/inventory/group_vars/backup_clients.yml). All the settings are in
[`defaults/main.yml`](ansible/roles/backup_client/defaults/main.yml).

Its limits:

- It has only been tested in containers. They share the kernel of the computer, so SELinux and firewalls are not tested.
- The backup runs without root, so it can only save folders that its user can read.
- The copies stay on the same server, and nothing deletes the old ones.
- The token comes from an environment variable. A team should keep it encrypted, for example with Ansible Vault.
- Windows servers still have to be prepared by hand.

## The Jenkins pipeline

![Jenkins pipeline with all its stages green](docs/jenkins-pipeline.png)

Jenkins starts with its user, credentials and job already created from
[`jenkins/jenkins.yaml`](jenkins/jenkins.yaml). To run the job, press "Build Now" or use
`scripts/run-pipeline.sh`. It builds what is committed on the `main` branch of your folder:

1. **Test databases:** starts a temporary PostgreSQL and a temporary Oracle Database Free.
2. **Build and test:** Maven, Gradle and Ant at the same time, each with its own PostgreSQL
   database. Each one runs 48 unit tests and 13 integration tests.
3. **Oracle:** the same 13 integration tests, now against Oracle.
4. **Compare builds:** checks that the three tools produced the same classes with the same libraries.
5. **Alert rules:** `promtool` tests the alerts with simulated time, and `amtool` checks the settings of the
   emails.
6. **Docker image, Deploy, Smoke test:** builds the image, replaces the running service and
   makes a real backup against it.

If a stage fails, the next ones don't run, so broken code is not deployed.

This Jenkins can control Docker on the computer where it runs, so it must not be open to the
internet. The public proof is [GitHub Actions](.github/workflows/ci.yml): on every push it starts
the whole stack on a clean machine, runs this Jenkins job and fails if it isn't green. Then it checks that a
missing backup really ends in an email and that the logs reach Elasticsearch.

## Maven, Gradle and Ant

| | Maven | Gradle | Ant |
|---|---|---|---|
| File | `pom.xml` (XML) | `build.gradle.kts` (Kotlin) | `build.xml` (XML) |
| What you write | *What* the project is. The steps are already defined | What it is, plus code where you need it | *How* to do each step |
| Order of the work | A fixed list of phases: `compile`, `test`, `package`, `verify`... | A graph of tasks | Targets joined with `depends` |
| Folders | A convention: `src/main/java`, `src/test/java`, `target` | The same convention, with `build` | None. You name each one |
| Libraries | Included | Included | Not included. Here, Ivy downloads them |
| If nothing changed | Runs the tests again | Skips every task whose inputs are the same, tests included | Runs the tests again |
| Version of the tool | The one installed | The project's `gradlew` downloads the right one | The one installed |
| Unit tests | `mvn package` | `./gradlew build` | `ant package` |
| All the tests | `mvn verify` | `./gradlew build integrationTest` | `ant verify` |

Maven is the most predictable, because all its projects look alike. Gradle is more flexible and
usually faster in large projects, but its build is a program that somebody has to understand. Ant is
mostly found in older projects: it is easy to follow, but everything has to be written by hand.

A real project would use only one. The integration tests need a PostgreSQL in `TEST_DB_URL`,
`TEST_DB_USER` and `TEST_DB_PASSWORD`; the pipeline prepares it.

## Alerts

| Alert | When | Why |
|---|---|---|
| `BackupMissing` | No good backup for 24 hours, plus 30 minutes of margin | A daily backup doesn't end at the same minute every day |
| `BackupTooSmall` | The last one is less than half of the usual size | It "worked", but there is probably almost nothing in it |
| `BackupMonitorDown` | The service hasn't answered for 2 minutes | With the monitor down, silence would look like good news |

The usual size is the **median** of up to 10 earlier backups. One huge backup changes an average a
lot and a median very little.

Prometheus decides what is a problem, and [Alertmanager](alertmanager/alertmanager.yml) decides who hears about it and when:

- **One email for each kind of alert**, with all its servers. A network failure that stops 50 backups is one email.
- **A reminder every 24 hours** while the problem is still there, and another email when it is solved.
- **If the monitor itself is down, only that alert is sent.** Its metrics disappear, and without this rule
  a missing backup would be reported as solved.

The emails stay in Mailpit, an inbox for tests, so nothing leaves the computer.

## Searching the logs

The service writes each log message as a line of JSON, and Filebeat sends the lines to
Elasticsearch. The metrics say *that* something is wrong; the logs help to find out *why*. For
example, a server with a wrong token looks like a missing backup in Prometheus, and the reason is in
the logs.

`scripts/search-logs.sh` runs the saved searches of [`elasticsearch/queries`](elasticsearch/queries):

| Search | What it shows | Language |
|---|---|---|
| `failed-backups` | Backups that reported a failure in the last 7 days | Query DSL |
| `rejected-reports` | Reports that were not accepted, with the reason and the address | Query DSL |
| `reports-by-server` | Reports, results and total size of each server | Query DSL, aggregations |
| `slowest-backups` | The 10 good backups that took the longest | ES\|QL |
| `problems-per-hour` | Warnings and errors, grouped by hour | ES\|QL |

## PostgreSQL and Oracle

The service uses PostgreSQL. The integration tests also run on Oracle Database Free, to check that
the SQL works on both. Only the creation of the table is different: Oracle uses `NUMBER(19)` and
`VARCHAR2` where PostgreSQL uses `BIGINT` and `VARCHAR`. The main query, with a window function and a median,
is the same file. Oracle's image and driver have [their own licence](https://www.oracle.com/downloads/licenses/oracle-free-license.html),
and the driver is not part of the deployed service.

## Design decisions

- **The metrics come from the database at every read**, so they are right after a restart. If the
  database is down, `/metrics` fails and `BackupMonitorDown` fires. Showing old numbers would hide
  the problem.
- **Few libraries:** the web server is the one in the JDK. The rest are the PostgreSQL driver, Gson
  for JSON and the official Prometheus client.
- **The token never appears in a command line**, where other users of the server could see it.
- **Retiring a server** is done with `scripts/remove-server.sh`, not over HTTP. With an HTTP
  endpoint, a token stolen from one server could hide the backups of all the others.
- **Ports only listen on 127.0.0.1**, Grafana uses a database user that can only read, and the service
  runs without root on a read-only file system, except for the folder of its logs.

## Limits

- The emails only reach a test inbox. Real ones need a mail server and its password.
- If Prometheus stops, nobody is warned, and Alertmanager reports the open alerts as solved. Something outside this
  computer has to watch it.
- A server that has never reported is unknown, so it can't be missing.
- All the servers share one token. One for each would make it possible to revoke only one.
- The service speaks plain HTTP. Outside one computer it needs HTTPS in front of it.
- Jenkins runs the builds itself. A shared one should use separate agents.
- Filebeat signs in to Elasticsearch as its administrator, and old logs are never deleted. A real system
  needs a user with fewer permissions and a limit on how long the logs are kept.
- A good report says that the file was created, not that it can be restored. Only a restore test
  proves that.

---

<a id="espanol"></a>

# backup-monitor (Español)

Un servicio pequeño que vigila las copias de seguridad de los servidores. Cada servidor informa del
resultado de su copia, y un correo avisa cuando falta una copia buena o cuando pesa mucho menos de lo
habitual.

Un script que falla puede enviar un error, pero uno que no se ha ejecutado no dice nada. Por eso este
servicio busca los informes que **no** han llegado.

Es un proyecto personal. Todos los servidores y datos son inventados.

## Cómo funciona

```mermaid
flowchart LR
    linux["Servidor Linux<br/>backup.sh"] -->|"HTTP + token"| app
    windows["Servidor Windows<br/>backup.ps1"] -->|"HTTP + token"| app
    app["backup-monitor<br/>Java 25"] --> db[("PostgreSQL")]
    prometheus["Prometheus<br/>reglas de alerta"] -->|"lee /metrics"| app
    prometheus --> alertmanager["Alertmanager"] -->|"correo"| mailpit["Mailpit<br/>buzón de pruebas"]
    grafana["Grafana"] --> prometheus
    grafana -->|"usuario de solo lectura"| db
    app -->|"archivo de log"| filebeat["Filebeat"] --> elasticsearch["Elasticsearch"]
    jenkins["Jenkins"] -->|"compila, prueba, despliega"| app
```

| Carpeta o archivo | Contenido |
|---|---|
| `src/` | El servicio en Java y sus tests |
| `pom.xml`, `build.gradle.kts`, `build.xml` + `ivy.xml` | El mismo código compilado con Maven, Gradle y Ant |
| `clients/` | Los scripts de Bash y PowerShell que hacen una copia e informan |
| `ansible/` | Prepara servidores Linux para que envíen sus copias, y tres servidores para probarlo |
| `Jenkinsfile`, `jenkins/` | El pipeline, y el propio Jenkins configurado como código |
| `prometheus/` | Reglas de alerta y sus tests |
| `alertmanager/` | Quién recibe un correo, y cada cuánto |
| `grafana/` | Orígenes de datos y panel, cargados desde archivos |
| `elasticsearch/` | Configuración de Filebeat y búsquedas guardadas |
| `compose.yaml` | Todo el entorno |
| `scripts/` | Prueba de humo, comparación de las tres compilaciones y otras comprobaciones |

## Cómo ejecutarlo

Solo hacen falta Git y Docker: Java y las herramientas de compilación funcionan en contenedores. Clona
el repositorio (Jenkins lee su historial de Git, así que un ZIP no sirve), crea el archivo de
configuración y cambia sus contraseñas:

```
git clone https://github.com/benitoalba/backup-monitor.git
cd backup-monitor
cp .env.example .env
```

Un solo comando lo arranca todo:

```
docker compose up -d --build --wait
```

| Servicio | Dirección | Usuario |
|---|---|---|
| backup-monitor | http://localhost:8080/metrics | |
| Jenkins | http://localhost:8081 | `admin`, `JENKINS_ADMIN_PASSWORD` |
| Prometheus | http://localhost:9090/alerts | |
| Alertmanager | http://localhost:9093 | |
| Mailpit, el buzón de pruebas | http://localhost:8025 | |
| Grafana | http://localhost:3000 | `admin`, `GRAFANA_ADMIN_PASSWORD` |
| Elasticsearch | http://localhost:9200 | `elastic`, `ELASTIC_PASSWORD` |

El entorno usa unos 3 GB de memoria, y unos 6 GB mientras se ejecuta el pipeline con Oracle.
En Linux, rellena también `DOCKER_GID` en `.env`, como se explica allí. `docker compose down` lo para
todo, y `docker compose down -v` borra además los datos.

### Ver una alerta

Esto carga dos semanas de copias inventadas de cinco servidores:

```
docker compose exec db psql -U backup_monitor -d backup_monitor -f /demo/sample-history.sql
```

Al cabo de un minuto y medio saltan dos alertas: `mail-01` lleva tres días sin una copia buena, y la última
copia de `files-01` está casi vacía. Medio minuto después llega un correo sobre cada una al buzón de pruebas,
http://localhost:8025.

### Informar de una copia

```bash
export BACKUP_TOKEN=...   # el de .env
clients/bash/backup.sh clients/sample-data backups
```

```powershell
$env:BACKUP_TOKEN = '...'
clients\powershell\backup.ps1 -Source clients\sample-data -Destination backups
```

Los dos scripts envían esto a `POST /api/backups`, con el token en la cabecera `Authorization: Bearer`:

```json
{
  "server": "web-01",
  "job": "files",
  "status": "success",
  "sizeBytes": 862640000,
  "durationSeconds": 19,
  "checksum": "SHA-256 del archivo"
}
```

## Preparar servidores Linux con Ansible

El script hay que instalarlo y programarlo en cada servidor. El playbook de [`ansible/`](ansible) lo hace
en todos a la vez. En cada servidor:

1. instala `backup.sh` y los paquetes que necesita;
2. crea un usuario de sistema para las copias, que no puede iniciar sesión;
3. guarda la dirección del servicio y el token en un archivo que solo pueden leer ese usuario y root;
4. programa una copia diaria con un timer de systemd;
5. hace la primera copia. backup-monitor no puede echar en falta un servidor que no conoce, y así una dirección o un
   token equivocados se ven ahora y no de noche.

Para probarlo hacen falta Docker 28 o posterior y el archivo `.env`. Tres contenedores hacen de servidores (Debian 13,
Ubuntu 26.04 y AlmaLinux 10, con systemd y SSH). Un cuarto tiene Ansible, así que no se instala en tu ordenador.
Usan su propia copia del servicio, así que el entorno principal no tiene que estar en marcha:

```
docker compose --env-file .env -f ansible/test/compose.yaml up -d --build --wait
docker compose --env-file .env -f ansible/test/compose.yaml exec control ansible-playbook playbook.yml
```

Repite el segundo comando: todos los servidores dicen `changed=0`, porque ya está todo como debe estar.

`scripts/check-ansible.sh` lo prueba desde cero en un minuto, más o menos. Comprueba que la segunda ejecución no cambia
nada, que la copia de cada servidor está en la base de datos con el mismo SHA-256 que su archivo, que otros usuarios no
pueden leer el token y que el timer inicia copias por sí solo. GitHub Actions lo ejecuta en cada push,
después de `ansible-lint`.

Para usar otros servidores, cambia [`hosts.yml`](ansible/inventory/hosts.yml) y
[`backup_clients.yml`](ansible/inventory/group_vars/backup_clients.yml). Todos los ajustes están en
[`defaults/main.yml`](ansible/roles/backup_client/defaults/main.yml).

Sus límites:

- Solo se ha probado en contenedores. Comparten el kernel del ordenador, así que SELinux y los cortafuegos no están probados.
- La copia se hace sin root, así que solo puede guardar carpetas que su usuario pueda leer.
- Las copias se quedan en el mismo servidor, y nada borra las antiguas.
- El token viene de una variable de entorno. Un equipo debería guardarlo cifrado, por ejemplo con Ansible Vault.
- Los servidores Windows se siguen preparando a mano.

## El pipeline de Jenkins

Jenkins arranca con su usuario, sus credenciales y su tarea ya creados a partir de
[`jenkins/jenkins.yaml`](jenkins/jenkins.yaml). Para ejecutar la tarea, pulsa "Build Now" o usa
`scripts/run-pipeline.sh`. Compila lo que esté confirmado en la rama `main` de tu carpeta:

1. **Test databases:** arranca un PostgreSQL y un Oracle Database Free temporales.
2. **Build and test:** Maven, Gradle y Ant a la vez, cada uno con su base de datos PostgreSQL. Cada uno
   ejecuta 48 tests unitarios y 13 de integración.
3. **Oracle:** los mismos 13 tests de integración, ahora contra Oracle.
4. **Compare builds:** comprueba que las tres herramientas han producido las mismas clases con las mismas
   librerías.
5. **Alert rules:** `promtool` prueba las alertas con tiempo simulado, y `amtool` comprueba la configuración de
   los correos.
6. **Docker image, Deploy, Smoke test:** crea la imagen, sustituye el servicio en marcha y hace una copia
   real contra él.

Si una etapa falla, las siguientes no se ejecutan, así que el código roto no se despliega.

Este Jenkins puede controlar el Docker del ordenador donde funciona, así que no debe estar abierto a
internet. La prueba pública es [GitHub Actions](.github/workflows/ci.yml): en cada push arranca todo el entorno
en una máquina limpia, ejecuta esta tarea de Jenkins y falla si no termina en verde. Después comprueba
que una copia que falta acaba de verdad en un correo y que los logs llegan a Elasticsearch.

## Maven, Gradle y Ant

| | Maven | Gradle | Ant |
|---|---|---|---|
| Archivo | `pom.xml` (XML) | `build.gradle.kts` (Kotlin) | `build.xml` (XML) |
| Qué escribes | *Qué* es el proyecto. Los pasos ya están definidos | Qué es, y código donde haga falta | *Cómo* se hace cada paso |
| Orden del trabajo | Una lista fija de fases: `compile`, `test`, `package`, `verify`... | Un grafo de tareas | Objetivos unidos con `depends` |
| Carpetas | Una convención: `src/main/java`, `src/test/java`, `target` | La misma convención, con `build` | Ninguna. Las nombras tú |
| Librerías | Incluido | Incluido | No incluido. Aquí las descarga Ivy |
| Si nada ha cambiado | Vuelve a ejecutar los tests | Se salta las tareas cuyas entradas son iguales, tests incluidos | Vuelve a ejecutar los tests |
| Versión de la herramienta | La que esté instalada | `gradlew`, del proyecto, descarga la correcta | La que esté instalada |
| Tests unitarios | `mvn package` | `./gradlew build` | `ant package` |
| Todos los tests | `mvn verify` | `./gradlew build integrationTest` | `ant verify` |

Maven es el más previsible, porque todos sus proyectos se parecen. Gradle es más flexible y suele ser
más rápido en proyectos grandes, pero su compilación es un programa que alguien tiene que entender. Ant
aparece sobre todo en proyectos antiguos: es fácil de seguir, pero hay que escribirlo todo a mano.

Un proyecto real usaría solo uno. Los tests de integración necesitan un PostgreSQL en `TEST_DB_URL`,
`TEST_DB_USER` y `TEST_DB_PASSWORD`; el pipeline lo prepara.

## Alertas

| Alerta | Cuándo | Por qué |
|---|---|---|
| `BackupMissing` | Sin copia buena en 24 horas, más 30 minutos de margen | Una copia diaria no termina cada día en el mismo minuto |
| `BackupTooSmall` | La última pesa menos de la mitad de lo habitual | Ha "funcionado", pero seguramente no tiene casi nada dentro |
| `BackupMonitorDown` | El servicio lleva 2 minutos sin responder | Con el monitor parado, el silencio parecería una buena noticia |

El tamaño habitual es la **mediana** de hasta 10 copias anteriores. Una copia enorme cambia mucho una
media y muy poco una mediana.

Prometheus decide qué es un problema, y [Alertmanager](alertmanager/alertmanager.yml) decide a quién se avisa y cuándo:

- **Un correo por cada tipo de alerta**, con todos sus servidores. Un fallo de red que impide 50 copias es un solo correo.
- **Un recordatorio cada 24 horas** mientras el problema continúa, y otro correo cuando se resuelve.
- **Si lo que falla es el propio monitor, solo se envía esa alerta.** Sus métricas desaparecen, y sin esta regla
  una copia que falta aparecería como resuelta.

Los correos se quedan en Mailpit, un buzón para pruebas, así que nada sale del ordenador.

## Buscar en los logs

El servicio escribe cada mensaje de log como una línea de JSON, y Filebeat envía las líneas a
Elasticsearch. Las métricas dicen *que* algo va mal; los logs ayudan a saber *por qué*. Por ejemplo, un
servidor con un token equivocado parece una copia que falta en Prometheus, y el motivo está en los logs.

`scripts/search-logs.sh` ejecuta las búsquedas guardadas de [`elasticsearch/queries`](elasticsearch/queries):

| Búsqueda | Qué muestra | Lenguaje |
|---|---|---|
| `failed-backups` | Copias que han informado de un fallo en los últimos 7 días | Query DSL |
| `rejected-reports` | Informes que no se han aceptado, con el motivo y la dirección | Query DSL |
| `reports-by-server` | Informes, resultados y tamaño total de cada servidor | Query DSL, agregaciones |
| `slowest-backups` | Las 10 copias buenas que más han tardado | ES\|QL |
| `problems-per-hour` | Avisos y errores, agrupados por hora | ES\|QL |

## PostgreSQL y Oracle

El servicio usa PostgreSQL. Los tests de integración se ejecutan también en Oracle Database Free, para
comprobar que el SQL funciona en los dos. Solo cambia la creación de la tabla: Oracle usa `NUMBER(19)` y
`VARCHAR2` donde PostgreSQL usa `BIGINT` y `VARCHAR`. La consulta principal, con una función de ventana y una
mediana, es el mismo archivo. La imagen y el driver de Oracle tienen
[su propia licencia](https://www.oracle.com/downloads/licenses/oracle-free-license.html), y el driver no forma
parte del servicio desplegado.

## Decisiones de diseño

- **Las métricas salen de la base de datos en cada lectura**, así que son correctas después de un reinicio. Si
  la base de datos no responde, `/metrics` falla y salta `BackupMonitorDown`. Mostrar números antiguos
  escondería el problema.
- **Pocas librerías:** el servidor web es el del propio JDK. Las demás son el driver de PostgreSQL, Gson
  para JSON y el cliente oficial de Prometheus.
- **El token nunca aparece en una línea de comandos**, donde otros usuarios del servidor podrían verlo.
- **Un servidor se da de baja** con `scripts/remove-server.sh`, no por HTTP. Si se pudiera por HTTP, un token
  robado en un servidor permitiría esconder las copias de todos los demás.
- **Los puertos solo escuchan en 127.0.0.1**, Grafana usa un usuario de base de datos que solo puede leer, y
  el servicio funciona sin root y con el sistema de archivos en solo lectura, salvo la carpeta de sus logs.

## Límites

- Los correos solo llegan a un buzón de pruebas. Los de verdad necesitan un servidor de correo y su contraseña.
- Si se para Prometheus, nadie recibe un aviso, y Alertmanager da por resueltas las alertas abiertas. Tiene que
  vigilarlo algo que esté fuera de este ordenador.
- Un servidor que nunca ha informado es desconocido, así que no se puede echar en falta.
- Todos los servidores comparten un token. Con uno para cada uno se podría anular solo el afectado.
- El servicio usa HTTP sin cifrar. Fuera de un solo ordenador necesita HTTPS por delante.
- Jenkins ejecuta él mismo las compilaciones. Uno compartido debería usar agentes separados.
- Filebeat entra en Elasticsearch como administrador, y los logs antiguos no se borran nunca. Un sistema real
  necesita un usuario con menos permisos y un límite de tiempo para guardar los logs.
- Un informe bueno dice que el archivo se ha creado, no que se pueda restaurar. Eso solo lo demuestra una
  prueba de restauración.
