#!/data/data/com.termux/files/usr/bin/bash
# Lancé par l'appli IA Code (via Termux RUN_COMMAND) : démarre le pont en arrière-plan.
# Le jeton est rangé dans un fichier privé (lisible seulement par Termux) ; il n'est pas
# donné à node sur la ligne de commande. La clé API n'arrive JAMAIS ici : l'appli l'envoie
# au pont par la connexion locale protégée par le jeton, et il la garde en mémoire seulement.
D="$HOME/.iacode"
J="$1"; P="${2:-}"; PT="${3:-}"
[ -n "$J" ] || { echo "jeton manquant" >&2; exit 1; }
case "$J" in *[!0-9a-f]*) echo "jeton invalide" >&2; exit 1;; esac
case "$P" in ''|*[!0-9]*) echo "port invalide" >&2; exit 1;; esac
case "$PT" in ''|*[!0-9]*) PT="";; esac
pkill -f "$D/app/pont.js" 2>/dev/null && sleep 0.5
mkdir -p "$D"; chmod 700 "$D"
( umask 077; printf '%s' "$J" > "$D/jeton"; [ -n "$PT" ] && printf '%s' "$PT" > "$D/port-telephone" )
# commande « telephone » (contrôle du téléphone, si la personne l'active)
if [ ! -x "$PREFIX/bin/telephone" ] || ! grep -q "iacode" "$PREFIX/bin/telephone" 2>/dev/null; then
  printf '#!%s/bin/sh\n# iacode\nexec node "$HOME/.iacode/app/telephone.js" "$@"\n' "$PREFIX" > "$PREFIX/bin/telephone"
  chmod 755 "$PREFIX/bin/telephone"
fi
# garde le journal court
[ -f "$D/pont.log" ] && [ "$(wc -c < "$D/pont.log")" -gt 500000 ] && tail -c 100000 "$D/pont.log" > "$D/pont.log.1" && mv "$D/pont.log.1" "$D/pont.log"
( umask 077; touch "$D/pont.log" )
# En arrière-plan, Termux ne charge pas termux-exec : Claude Code (via glibc) en a besoin
for L in "$PREFIX/lib/libtermux-exec-ld-preload.so" "$PREFIX/lib/libtermux-exec.so"; do
  [ -f "$L" ] && { export LD_PRELOAD="$L"; break; }
done
export SHELL="$PREFIX/bin/bash"
unset ANTHROPIC_API_KEY CLAUDE_CODE_OAUTH_TOKEN
cd "$HOME"
echo "--- $(date) démarrage" >> "$D/pont.log"
exec node "$D/app/pont.js" --port "$P" >> "$D/pont.log" 2>&1
