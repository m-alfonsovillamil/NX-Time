/**
 * Horas extra y correcciones.
 */

import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { reiniciarEstadoDeRed } from '../../api/cliente';
import { cerrarSesion } from '../../api/sesion';
import { revisiones } from '../../i18n/es/revisiones';
import { pintar, problema, sesionDe, simularApi } from '../../pruebas/api';
import { fechaCorta } from '../../util/fechas';
import { FilasDeCambio } from '../../componentes/Revision';
import { Correcciones, filasDe } from './Correcciones';
import { HorasExtra, periodoDe, textoDeCompensacion } from './HorasExtra';

const H = revisiones.horasExtra;
const C = revisiones.correcciones;

beforeEach(() => {
  reiniciarEstadoDeRed();
  cerrarSesion();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

const BOLSA = { anio: 2026, minutosTope: 4800, minutosConsumidos: 2880, minutosDisponibles: 1920, avisosAbiertos: 2, alLimite: false };

const AVISO = {
  id: 5,
  usuarioId: 2,
  usuario: 'Javier',
  tipo: 'DIARIA',
  fecha: '2026-09-21',
  fechaFin: null,
  minutosExtra: 95,
  minutosEsperados: 480,
  registroId: 40,
  estado: 'ABIERTO',
  justificacion: null,
  revisadoPor: null,
  fechaRevision: null,
};

describe('horas extra', () => {
  it('un aviso semanal dice la semana entera, no solo el lunes', () => {
    expect(periodoDe({ tipo: 'SEMANAL', fecha: '2026-09-14', fechaFin: '2026-09-20' })).toBe(
      H.periodoSemana(fechaCorta('2026-09-14'), fechaCorta('2026-09-20')),
    );
    expect(periodoDe({ tipo: 'DIARIA', fecha: '2026-09-21' })).toBe(H.periodoDia(fechaCorta('2026-09-21')));
  });

  /* El exceso y el listón siempre juntos: «1h 35m» a secas no se puede juzgar. */
  it('enseña la bolsa y cada exceso con su listón; en los míos no hay botones', async () => {
    simularApi({
      'GET /api/v1/horas-extra/bolsa': () => BOLSA,
      'GET /api/v1/horas-extra': () => [AVISO],
    });
    pintar(<HorasExtra />, { sesion: sesionDe('EMPLEADO') });

    // La cifra en grande y el listón al lado, siempre juntos.
    expect(await screen.findByText('+1h 35m')).toBeTruthy();
    expect(screen.getByText(H.sobre('8h 00m'))).toBeTruthy();
    expect(await screen.findByText(H.bolsaDetalle('32h 00m', 2))).toBeTruthy();
    expect(screen.getByRole('meter').getAttribute('aria-valuenow')).toBe('2880');
    expect(screen.queryByRole('button', { name: H.aceptar })).toBeNull();
    expect(screen.queryByRole('tab', { name: H.delEquipo })).toBeNull();
  });

  it('con la bolsa al límite, lo avisa', async () => {
    simularApi({
      'GET /api/v1/horas-extra/bolsa': () => ({ ...BOLSA, minutosConsumidos: 4700, minutosDisponibles: 100, alLimite: true }),
      'GET /api/v1/horas-extra': () => [],
    });
    pintar(<HorasExtra />, { sesion: sesionDe('EMPLEADO') });

    expect(await screen.findByText(H.alLimite)).toBeTruthy();
    expect(screen.getByText(H.vacio)).toBeTruthy();
  });

  /* El menú marca «Horas extra 18» y antes se entraba en los excesos propios, casi siempre vacíos. */
  it('quien revisa entra en lo pendiente, con lo ya decidido aparte, y en las suyas se le dice quién decide', async () => {
    simularApi({
      'GET /api/v1/horas-extra/bolsa': () => BOLSA,
      'GET /api/v1/horas-extra': () => [{ ...AVISO, id: 9, usuario: 'Ana' }],
      'GET /api/v1/horas-extra/equipo': () => [AVISO, { ...AVISO, id: 7, estado: 'ACEPTADO', revisadoPor: 'Marta' }],
    });
    pintar(<HorasExtra />, { sesion: sesionDe('GESTOR') });

    const pendientes = await screen.findByRole('list', { name: H.delEquipo });
    expect(screen.getByRole('tab', { name: H.delEquipo }).getAttribute('aria-selected')).toBe('true');
    expect(within(pendientes).getAllByRole('listitem')).toHaveLength(1);
    expect(within(pendientes).getByRole('button', { name: H.aceptar })).toBeTruthy();
    const decididas = screen.getByRole('list', { name: H.yaDecididas });
    expect(screen.getByRole('heading', { name: H.yaDecididas })).toBeTruthy();
    expect(within(decididas).queryByRole('button')).toBeNull();

    await userEvent.click(screen.getByRole('tab', { name: H.mias }));
    expect(await screen.findByText(H.lasPropias)).toBeTruthy();
    expect(within(screen.getByRole('list', { name: H.mias })).queryByRole('button')).toBeNull();
  });

  /* La página queda detrás del modal: un error pintado allí no se ve y el botón parece no hacer nada. */
  it('si falla al confirmar, el error sale dentro del diálogo y no vuelve a salir en el siguiente', async () => {
    simularApi({
      'GET /api/v1/horas-extra/bolsa': () => BOLSA,
      'GET /api/v1/horas-extra': () => [],
      'GET /api/v1/horas-extra/equipo': () => [AVISO, { ...AVISO, id: 6 }],
      'PATCH /api/v1/horas-extra/{id}': () => problema(409, 'Ese aviso ya está revisado.'),
    });
    pintar(<HorasExtra />, { sesion: sesionDe('GESTOR') });

    const [primero, segundo] = await screen.findAllByRole('listitem');
    await userEvent.click(within(primero as HTMLElement).getByRole('button', { name: H.aceptar }));
    const confirmar = await screen.findByRole('dialog', { name: H.confirmarPagoTitulo });
    await userEvent.click(within(confirmar).getByRole('button', { name: H.aceptar }));
    expect((await within(confirmar).findByRole('alert')).textContent).toBe('Ese aviso ya está revisado.');
    // Uno solo, y es el de dentro.
    expect(screen.getAllByRole('alert')).toHaveLength(1);

    await userEvent.click(within(confirmar).getByRole('button', { name: H.cancelar }));
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull());
    await userEvent.click(within(segundo as HTMLElement).getByRole('button', { name: H.justificar }));
    const dialogo = await screen.findByRole('dialog', { name: H.justificarTitulo });
    expect(within(dialogo).queryByRole('alert')).toBeNull();
  });

  it('en el equipo, «no computan» exige motivo y «son horas extra» no', async () => {
    const llamadas = simularApi({
      'GET /api/v1/horas-extra/bolsa': () => BOLSA,
      'GET /api/v1/horas-extra': () => [],
      'GET /api/v1/horas-extra/equipo': () => [AVISO, { ...AVISO, id: 6 }, { ...AVISO, id: 7, estado: 'ACEPTADO', revisadoPor: 'Marta' }],
      'PATCH /api/v1/horas-extra/{id}': () => ({ ...AVISO, estado: 'ACEPTADO' }),
    });
    pintar(<HorasExtra />, { sesion: sesionDe('GESTOR') });

    await userEvent.click(await screen.findByRole('tab', { name: H.delEquipo }));
    const [primero, segundo, revisado] = await screen.findAllByRole('listitem');
    // El ya revisado no ofrece nada que decidir.
    expect(within(revisado as HTMLElement).queryByRole('button')).toBeNull();
    expect(within(revisado as HTMLElement).getByText(H.revisadoPor('Marta'))).toBeTruthy();

    await userEvent.click(within(primero as HTMLElement).getByRole('button', { name: H.aceptar }));
    // Pagar se confirma antes: no tiene vuelta atrás.
    expect(llamadas.llamadas.filter((l) => l.metodo === 'PATCH')).toEqual([]);
    const confirmar = await screen.findByRole('dialog', { name: H.confirmarPagoTitulo });
    await userEvent.click(within(confirmar).getByRole('button', { name: H.aceptar }));
    await waitFor(() => expect(screen.queryByRole('dialog', { name: H.confirmarPagoTitulo })).toBeNull());
    await userEvent.click(within(segundo as HTMLElement).getByRole('button', { name: H.justificar }));
    const dialogo = await screen.findByRole('dialog', { name: H.justificarTitulo });
    await userEvent.click(within(dialogo).getByRole('button', { name: H.justificar }));
    expect((await within(dialogo).findByRole('alert')).textContent).toBe(H.motivoVacio);
    await userEvent.type(within(dialogo).getByLabelText(H.motivo), 'Jornada intensiva pactada');
    await userEvent.click(within(dialogo).getByRole('button', { name: H.justificar }));

    await waitFor(() =>
      expect(llamadas.llamadas.filter((l) => l.metodo === 'PATCH').map((l) => [l.ruta, l.cuerpo])).toEqual([
        ['/api/v1/horas-extra/5', { aceptar: true, compensacion: 'PAGO' }],
        ['/api/v1/horas-extra/6', { aceptar: false, justificacion: 'Jornada intensiva pactada' }],
      ]),
    );
  });

  /* ADR 061: compensadas con descanso, con su fecha límite; pasada, cuentan como horas extra. */
  it('dice cómo se compensan las aceptadas', () => {
    const BASE = { id: 5, fecha: '2026-09-21', estado: 'ABIERTO' };
    const descanso = { ...BASE, estado: 'ACEPTADO', compensacion: 'DESCANSO', descansoAntesDe: '2026-12-21' };
    expect(textoDeCompensacion(descanso, '2026-11-15')).toBe(H.seCompensan(fechaCorta('2026-12-21')));
    expect(textoDeCompensacion(descanso, '2026-12-22')).toBe(H.caducadas(fechaCorta('2026-12-21')));
    expect(textoDeCompensacion({ ...descanso, descansoDisfrutadoEn: '2026-10-02' }, '2026-12-22')).toBe(
      H.descansadas(fechaCorta('2026-10-02')),
    );
    expect(textoDeCompensacion({ ...BASE, estado: 'ACEPTADO', compensacion: 'PAGO' }, '2026-11-15')).toBe(H.sePagan);
    // Las aceptadas antes de poder elegir no dicen nada: cuentan como pagadas.
    expect(textoDeCompensacion({ ...BASE, estado: 'ACEPTADO' }, '2026-11-15')).toBeNull();
    expect(textoDeCompensacion(BASE, '2026-11-15')).toBeNull();
  });

  it('en el equipo se puede compensar con descanso y apuntar el día en que se descansó', async () => {
    const pendiente = {
      ...AVISO,
      id: 8,
      fecha: '2026-01-10',
      estado: 'ACEPTADO',
      compensacion: 'DESCANSO',
      descansoAntesDe: '2026-05-10',
      revisadoPor: 'Marta',
    };
    const llamadas = simularApi({
      'GET /api/v1/horas-extra/bolsa': () => BOLSA,
      'GET /api/v1/horas-extra': () => [],
      'GET /api/v1/horas-extra/equipo': () => [AVISO, pendiente],
      'PATCH /api/v1/horas-extra/{id}': () => ({ ...AVISO, estado: 'ACEPTADO', compensacion: 'DESCANSO' }),
      'POST /api/v1/horas-extra/{id}/descanso': () => ({ ...pendiente, descansoDisfrutadoEn: '2026-05-10' }),
    });
    pintar(<HorasExtra />, { sesion: sesionDe('GESTOR') });

    await userEvent.click(await screen.findByRole('tab', { name: H.delEquipo }));
    const [abierto, aDescansar] = await screen.findAllByRole('listitem');
    await userEvent.click(within(abierto as HTMLElement).getByRole('button', { name: H.botonDescanso }));
    const confirmar = await screen.findByRole('dialog', { name: H.confirmarDescansoTitulo });
    await userEvent.click(within(confirmar).getByRole('button', { name: H.botonDescanso }));
    // El último día que vale ya pasó: se propone ese, no hoy.
    expect((within(aDescansar as HTMLElement).getByLabelText(H.diaDelDescanso) as HTMLInputElement).value).toBe('2026-05-10');
    await userEvent.click(within(aDescansar as HTMLElement).getByRole('button', { name: H.apuntarDescanso }));

    await waitFor(() =>
      expect(llamadas.llamadas.filter((l) => l.metodo !== 'GET').map((l) => [l.metodo, l.ruta, l.cuerpo])).toEqual([
        ['PATCH', '/api/v1/horas-extra/5', { aceptar: true, compensacion: 'DESCANSO' }],
        ['POST', '/api/v1/horas-extra/8/descanso', { fecha: '2026-05-10' }],
      ]),
    );
  });
});

const CORRECCION = {
  id: 9,
  fichajeId: 40,
  empleado: { nombre: 'Javier' },
  solicitante: { nombre: 'Javier' },
  horaEntradaActual: '2026-09-21T07:00:00Z',
  horaSalidaActual: '2026-09-21T15:00:00Z',
  horaEntradaPropuesta: '2026-09-21T06:30:00Z',
  horaSalidaPropuesta: '2026-09-21T15:00:00Z',
  pausaInicioPropuesta: null,
  pausaFinPropuesta: null,
  motivo: 'Se me olvidó fichar al llegar',
  estado: 'PENDIENTE',
  comentarioResolucion: null,
  motivoDisputa: null,
  puedoResolver: true,
  puedoDisputar: false,
  repartoPropuesto: [],
};

describe('correcciones', () => {
  // Lo que llega a la página ya sin los null (los quita `sinNulos`).
  const HORAS = {
    horaEntradaActual: CORRECCION.horaEntradaActual,
    horaSalidaActual: CORRECCION.horaSalidaActual,
    horaEntradaPropuesta: CORRECCION.horaEntradaPropuesta,
    horaSalidaPropuesta: CORRECCION.horaSalidaPropuesta,
  };

  /* Una que solo añade pausa no lleva filas de horas: «09:00 → 09:00» parecería que no cambia nada. */
  it('solo enseña las horas si cambian, y la pausa si la hay', () => {
    expect(filasDe(HORAS)).toEqual([
      { etiqueta: C.filas.entrada, antes: '09:00 h', despues: '08:30 h' },
      { etiqueta: C.filas.salida, antes: '17:00 h', despues: '17:00 h' },
    ]);
    expect(
      filasDe({
        ...HORAS,
        horaEntradaPropuesta: CORRECCION.horaEntradaActual,
        pausaInicioPropuesta: '2026-09-21T10:00:00Z',
        pausaFinPropuesta: '2026-09-21T10:30:00Z',
      }),
    ).toEqual([{ etiqueta: C.filas.pausa, despues: C.pausaValor('12:00 h', '12:30 h') }]);
    expect(filasDe({ ...HORAS, repartoPropuesto: [{ codigo: 'WEB', minutos: 90 }] })).toContainEqual({
      etiqueta: C.filas.proyectos,
      despues: 'WEB 1h 30m',
    });
  });

  it('tacha la hora de antes y pone en negrita la nueva, solo en la que cambia', () => {
    const { container } = pintar(<FilasDeCambio filas={filasDe(HORAS)} />);
    expect([...container.querySelectorAll('del')].map((d) => d.textContent)).toEqual(['09:00 h']);
    expect([...container.querySelectorAll('strong')].map((s) => s.textContent)).toEqual(['08:30 h']);
  });

  it('empieza por la persona, y dice de qué día es y quién lo propone', async () => {
    simularApi({
      'GET /api/v1/correcciones/pendientes': () => [
        CORRECCION,
        { ...CORRECCION, id: 10, solicitante: { nombre: 'Marta' }, puedoResolver: false, puedoDisputar: true },
      ],
    });
    pintar(<Correcciones />, { sesion: sesionDe('GESTOR') });

    const dia = fechaCorta('2026-09-21');
    expect(await screen.findByText(C.fichajeDel(dia))).toBeTruthy();
    expect(screen.getByText(C.fichajeDelPropone(dia, 'Marta'))).toBeTruthy();
    expect(screen.getAllByText('Javier')).toHaveLength(2);
  });

  it('aprobar va directo; rechazar y «no estoy de acuerdo» piden motivo', async () => {
    const llamadas = simularApi({
      'GET /api/v1/correcciones/pendientes': () => [
        CORRECCION,
        { ...CORRECCION, id: 10 },
        { ...CORRECCION, id: 11, solicitante: { nombre: 'Marta' }, puedoResolver: false, puedoDisputar: true },
      ],
      'PATCH /api/v1/correcciones/{id}/estado': () => ({ ...CORRECCION, estado: 'APROBADA' }),
      'POST /api/v1/correcciones/{id}/disputa': () => ({ ...CORRECCION, estado: 'EN_DISPUTA' }),
    });
    pintar(<Correcciones />, { sesion: sesionDe('GESTOR') });

    const [primera, segunda, tercera] = await screen.findAllByRole('listitem');
    // Quien solo puede disputar no ve aprobar ni rechazar.
    expect(within(tercera as HTMLElement).queryByRole('button', { name: C.aprobar })).toBeNull();

    await userEvent.click(within(primera as HTMLElement).getByRole('button', { name: C.aprobar }));

    await userEvent.click(within(segunda as HTMLElement).getByRole('button', { name: C.rechazar }));
    let dialogo = await screen.findByRole('dialog', { name: C.rechazarTitulo });
    await userEvent.click(within(dialogo).getByRole('button', { name: C.rechazar }));
    expect((await within(dialogo).findByRole('alert')).textContent).toBe(C.textoVacio);
    await userEvent.type(within(dialogo).getByLabelText(C.texto), 'No consta en el control de acceso');
    await userEvent.click(within(dialogo).getByRole('button', { name: C.rechazar }));
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());

    await userEvent.click(within(tercera as HTMLElement).getByRole('button', { name: C.disputar }));
    dialogo = await screen.findByRole('dialog', { name: C.disputarTitulo });
    await userEvent.type(within(dialogo).getByLabelText(C.texto), 'Entré a las 9, no a las 8:30');
    await userEvent.click(within(dialogo).getByRole('button', { name: C.enviar }));

    await waitFor(() =>
      expect(
        llamadas.llamadas.filter((l) => l.metodo !== 'GET').map((l) => [l.metodo, l.ruta, l.cuerpo]),
      ).toEqual([
        ['PATCH', '/api/v1/correcciones/9/estado', { aprobada: true }],
        ['PATCH', '/api/v1/correcciones/10/estado', { aprobada: false, comentario: 'No consta en el control de acceso' }],
        ['POST', '/api/v1/correcciones/11/disputa', { motivo: 'Entré a las 9, no a las 8:30' }],
      ]),
    );
  });

  it('si el servidor no deja aprobar, se lee su motivo', async () => {
    simularApi({
      'GET /api/v1/correcciones/pendientes': () => [CORRECCION],
      'PATCH /api/v1/correcciones/{id}/estado': () => problema(409, 'La corrección ya estaba resuelta.'),
    });
    pintar(<Correcciones />, { sesion: sesionDe('GESTOR') });

    await userEvent.click(await screen.findByRole('button', { name: C.aprobar }));
    expect((await screen.findByRole('alert')).textContent).toBe('La corrección ya estaba resuelta.');
  });

  it('las que he pedido enseñan la respuesta', async () => {
    simularApi({
      'GET /api/v1/correcciones/pendientes': () => [],
      'GET /api/v1/correcciones/mias': () => ({
        contenido: [{ ...CORRECCION, estado: 'RECHAZADA', comentarioResolucion: 'Falta el justificante', puedoResolver: false }],
        hayMas: false,
      }),
    });
    pintar(<Correcciones />, { sesion: sesionDe('EMPLEADO') });

    expect(await screen.findByText(C.vacioEsperan)).toBeTruthy();
    await userEvent.click(screen.getByRole('tab', { name: C.pedidasPorMi }));
    expect(await screen.findByText(C.comentario('Falta el justificante'))).toBeTruthy();
    expect(screen.getByText(C.estados.RECHAZADA as string)).toBeTruthy();
  });
});
