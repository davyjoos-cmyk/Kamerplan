#!/usr/bin/env python3
"""Zet web/ om naar de bestanden in de app: alles lokaal, dus werkt zonder internet.

web/index.html is dezelfde pagina als het artifact op claude.ai. Vervang dat bestand
door een nieuwere versie en de app gaat vanzelf mee. Klopt een vervanging niet meer,
dan stopt de build met een duidelijke fout.
"""
import pathlib, re, shutil, sys

root = pathlib.Path(__file__).resolve().parent.parent
out = root / "android/app/src/main/assets/www"
html = (root / "web/index.html").read_text(encoding="utf-8")


def swap(pattern, new, what):
    global html
    html, n = re.subn(pattern, lambda m: new, html)
    if n != 1:
        sys.exit(f"FOUT: '{what}' staat {n} keer in web/index.html, verwacht 1 keer")


swap(r'<link rel="stylesheet" href="https://fonts\.googleapis\.com[^>]*>',
     '<link rel="stylesheet" href="fonts/fonts.css"><script src="app-shim.js"></script>', "lettertypes")
swap(r"https://cdnjs\.cloudflare\.com/ajax/libs/three\.js/r128/three\.min\.js", "lib/three.min.js", "3D-bibliotheek")

# Alleen wat de pagina zelf ophaalt; een gewone link (<a href>) opent pas na een tik in de browser.
left = re.findall(r'''(?:\bsrc\s*=|<link\b[^>]*\bhref\s*=)\s*["']https?://[^"']+''', html)
if left:
    sys.exit(f"FOUT: de pagina laadt nog iets van internet: {left}")

shutil.rmtree(out, ignore_errors=True)
shutil.copytree(root / "web", out)
(out / "index.html").write_text(html, encoding="utf-8")
print(f"Klaar: {sum(1 for p in out.rglob('*') if p.is_file())} bestanden in {out.relative_to(root)}")
