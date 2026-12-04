/**
 * Un diálogo modal sobre `<dialog>` nativo.
 *
 * Nativo y no un `<div>` con `z-index` porque `showModal()` da gratis lo que a
 * mano siempre se olvida: el foco atrapado dentro, el resto de la página inerte
 * para el teclado y el lector de pantalla, Escape para cerrar y el foco de
 * vuelta al botón que lo abrió.
 *
 * El contenido solo se monta mientras está abierto: un formulario que se
 * cierra y se vuelve a abrir empieza limpio, que es lo que se espera de
 * «Cancelar».
 *
 * jsdom (los tests) no implementa `showModal()`; ahí se abre con el atributo
 * `open`, que basta para que el contenido exista y se pueda probar.
 *
 * Con `obligatorio`, ni Escape ni un clic fuera lo cierran: solo sus botones.
 * Es para lo que no se puede volver a ver, como el código de seguimiento de
 * una denuncia anónima: cerrarlo sin querer dejaría a alguien fuera de su
 * expediente para siempre.
 */

import { createContext, useContext, useEffect, useId, useRef, type ReactNode } from 'react';

import { T } from '../i18n/es';
import { Boton } from './Basicos';

/** El `alCerrar` del diálogo en el que se está, para su botón de cancelar. */
const CierreDelDialogo = createContext<(() => void) | null>(null);

/**
 * El «Cancelar» de las acciones de un diálogo.
 *
 * Hace **lo mismo** que cerrarlo con Escape o con un clic fuera, porque llama
 * al mismo `alCerrar`. Antes cada diálogo escribía su botón aparte y en quince
 * de ellos no coincidían: `alCerrar` olvidaba el error de la última vez
 * (`reset()`) y «Cancelar» no, así que el error viejo reaparecía al volver a
 * abrirlo (repaso del 4/12/2026).
 */
export function CancelarDialogo({ children }: { children?: ReactNode }) {
  const alCerrar = useContext(CierreDelDialogo);
  return (
    <Boton variante="texto" onClick={() => alCerrar?.()}>
      {children ?? T.app.cancelar}
    </Boton>
  );
}

export function Dialogo({
  abierto,
  titulo,
  alCerrar,
  children,
  acciones,
  obligatorio = false,
  ancho = 'normal',
}: {
  abierto: boolean;
  titulo: string;
  alCerrar: () => void;
  children: ReactNode;
  /**
   * Los botones de abajo. Sin ellos, uno de «Cerrar»; con `null`, ninguno
   * (para un formulario que lleva sus propios botones dentro del `<form>`).
   * El de cancelar es `<CancelarDialogo />`, no un botón escrito a mano.
   */
  acciones?: ReactNode | null;
  obligatorio?: boolean;
  /** «amplio» para lo que lleva una tabla de varias columnas, como los resultados de importar la plantilla. */
  ancho?: 'normal' | 'amplio';
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const idTitulo = useId();

  useEffect(() => {
    const dialogo = ref.current;
    if (dialogo === null) return;
    if (abierto && !dialogo.open) {
      if (typeof dialogo.showModal === 'function') dialogo.showModal();
      else dialogo.setAttribute('open', '');
    } else if (!abierto && dialogo.open) {
      if (typeof dialogo.close === 'function') dialogo.close();
      else dialogo.removeAttribute('open');
    }
  }, [abierto]);

  return (
    <dialog
      ref={ref}
      className={ancho === 'amplio' ? 'nx-dialogo nx-dialogo--amplio' : 'nx-dialogo'}
      aria-labelledby={idTitulo}
      // Escape dispara `cancel` y luego `close`. Se escucha `close` para que
      // el estado de React siga al del navegador, cierre quien cierre.
      onClose={() => {
        if (!abierto) return;
        // Chrome deja cerrar con un segundo Escape aunque se cancele el
        // primero (para que una página no atrape a nadie): se vuelve a abrir.
        if (obligatorio) ref.current?.showModal?.();
        else alCerrar();
      }}
      onCancel={(evento) => {
        if (obligatorio) evento.preventDefault();
      }}
      // Un clic en el fondo cae en el propio <dialog>, no en su contenido.
      onClick={(evento) => {
        if (evento.target === ref.current && !obligatorio) alCerrar();
      }}
    >
      {abierto && (
        <CierreDelDialogo value={alCerrar}>
          <div className="nx-dialogo__cuerpo">
            <h2 id={idTitulo}>{titulo}</h2>
            {/* Lo que se desplaza es el contenido: el título y los botones
                se quedan a la vista, por larga que sea la lista. */}
            <div className="nx-dialogo__contenido">{children}</div>
            {acciones !== null && (
              <div className="nx-dialogo__acciones">
                {acciones ?? (
                  <Boton variante="texto" onClick={alCerrar}>
                    {T.app.cerrar}
                  </Boton>
                )}
              </div>
            )}
          </div>
        </CierreDelDialogo>
      )}
    </dialog>
  );
}
