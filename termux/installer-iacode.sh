#!/data/data/com.termux/files/usr/bin/bash
# Installation manuelle du pont IA Code dans Termux (pour les développeurs ;
# l'appli fait la même chose toute seule avec son assistant d'installation).
# Usage : bash installer-iacode.sh <dossier contenant pont/>
set -e
SRC="${1:-$PWD}/pont"
D="$HOME/.iacode"
mkdir -p "$D/app"
rm -rf "$D/app/ui"
cp -r "$SRC/pont.js" "$SRC/telephone.js" "$SRC/consignes.md" "$SRC/ui" "$D/app/"
cp "$SRC/demarrer.sh" "$D/demarrer.sh"
chmod 700 "$D" "$D/demarrer.sh"
echo "Pont IA Code installé dans $D"
echo "Pour que l'appli puisse le démarrer, Termux doit accepter les applis externes :"
echo "  ajoute la ligne allow-external-apps=true dans ~/.termux/termux.properties (lis l'avertissement du README)."
