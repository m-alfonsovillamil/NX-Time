# Web: lo que hay que saber antes de tocarla

React 19, TypeScript estricto, Vite y npm (no pnpm). La estructura, en su `README.md`.

## Código

- **No hay Prettier ni ESLint**: `npx prettier --write` reformatea el fichero entero. Si pasa, `git show HEAD:f > f` y volver a aplicar el cambio.
- `exactOptionalPropertyTypes`: las props opcionales se declaran con `| undefined`.
- Generados, no se editan a mano (`npm run verificar:generado` lo vigila): `schema.d.ts` (`npm run api:types`), `tokens.css` (`npm run tokens`, desde `Color.kt`) y lo que saca `npm run titular`. El icono: `npm run iconos`.
- El texto sobre un contenedor va SIEMPRE en `on-*-contenedor`. Las variables de jornada son `--nx-jornada-on-*`: con el nombre mal no hay error, pero cae el contraste.
- `Tabla` con `numerica: true` nunca parte el texto: ojo en el móvil.
- `fechaCorta` pinta «mar, 1 dic», sin año: un e2e que busca una fila por fecha tiene que formatearla igual.
- Cada authority nueva se refleja también aquí.
- El error de una mutación lanzada desde un `<Dialogo>` se pinta **dentro** del diálogo, que es modal y tapa la página; y al cerrar, `reset()`: si no, el error viejo reaparece en el siguiente. El botón de cancelar es `<CancelarDialogo />`, que llama al mismo `alCerrar` que Escape y la ×: un `onClick` propio se salta el `reset()`.

## Probar

- `npm run typecheck && npm test && npm run build`; `npm run e2e` con el backend levantado **sobre una base recién creada** (si se ha fichado a mano, recrearla). Playwright con `--reporter=line`.
- Un e2e no decide nada sobre la demo (cambiaría lo que ven los siguientes): para probar una decisión que falla, la respuesta se cambia con `page.route`, como en `e2e/horas-extra.spec.ts`.
- `paginaLista()` de `e2e/ayudas.ts` espera a la navegación. Un dato sembrado con la hora puede fallar solo de madrugada.
- **El «iphone» del CI (WebKit en Linux) pinta el texto más ancho** que en local, porque la fuente del cuerpo es `system-ui`: una tabla que aquí cabe allí se desplaza 5-6 px. Para reproducirlo: WebKit con `devices['iPhone 14']`, `bypassCSP: true` e inyectando `--nx-font-cuerpo: Verdana`.
- El e2e de móvil depende de la semana: un dato que no puede partirse (`white-space: nowrap`) solo se sale cuando es largo, por ejemplo la semana de un festivo en `/cuadrantes`. Si falla en el CI y no en local, medir con la fuente ancha antes de culpar a las dependencias.
- WebKit sobre http no maneja cookies `Secure`: la sesión no sobrevive a un `goto`. Navegar con `history.pushState`.
- **Diez entradas por minuto y por cuenta**, también en pruebas (`LimitadorDeIntentosPorCuenta`; lo que sube `application-dev.yml` es el tope por IP). Javier ya entra en casi todas las specs: un test nuevo entra con otra cuenta de la demo (Ana, Carlos), o alguna spec posterior se queda a ratos en «Demasiados intentos con esta cuenta».
- Intermitentes conocidos: el e2e de iPhone (más de 30 s) y `teclado.spec.ts` (apartados del menú).

## Mirar el diseño

- `node scripts/recorrido.mjs <url> <carpeta> [capturas]` recorre todas las rutas con los cuatro roles: peticiones repetidas, errores de consola, desbordes y capturas (escritorio, móvil y oscuro). Con `RUTAS="equipo plantilla"` y `ROLES="GESTOR"` se acota. Marca también lo que se sale del viewport aunque la página no haga scroll.
- `scripts/dev/mosaico.ps1` junta capturas reducidas en una imagen (con `-AltoMax` recorta las muy largas).
- Para probar una paleta sin tocar el repositorio: inyectar los `--nx-*` con `addStyleTag` de Playwright y capturar.
- `npm run capturas` rehace las del README. `npm run presupuesto` vigila el JS inicial.
