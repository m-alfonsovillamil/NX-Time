# Backend: lo que hay que saber antes de tocarlo

Spring Boot 4, Java 21, PostgreSQL, Flyway. Los comandos están en el `AGENTS.md`
de la raíz; las decisiones, en `docs/adr/`.

## Tests y cobertura

- Postgres real (`docker compose up -d postgres`) y JDK 21.
- JaCoCo exige un 60 % en `service`, `controller` y `audit`: sin tests no compila.
- Un `test --tests '*X*'` suelto no llega al umbral: añadir `-x jacocoTestCoverageVerification`. Y **pisa el informe de JaCoCo** con la cobertura de esa ejecución: para repasar cobertura, `check` completo y copiar antes `build/reports/jacoco/test/jacocoTestReport.xml` a otro sitio.
- El resultado se lee en `build/test-results/test/*.xml`: con `-q` y un filtro, la salida queda vacía también cuando falla.
- Un test de concurrencia puede pasar sin el cerrojo: comprobar que falla al quitarlo, a mano.
- Intermitente conocido: `login_conDemasiadosIntentos_devuelve429`.
- Un test que construye su propio `ObjectMapper` deja las propiedades de `ProblemDetail` dentro de `properties`; el de Spring las aplana.

## Contrato (OpenAPI)

- Si cambia un DTO: `actualizarOpenApi` (pasa la suite entera, ~10 min; si después se queda colgado con el fichero ya escrito, `./gradlew --stop`) y, en la web, `npm run api:types`.
- Revisar las líneas **borradas** de `docs/openapi.json`: dos tipos anidados con el mismo nombre se pisan en springdoc. Nombres únicos.
- Un conflicto en `openapi.json` se regenera, no se resuelve a mano.
- springdoc resuelve `${...}` dentro de `@OpenAPIDefinition`.

## Base de datos

- `VARCHAR`, nunca `CHAR(n)`: tumba el arranque con `validate`.
- En JPQL las entidades se llaman como su tabla.
- `open-in-view: false`: un LAZY leído fuera de la transacción falla.
- Con `show-sql`, `scripts/medir-consultas.mjs` cuenta las consultas de cada listado.

## Levantarlo y probarlo

- `scripts/dev/backend-desechable.sh <base> [puerto]`. Está listo cuando el log dice «Datos de demo listos».
- **No recompilar el jar con un backend corriendo desde él**: se rompe en marcha (`NoClassDefFoundError` de logback, peticiones colgadas). Pararlo antes.
- Usuarios de la demo, contraseña `demo1234`: `javier.lopez@` (EMPLEADO), `marta.sanchez@` (GESTOR), `elena.rios@` (RRHH) y `raul.ortega@` (ADMIN) `techcorp.demo`. `lucia.moreno@techcorp.demo` es la operadora y tiene segundo factor: `/auth/login` → `desafio` → `/auth/2fa` con `{desafio, codigo}` (secreto en `DemoDataSeeder.SECRETO_TOTP_DE_LUCIA`).
- La empresa `iberica.demo` tiene modalidad y ubicación, pero ni RRHH ni ADMIN: para el Excel de empresa, TechCorp.
- La demo tiene minutos exactos y ninguna jornada nocturna: los casos límite (segundos sueltos, cambio de hora, fin de mes) se fabrican con la API.
- Repaso en vivo: todos los GET de `docs/openapi.json` con los cuatro roles, y después los flujos que escriben. En un barrido con cuerpos de ejemplo, excluir `/borrados`: ejecuta un borrado irreversible.

## No son fallos

- El GESTOR gestiona toda la empresa; solo la analítica va por departamento.
- RRHH registra y ejecuta sola un borrado (ADR 016); quien tiene permiso se autoaprueba.
- `pendientesParaMi` filtra en Java: una sola definición de la regla.
- Las correcciones copian la ubicación (ADR 056). La analítica no usa la fecha de alta.
- Medio día de ausencia: cuenta 0,5 y **ese día se trabaja** (`NonWorkingDayService` no lo da como no laborable); por eso `diasHabiles` y el saldo son `double`.
- El arrastre de vacaciones se calcula al leer (ADR 060).
- Toda petición carga dos veces a quien la hace (ADR 034).
