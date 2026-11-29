"""Maneja el emulador por el árbol de accesibilidad (uiautomator), y lo revisa.

Nunca por coordenadas fijas: el teclado y los avisos recolocan la pantalla.
Es la versión para bash de scripts/dev/ui.ps1, y además mira la accesibilidad.

Uso:
    python scripts/dev/ui.py textos              textos y descripciones a la vista
    python scripts/dev/ui.py tocar "Texto" [n]   toca el n-ésimo nodo con ese texto (por defecto, el último)
    python scripts/dev/ui.py larga "Texto"       pulsación larga
    python scripts/dev/ui.py escribir "texto"    escribe donde está el foco (solo ASCII)
    python scripts/dev/ui.py tecla N             4 = atrás / cerrar teclado; 66 = Intro
    python scripts/dev/ui.py captura f.png       captura de pantalla
    python scripts/dev/ui.py accesibilidad [d]   lo pulsable sin etiqueta o menor de 48 dp (d = densidad, 2.625)

`adb` se busca en ANDROID_HOME, en la carpeta del SDK de Android Studio en
Windows y en el PATH, en ese orden.
"""
import os
import re
import shutil
import subprocess
import sys
import time

os.environ["MSYS_NO_PATHCONV"] = "1"  # Git Bash no traduce /sdcard/…
sys.stdout.reconfigure(encoding="utf-8")


def buscar_adb():
    sdks = [os.environ.get("ANDROID_HOME"), os.path.join(os.environ.get("LOCALAPPDATA", ""), "Android", "Sdk")]
    for sdk in filter(None, sdks):
        ruta = shutil.which("adb", path=os.path.join(sdk, "platform-tools"))
        if ruta:
            return ruta
    ruta = shutil.which("adb")
    if not ruta:
        raise SystemExit("No encuentro adb: define ANDROID_HOME o ponlo en el PATH.")
    return ruta


ADB = buscar_adb()


def adb(*args, binario=False):
    r = subprocess.run([ADB, *args], capture_output=True)
    return r.stdout if binario else r.stdout.decode("utf-8", "replace")


def volcado():
    # Se borra antes: un volcado viejo de otra pantalla engaña.
    adb("shell", "rm", "-f", "/sdcard/v.xml")
    for _ in range(3):
        adb("shell", "uiautomator", "dump", "/sdcard/v.xml")
        xml = adb("shell", "cat", "/sdcard/v.xml")
        if "<hierarchy" in xml:
            return xml
        time.sleep(1)
    raise SystemExit("No hay volcado del árbol")


NODO = re.compile(r"<node ([^>]*?)/?>")
ATR = re.compile(r'([\w-]+)="([^"]*)"')


def nodos(xml):
    for m in NODO.finditer(xml):
        yield dict(ATR.findall(m.group(1)))


def limites(n):
    a = list(map(int, re.findall(r"-?\d+", n["bounds"])))
    return a


def centro(n):
    x1, y1, x2, y2 = limites(n)
    return (x1 + x2) // 2, (y1 + y2) // 2


def buscar(texto):
    xml = volcado()
    return [n for n in nodos(xml) if texto in (n.get("text", ""), n.get("content-desc", ""))
            or (texto and texto in n.get("text", ""))]


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        return
    orden = sys.argv[1]
    if orden == "textos":
        vistos = []
        for n in nodos(volcado()):
            t = n.get("text") or n.get("content-desc")
            if t and t not in vistos:
                vistos.append(t)
        print("\n".join(vistos))
    elif orden in ("tocar", "larga"):
        encontrados = buscar(sys.argv[2])
        if not encontrados:
            raise SystemExit(f"No encuentro «{sys.argv[2]}»")
        n = encontrados[int(sys.argv[3]) if len(sys.argv) > 3 else -1]
        x, y = centro(n)
        if orden == "tocar":
            adb("shell", "input", "tap", str(x), str(y))
        else:
            adb("shell", "input", "swipe", str(x), str(y), str(x), str(y), "1200")
        time.sleep(2)
    elif orden == "escribir":
        if not sys.argv[2].isascii():
            raise SystemExit("adb input text solo admite ASCII: con tildes deja el campo vacío sin avisar.")
        adb("shell", "input", "text", sys.argv[2].replace(" ", "%s"))
        time.sleep(1)
    elif orden == "tecla":
        adb("shell", "input", "keyevent", sys.argv[2])
        time.sleep(1)
    elif orden == "captura":
        datos = adb("exec-out", "screencap", "-p", binario=True)
        if not datos.startswith(b"\x89PNG"):
            raise SystemExit("La captura no ha salido: ¿está el emulador en marcha?")
        with open(sys.argv[2], "wb") as f:
            f.write(datos)
        print(sys.argv[2])
    elif orden == "accesibilidad":
        densidad = float(sys.argv[2]) if len(sys.argv) > 2 else 2.625
        minimo = 48 * densidad
        xml = volcado()
        lista = list(nodos(xml))
        hallazgos = []
        for i, n in enumerate(lista):
            if n.get("clickable") != "true" or n.get("package", "").startswith("com.android.systemui"):
                continue
            x1, y1, x2, y2 = limites(n)
            ancho, alto = x2 - x1, y2 - y1
            etiqueta = n.get("text") or n.get("content-desc")
            if not etiqueta:
                # Compose fusiona: el texto puede estar en un hijo dentro de sus límites.
                for m in lista[i + 1:]:
                    a = limites(m)
                    if a[0] >= x1 and a[1] >= y1 and a[2] <= x2 and a[3] <= y2 and (m.get("text") or m.get("content-desc")):
                        etiqueta = "(hijo) " + (m.get("text") or m.get("content-desc"))
                        break
            if not etiqueta:
                hallazgos.append(f"SIN ETIQUETA  {n.get('class','')} {n['bounds']}")
            if ancho < minimo - 1 or alto < minimo - 1:
                hallazgos.append(f"PEQUEÑO {ancho / densidad:.0f}x{alto / densidad:.0f} dp  «{etiqueta}» {n['bounds']}")
        print("\n".join(hallazgos) if hallazgos else "Sin hallazgos")
    else:
        print(__doc__)


if __name__ == "__main__":
    main()
