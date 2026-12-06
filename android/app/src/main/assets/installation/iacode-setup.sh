# IA Code — installation et vérification dans Termux.
# Ce script est rangé DANS l'APK (rien n'est téléchargé d'ailleurs que des dépôts officiels :
# paquets Termux, et le paquet npm officiel de Claude Code d'Anthropic, seulement quand
# l'utilisateur appuie lui-même sur « J'installe Claude Code »). IA Code n'est pas affilié à Anthropic.
# L'appli le lance étape par étape :
#   bash -c "<ce script>" iacode-setup <etape> [arguments]   (fichiers : arguments « chemin:base64 »)
# Chaque étape finit par une ligne « @@ {json} » que l'appli lit.
set -u
# en arrière-plan, Termux ne charge pas termux-exec (nécessaire aux scripts npm)
for L in "$PREFIX/lib/libtermux-exec-ld-preload.so" "$PREFIX/lib/libtermux-exec.so"; do [ -f "$L" ] && { export LD_PRELOAD="$L"; break; }; done
ETAPE="${1:-diag}"; shift || true
export DEBIAN_FRONTEND=noninteractive
APT="apt-get -y -q -o Dpkg::Options::=--force-confold -o Dpkg::Options::=--force-confdef"
NATIF_PKG="@anthropic-ai/claude-code-linux-arm64"
NATIF="$PREFIX/lib/node_modules/$NATIF_PKG/claude"
LANCEUR="$HOME/.iacode-lanceur"
IACODE="$HOME/.iacode"
LDSO="$PREFIX/glibc/lib/ld-linux-aarch64.so.1"

fin() { echo "@@ $1"; exit "${2:-0}"; }
js() { printf '%s' "$1" | sed 's/\\/\\\\/g; s/"/\\"/g' | tr -d '\n\r'; }

# Dépose des fichiers envoyés par l'appli : arguments « chemin:base64 »
deposer() {
  local dest="$1" ligne chemin b64; shift
  for ligne in "$@"; do
    [ -z "$ligne" ] && continue
    chemin="${ligne%%:*}"; b64="${ligne#*:}"
    case "$chemin" in *..*|/*) continue;; esac
    mkdir -p "$dest/$(dirname "$chemin")"
    printf '%s' "$b64" | base64 -d > "$dest/$chemin" || return 1
  done
}

case "$ETAPE" in

diag)
  node_v=$(node --version 2>/dev/null || true)
  glibc=false; [ -f "$LDSO" ] && glibc=true
  natif=false; [ -x "$NATIF" ] && natif=true
  lanceur=false; [ -f "$LANCEUR/claude" ] && grep -q "Lanceur IA Code pour Claude Code OFFICIEL" "$LANCEUR/claude" && lanceur=true
  # paquets npm globaux qui fournissent une commande « claude » sans venir d'Anthropic
  nonoff=""
  if [ -n "$node_v" ]; then
    nonoff=$(node -e '
      const fs=require("fs"),p=require("path"),r=process.env.PREFIX+"/lib/node_modules";
      const out=[];
      const voir=(d,n)=>{try{const j=JSON.parse(fs.readFileSync(p.join(d,"package.json")));
        const b=typeof j.bin==="string"?{[j.name]:j.bin}:(j.bin||{});
        if(!n.startsWith("@anthropic-ai/")&&(Object.keys(b).some(k=>/^claude($|-code$)/.test(k))||/claude-code/i.test(n)))out.push(n)}catch{}};
      for(const n of fs.existsSync(r)?fs.readdirSync(r):[]){
        if(n.startsWith("@")){for(const m of fs.readdirSync(p.join(r,n)))voir(p.join(r,n,m),n+"/"+m)}else voir(p.join(r,n),n)}
      console.log(out.join(" "))' 2>/dev/null || true)
  fi
  marche=false
  if $natif && $lanceur && $glibc; then
    timeout 60 "$LANCEUR/claude" --version 2>/dev/null | grep -q "Claude Code" && marche=true
  fi
  pont=$(sed -n "s/^const VERSION = '\(.*\)'.*/\1/p" "$IACODE/app/pont.js" 2>/dev/null | head -1)
  externe=$(grep -qE '^\s*allow-external-apps\s*=\s*true' "$HOME/.termux/termux.properties" 2>/dev/null && echo true || echo false)
  fin "{\"arch\":\"$(uname -m)\",\"node\":\"$(js "$node_v")\",\"glibc\":$glibc,\"natif\":$natif,\"lanceur\":$lanceur,\"nonOfficiels\":\"$(js "$nonoff")\",\"marche\":$marche,\"pont\":\"$(js "$pont")\",\"externe\":$externe}"
  ;;

paquets)
  # Seulement ce qui manque. Jamais de « pkg upgrade » : on ne touche pas à ce qui marche déjà.
  ok=true
  if ! command -v node >/dev/null 2>&1; then
    apt-get update -q || true
    $APT install nodejs-lts || ok=false
  fi
  if [ ! -f "$LDSO" ]; then
    apt-get update -q || true
    $APT install glibc-repo || ok=false
    apt-get update -q || true
    $APT install glibc-runner || ok=false
  fi
  command -v node >/dev/null 2>&1 || ok=false
  [ -f "$LDSO" ] || ok=false
  $ok && fin '{"ok":true}' || fin '{"ok":false}' 1
  ;;

claude)
  # Claude Code OFFICIEL (paquet natif d'Anthropic), à la demande de l'utilisateur, + notre lanceur.
  # Le paquet n'est jamais modifié. La commande globale « claude » de Termux n'est pas remplacée.
  # --force : npm voit « android » au lieu de « linux » et refuserait le paquet officiel (il marche via glibc)
  npm install -g --force --no-fund --no-audit "$NATIF_PKG@latest" || fin '{"ok":false,"etape":"npm"}' 1
  [ -x "$NATIF" ] || fin '{"ok":false,"etape":"natif"}' 1
  mkdir -p "$LANCEUR"
  deposer "$LANCEUR" "$@" || fin '{"ok":false,"etape":"lanceur"}' 1
  chmod 700 "$LANCEUR" "$LANCEUR/claude"
  v=$(timeout 90 "$LANCEUR/claude" --version 2>&1 | head -1)
  echo "$v" | grep -q "Claude Code" && fin "{\"ok\":true,\"version\":\"$(js "$v")\"}" || fin "{\"ok\":false,\"etape\":\"test\",\"detail\":\"$(js "$v")\"}" 1
  ;;

retirer)
  # Retire les paquets non officiels que la personne a accepté d'enlever
  for n in "$@"; do
    case "$n" in @anthropic-ai/*) continue;; esac
    npm uninstall -g "$n" || true
  done
  fin '{"ok":true}'
  ;;

pont)
  # Fichiers du pont envoyés par l'appli (entrée standard)
  mkdir -p "$IACODE"
  rm -rf "$IACODE/app.nouveau"; mkdir -p "$IACODE/app.nouveau"
  deposer "$IACODE/app.nouveau" "$@" || fin '{"ok":false}' 1
  [ -f "$IACODE/app.nouveau/pont.js" ] || fin '{"ok":false}' 1
  mv "$IACODE/app.nouveau/demarrer.sh" "$IACODE/demarrer.sh" 2>/dev/null
  chmod 700 "$IACODE" "$IACODE/demarrer.sh"
  rm -rf "$IACODE/app"; mv "$IACODE/app.nouveau" "$IACODE/app"
  pkill -f "$IACODE/app/pont.js" 2>/dev/null || true
  fin '{"ok":true}'
  ;;

*) fin '{"ok":false,"erreur":"etape inconnue"}' 1 ;;
esac
