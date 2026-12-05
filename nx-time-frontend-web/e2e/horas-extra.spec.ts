/**
 * Decidir las horas extra, contra el backend de verdad pero **sin decidir
 * nada**: la demo trae avisos abiertos y aceptarlos aquí cambiaría lo que ven
 * las siguientes ejecuciones. Lo único simulado es la respuesta a la decisión,
 * que se cambia por el 409 que da el backend cuando otra persona ya la tomó.
 *
 * Lo que se vio el 4/12/2026 y esto vigila: quien revisa entraba en sus propios
 * excesos (casi siempre vacíos) con el menú diciendo que había trabajo, y un
 * fallo al confirmar se pintaba detrás del diálogo, así que el botón parecía no
 * hacer nada.
 */

import { expect, test } from '@playwright/test';

import { entrar, irASeccion } from './ayudas';

const YA_REVISADO = 'Ese aviso ya está revisado.';

test('quien revisa entra en lo pendiente y ve por qué falla una decisión', async ({ page }) => {
  await entrar(page, 'marta.sanchez@techcorp.demo');
  await irASeccion(page, 'Horas extra');

  // Sin tocar nada: la pestaña abierta es la del trabajo que espera.
  await expect(page.getByRole('tab', { name: 'Pendientes de revisar' })).toHaveAttribute('aria-selected', 'true');
  const pendientes = page.getByRole('list', { name: 'Pendientes de revisar' });
  await expect(pendientes.getByRole('button', { name: 'Se pagan' }).first()).toBeVisible();

  // Lo pendiente no lleva mezclado lo ya decidido.
  await expect(pendientes.getByText('Sin revisar').first()).toBeVisible();
  await expect(pendientes.getByText('No computa', { exact: true })).toHaveCount(0);

  await page.route('**/api/v1/horas-extra/*', (ruta) =>
    ruta.request().method() === 'PATCH'
      ? ruta.fulfill({
          status: 409,
          contentType: 'application/problem+json',
          json: { status: 409, title: 'Conflict', detail: YA_REVISADO },
        })
      : ruta.continue(),
  );

  await pendientes.getByRole('button', { name: 'Se pagan' }).first().click();
  const confirmar = page.getByRole('dialog', { name: '¿Se pagan estas horas?' });
  await confirmar.getByRole('button', { name: 'Se pagan' }).click();

  // El motivo, dentro del diálogo: fuera quedaría tapado.
  await expect(confirmar.getByText(YA_REVISADO)).toBeVisible();

  // Y al cerrar se olvida: no reaparece en el diálogo siguiente.
  await confirmar.getByRole('button', { name: 'Cancelar' }).click();
  await expect(confirmar).toBeHidden();
  await pendientes.getByRole('button', { name: 'No computan' }).first().click();
  const archivar = page.getByRole('dialog', { name: 'No computan como horas extra' });
  await expect(archivar).toBeVisible();
  await expect(page.getByText(YA_REVISADO)).toHaveCount(0);
});

test('quien no revisa solo ve sus propios excesos', async ({ page }) => {
  // Ana y no Javier: el backend admite diez entradas por minuto y por cuenta
  // (LimitadorDeIntentosPorCuenta, también en pruebas), y Javier ya entra en
  // casi todas las specs. Con una entrada más aquí, `justificante.spec.ts` se
  // quedaba a ratos en «Demasiados intentos con esta cuenta».
  await entrar(page, 'ana.fernandez@techcorp.demo');
  await irASeccion(page, 'Horas extra');

  await expect(page.getByRole('heading', { name: 'Horas extra' })).toBeVisible();
  await expect(page.getByRole('tab', { name: 'Pendientes de revisar' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Se pagan' })).toHaveCount(0);
});
