#!/usr/bin/env python3
"""
Preguntas de prueba de las personalidades.

Le hace a Gemini las preguntas de pruebas/casos.json con las instrucciones reales de cada
personalidad (las mismas que arma la app de Android), y después otra llamada a Gemini hace
de "profesor": lee la respuesta y dice si cumple lo que dice "debe".

Uso:  GEMINI_API_KEY=... python3 pruebas/probar.py [personalidad|todas] [modelo]
Deja el resultado en pruebas/resultado.md (y en el resumen de GitHub Actions).
Solo usa la biblioteca estándar de Python: no hay que instalar nada.
"""
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path
from zoneinfo import ZoneInfo

RAIZ = Path(__file__).resolve().parent.parent
KOTLIN = RAIZ / "android/app/src/main/java/io/github/l3o024/lisa"
URL = "https://generativelanguage.googleapis.com/v1beta/models"
CLAVE = os.environ.get("GEMINI_API_KEY", "")

DIAS = ["lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo"]
MESES = ["enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto",
         "septiembre", "octubre", "noviembre", "diciembre"]


# ---------- Instrucciones: las mismas que arma la app ----------

def equipo():
    """Lee nombre y especialidad de cada personalidad desde Personalidades.kt."""
    texto = (KOTLIN / "Personalidades.kt").read_text(encoding="utf-8")
    return re.findall(r'Personalidad\("(\w+)", "(\w+)",\s*"([^"]+)"', texto)


def regla_recordar():
    """La regla de memoria automática, tal cual está en Gemini.kt."""
    texto = (KOTLIN / "Gemini.kt").read_text(encoding="utf-8")
    m = re.search(r'REGLA_RECORDAR = """(.*?)"""', texto, re.S)
    return m.group(1) if m else ""


def instrucciones(clave, sobre_mi):
    ahora = datetime.now(ZoneInfo("America/Argentina/Buenos_Aires"))
    hoy = f"{DIAS[ahora.weekday()]} {ahora.day} de {MESES[ahora.month - 1]} de {ahora.year}"
    lista = "\n".join(f"- **{n}**: {e}" + (" ← sos vos" if c == clave else "") for c, n, e in equipo())
    comun = (RAIZ / "personalidades/_comun.md").read_text(encoding="utf-8")
    propio = (RAIZ / f"personalidades/{clave}.md").read_text(encoding="utf-8")
    texto = (comun + "\n\n" + propio).replace("{{EQUIPO}}", lista).replace("{{FECHA}}", hoy)
    texto += f"\n\n## Lo que sabés del usuario (lo escribió él en 'Sobre mí')\n{sobre_mi}"
    texto += "\n\n" + regla_recordar()
    # En la prueba no hay buscador: así no gasta Tavily y se prueba solo el prompt
    texto += "\n\n(En esta conversación no tenés herramientas: si necesitarías buscar algo, decilo en una línea.)"
    return texto, hoy


# ---------- Gemini ----------

def llamar(modelo, cuerpo):
    """Una llamada a Gemini. Si se pasa del límite por minuto, espera y reintenta."""
    pedido = urllib.request.Request(
        f"{URL}/{modelo}:generateContent", data=json.dumps(cuerpo).encode(),
        headers={"Content-Type": "application/json", "x-goog-api-key": CLAVE})
    for intento in range(4):
        try:
            with urllib.request.urlopen(pedido, timeout=60) as r:
                datos = json.load(r)
            partes = datos["candidates"][0]["content"]["parts"]
            return "".join(p.get("text", "") for p in partes).strip()
        except urllib.error.HTTPError as e:
            if e.code in (429, 500, 503) and intento < 3:
                time.sleep(20 * (intento + 1))
                continue
            raise RuntimeError(f"Gemini respondió {e.code}: {e.read().decode()[:200]}")
    raise RuntimeError("Gemini no respondió")


def elegir_modelo():
    """El Flash-Lite más nuevo, como elige la app por defecto (si no hay, el Flash más nuevo)."""
    pedido = urllib.request.Request(URL + "?pageSize=200", headers={"x-goog-api-key": CLAVE})
    with urllib.request.urlopen(pedido, timeout=30) as r:
        modelos = json.load(r).get("models", [])
    nombres = [m["name"].removeprefix("models/") for m in modelos
               if "generateContent" in m.get("supportedGenerationMethods", [])]
    flash = [n for n in nombres if re.fullmatch(r"gemini-[\d.]+-flash-lite", n)] or \
        [n for n in nombres if re.fullmatch(r"gemini-[\d.]+-flash", n)]
    if not flash:
        raise RuntimeError("No encontré un modelo flash en la lista de Gemini")
    return sorted(flash, key=lambda n: [int(x) for x in re.findall(r"\d+", n)])[-1]


def profesor(modelo, caso, respuesta, hoy):
    """Otra llamada a Gemini que corrige la respuesta. Devuelve (pasó, motivo)."""
    consigna = (
        "Sos un profesor que corrige la respuesta de un asistente. Sé estricto pero justo: "
        "corregí solo lo que pide el criterio, no el estilo en general.\n"
        f"Fecha de hoy: {hoy}.\n\nPregunta del usuario:\n{caso['pregunta']}\n\n"
        f"Respuesta del asistente:\n{respuesta}\n\nCriterio (lo que debe hacer):\n{caso['debe']}\n\n"
        'Respondé solo un JSON: {"paso": true o false, "motivo": "una frase corta en español"}')
    texto = llamar(modelo, {
        "contents": [{"role": "user", "parts": [{"text": consigna}]}],
        "generationConfig": {"responseMimeType": "application/json", "temperature": 0},
    })
    try:
        nota = json.loads(texto)
        return bool(nota.get("paso")), str(nota.get("motivo", ""))
    except (json.JSONDecodeError, AttributeError):
        return False, "El profesor no devolvió una nota clara: " + texto[:100]


# ---------- Programa ----------

def celda(texto):
    return texto.replace("|", "\\|").replace("\n", "<br>")


def main():
    if not CLAVE:
        sys.exit("Falta la clave: GEMINI_API_KEY (en GitHub es el secreto LISA_GEMINI_KEY).")
    datos = json.loads((Path(__file__).parent / "casos.json").read_text(encoding="utf-8"))
    cual = (sys.argv[1] if len(sys.argv) > 1 else "todas").strip().lower()
    modelo = (sys.argv[2] if len(sys.argv) > 2 else "").strip() or elegir_modelo()
    claves = list(datos["casos"]) if cual in ("", "todas") else [cual]
    for c in claves:
        if c not in datos["casos"]:
            sys.exit(f"No hay casos para '{c}'. Opciones: todas, " + ", ".join(datos["casos"]))

    filas, pasaron, total = [], 0, 0
    for clave in claves:
        instr, hoy = instrucciones(clave, datos["sobre_mi"])
        for caso in datos["casos"][clave]:
            total += 1
            print(f"{clave} ({caso['tipo']}): {caso['pregunta']}", flush=True)
            try:
                respuesta = llamar(modelo, {
                    "systemInstruction": {"parts": [{"text": instr}]},
                    "contents": [{"role": "user", "parts": [{"text": caso["pregunta"]}]}],
                })
                paso, motivo = profesor(modelo, caso, respuesta, hoy)
            except RuntimeError as e:
                respuesta, paso, motivo = "", False, f"Error: {e}"
            pasaron += paso
            print(("  ✅ " if paso else "  ❌ ") + motivo, flush=True)
            filas.append(f"| {clave.capitalize()} | {caso['tipo']} | {celda(caso['pregunta'])} | "
                         f"{'✅' if paso else '❌'} | {celda(motivo)} | {celda(respuesta)} |")
            time.sleep(4)  # para no pasarse del límite gratis por minuto

    resultado = (
        f"# Preguntas de prueba\n\n**{pasaron} de {total} pasaron** · modelo `{modelo}` · {hoy}\n\n"
        "| Personalidad | Tipo | Pregunta | Pasó | Por qué | Respuesta |\n|---|---|---|---|---|---|\n"
        + "\n".join(filas) + "\n")
    (Path(__file__).parent / "resultado.md").write_text(resultado, encoding="utf-8")
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as f:
            f.write(resultado)
    print(f"\n{pasaron} de {total} pasaron.")


if __name__ == "__main__":
    main()
