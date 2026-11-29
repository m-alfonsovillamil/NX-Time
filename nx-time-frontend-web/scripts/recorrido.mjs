// Recorre todas las rutas de la web con los cuatro roles de la demo: peticiones
// a la API por página (y repetidas), errores de consola, desbordes y capturas.
//
// Uso (desde nx-time-frontend-web, con el backend y `npm run dev` levantados):
//   node scripts/recorrido.mjs http://localhost:5173 <carpeta> [capturas]
//
// Deja <carpeta>/informe.json. Con «capturas», además, una imagen por ruta en
// escritorio, móvil y oscuro, de ADMIN y EMPLEADO. Se acota con las variables
// RUTAS="equipo plantilla" y ROLES="GESTOR RRHH". El informe marca también lo
// que se sale del viewport aunque la página no haga scroll.
//
// Una base desechable con la demo recién sembrada: nunca contra producción.
import { chromium } from '@playwright/test';
import { mkdirSync, writeFileSync } from 'node:fs';

const [, , BASE, SALIDA, CAPTURAS] = process.argv;
if (!BASE || !SALIDA) {
  console.error('Uso: node scripts/recorrido.mjs <url> <carpeta> [capturas]');
  process.exit(1);
}
mkdirSync(SALIDA, { recursive: true });

const RUTAS = ('fichar historial ausencias calendario avisos perfil ajustes cuadrante incidencias firmas horas-extra '
  + 'correcciones/pendientes ofertas mis-candidaturas denuncias gestion equipo ausencias-equipo/pendientes '
  + 'ausencias-equipo/resueltas empresa plantilla departamentos proyectos calendario-laboral informes borrados '
  + 'gestion-ofertas canal-denuncias integridad cuadrantes analitica visado-firmas ajustes-empresa accesos-a-datos '
  + 'tarjetas-kiosco plataforma').split(' ').filter((r) => !process.env.RUTAS || process.env.RUTAS.split(' ').includes(r));

const ROLES = [
  ['EMPLEADO', 'javier.lopez@techcorp.demo'],
  ['GESTOR', 'marta.sanchez@techcorp.demo'],
  ['RRHH', 'elena.rios@techcorp.demo'],
  ['ADMIN', 'raul.ortega@techcorp.demo'],
];

const VISTAS = CAPTURAS === 'capturas'
  ? [['escritorio', { width: 1280, height: 800 }, 'light'], ['movil', { width: 390, height: 844 }, 'light'],
     ['oscuro', { width: 1280, height: 800 }, 'dark']]
  : [['escritorio', { width: 1280, height: 800 }, 'light']];

const pedidos = process.env.ROLES?.split(' ')
  ?? (CAPTURAS === 'capturas' ? ['ADMIN', 'EMPLEADO'] : ROLES.map(([rol]) => rol));

const navegador = await chromium.launch();
const informe = [];

for (const [rol, correo] of ROLES) {
  for (const [vista, viewport, esquema] of VISTAS) {
    if (!pedidos.includes(rol)) continue;
    const contexto = await navegador.newContext({ viewport, colorScheme: esquema, locale: 'es-ES' });
    const pagina = await contexto.newPage();
    let peticiones = [];
    let errores = [];
    pagina.on('request', (r) => {
      const u = new URL(r.url());
      if (u.pathname.startsWith('/api/') || u.pathname.startsWith('/auth/')) {
        peticiones.push(`${r.method()} ${u.pathname}${u.search}`);
      }
    });
    pagina.on('console', (m) => { if (m.type() === 'error') errores.push(m.text().slice(0, 200)); });
    pagina.on('pageerror', (e) => errores.push('pageerror: ' + String(e).slice(0, 200)));

    await pagina.goto(BASE, { waitUntil: 'networkidle' });
    await pagina.getByLabel('Correo electrónico').fill(correo);
    await pagina.getByLabel('Contraseña').fill('demo1234');
    await pagina.getByRole('button', { name: 'Entrar' }).click();
    await pagina.waitForURL((u) => u.pathname !== '/', { timeout: 15000 }).catch(() => {});
    await pagina.waitForLoadState('networkidle');
    await pagina.waitForTimeout(1500);
    // Los avisos de privacidad y de condiciones, vistos, para que no tapen media pantalla.
    for (const boton of ['Entendido', 'Los acepto']) {
      const b = pagina.getByRole('button', { name: boton });
      if (await b.count()) { await b.first().click().catch(() => {}); await pagina.waitForTimeout(800); }
    }
    const alEntrar = { rol, vista, ruta: '(entrar)', url: pagina.url(), peticiones, errores };
    informe.push(alEntrar);

    for (const ruta of RUTAS) {
      peticiones = [];
      errores = [];
      await pagina.evaluate((r) => {
        window.history.pushState({}, '', '/' + r);
        window.dispatchEvent(new PopStateEvent('popstate'));
      }, ruta);
      await pagina.waitForLoadState('networkidle').catch(() => {});
      await pagina.waitForTimeout(1200);
      const titulo = await pagina.locator('h1').first().textContent({ timeout: 2000 }).catch(() => null);
      const noEncontrado = await pagina.getByText(/no (existe|encontrad)|sin permiso|no tienes acceso/i).count();
      const desborde = await pagina.evaluate(() => {
        const ancho = document.documentElement.clientWidth;
        const fuera = [...document.querySelectorAll('body *')]
          .filter((e) => { const r = e.getBoundingClientRect(); return r.width > 0 && r.right > ancho + 1; })
          .slice(0, 3)
          .map((e) => `${e.tagName.toLowerCase()}.${String(e.className).split(' ')[0]} (${Math.round(e.getBoundingClientRect().right)}px)`);
        return { scroll: document.documentElement.scrollWidth > ancho + 1, fuera };
      });
      const repetidas = Object.entries(peticiones.reduce((a, p) => ({ ...a, [p]: (a[p] ?? 0) + 1 }), {}))
        .filter(([, n]) => n > 1).map(([p, n]) => `${n}× ${p}`);
      informe.push({ rol, vista, ruta, titulo, noEncontrado, desborde, peticiones, repetidas, errores });
      if (CAPTURAS === 'capturas') {
        await pagina.screenshot({ path: `${SALIDA}/${rol}-${vista}-${ruta.replace('/', '_')}.png`, fullPage: true })
          .catch(() => {});
      }
    }
    await contexto.close();
  }
}
await navegador.close();
writeFileSync(`${SALIDA}/informe.json`, JSON.stringify(informe, null, 1));
console.log(`Hecho: ${informe.length} visitas.`);
