#!/bin/sh
# Fetch the binary assets Fleet needs. They are kept out of git on
# purpose (fonts and brand logos are third-party binaries); this
# script reproduces them exactly:
#   - Inter typefaces (SIL Open Font License) from Google Fonts
#   - Service logo PNGs rendered from Simple Icons (CC0) brand SVGs
# Requires: curl, python3, pip. Run once before ./build.sh.
set -e
cd "$(dirname "$0")"
mkdir -p assets/fonts assets/logos
F=assets/fonts
curl -sL -o $F/Inter-Regular.ttf   "https://fonts.gstatic.com/s/inter/v20/UcCO3FwrK3iLTeHuS_nVMrMxCp50SjIw2boKoduKmMEVuLyfMZg.ttf"
curl -sL -o $F/Inter-Medium.ttf    "https://fonts.gstatic.com/s/inter/v20/UcCO3FwrK3iLTeHuS_nVMrMxCp50SjIw2boKoduKmMEVuI6fMZg.ttf"
curl -sL -o $F/Inter-SemiBold.ttf  "https://fonts.gstatic.com/s/inter/v20/UcCO3FwrK3iLTeHuS_nVMrMxCp50SjIw2boKoduKmMEVuGKYMZg.ttf"
curl -sL -o $F/Inter-ExtraBold.ttf "https://fonts.gstatic.com/s/inter/v20/UcCO3FwrK3iLTeHuS_nVMrMxCp50SjIw2boKoduKmMEVuDyYMZg.ttf"
echo "Fonts downloaded."

PYDIR=.asset-tools
python3 -m pip install -q --target "$PYDIR" resvg-py
for s in claude googlegemini metaai youtube google; do
  curl -sL -o "assets/logos/$s.svg" "https://raw.githubusercontent.com/simple-icons/simple-icons/develop/icons/$s.svg"
done
PYTHONPATH="$PYDIR" python3 - <<'PYEOF'
import resvg_py
BRAND = {"claude": "#D97757", "metaai": "#9844FF", "youtube": "#FF0000", "google": "#4285F4"}
def render(slug, fill=None, gradient=None, size=240):
    svg = open(f"assets/logos/{slug}.svg").read()
    if gradient:
        g = ('<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">'
             f'<stop offset="0" stop-color="{gradient[0]}"/><stop offset=".55" stop-color="{gradient[1]}"/>'
             f'<stop offset="1" stop-color="{gradient[2]}"/></linearGradient></defs>')
        svg = svg.replace('">', f'">{g}', 1).replace("<svg", '<svg fill="url(#g)"', 1)
    else:
        svg = svg.replace("<svg", f'<svg fill="{fill}"', 1)
    png = resvg_py.svg_to_bytes(svg_string=svg, width=size, height=size)
    open(f"assets/logos/{slug}.png", "wb").write(bytes(png))
for slug, col in BRAND.items():
    render(slug, col)
render("googlegemini", gradient=("#4285F4", "#9B72CB", "#D96570"))
print("Logos rendered.")
PYEOF
rm -f assets/logos/*.svg
echo "Assets ready. Now run ./build.sh"
