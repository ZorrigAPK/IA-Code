#!/usr/bin/env node
// « telephone » : l'assistant pilote le téléphone (écran, toucher, défiler, écrire, ouvrir une appli…)
// en parlant au service d'accessibilité de l'appli IA Code (127.0.0.1, port tiré au hasard, avec le jeton).
'use strict'
const http = require('http')
const crypto = require('crypto')
const fs = require('fs')
const path = require('path')
const os = require('os')

const DOSSIER = path.join(os.homedir(), '.iacode')
// port tiré au hasard par l'appli (écrit par demarrer.sh)
let PORT = 0
try { PORT = Number(fs.readFileSync(path.join(DOSSIER, 'port-telephone'), 'utf8').trim()) || 0 } catch {}
let JETON = ''
try { JETON = fs.readFileSync(path.join(DOSSIER, 'jeton'), 'utf8').trim() } catch {}

const AIDE = `Utilisation : telephone <commande> [...]
  ecran                      liste ce qui est affiché (éléments numérotés [n])
  capture                    photo de l'écran (fichier .jpg à ouvrir avec Read)
  toucher <n | "texte" | x y>    touche un élément (numéro, texte visible ou coordonnées)
  long <n | "texte" | x y>       appui long
  ecrire "texte" [n]         écrit dans le champ n (ou le champ actif) — remplace son contenu
  entree                     touche « Entrée / Envoyer » du clavier dans le champ actif
  defiler bas|haut|gauche|droite [n]   fait défiler (l'écran ou l'élément n)
  glisser x1 y1 x2 y2 [ms]   glisse le doigt
  retour | accueil | recents | notifications | reglages
  ouvrir <nom d'appli | paquet>   ouvre une appli (ex. : ouvrir WhatsApp)
  lien <adresse>             ouvre un lien (https://, tel:, mailto:, geo:…)
  applis [filtre]            liste les applis installées
  attendre <secondes>        attend puis montre l'écran
  etat                       le contrôle du téléphone est-il activé ?`

function appel(chemin, corps, brut = false) {
  return new Promise((ok, ko) => {
    const donnees = corps ? Buffer.from(JSON.stringify(corps)) : null
    const req = http.request({ host: '127.0.0.1', port: PORT, path: chemin, method: donnees ? 'POST' : 'GET', timeout: 30000,
      headers: Object.assign({ 'X-Jeton': JETON }, donnees ? { 'Content-Type': 'application/json', 'Content-Length': donnees.length } : {}) }, res => {
      const morceaux = []
      res.on('data', d => morceaux.push(d))
      res.on('end', () => {
        const b = Buffer.concat(morceaux)
        if (res.statusCode !== 200) return ko(new Error(b.toString() || ('erreur ' + res.statusCode)))
        ok(brut ? b : b.toString())
      })
    })
    req.on('timeout', () => req.destroy(new Error('pas de réponse')))
    req.on('error', e => ko(e.code === 'ECONNREFUSED'
      ? new Error("Le contrôle du téléphone n'est pas activé. Demande à la personne d'ouvrir IA Code → ☰ → « Contrôle du téléphone » et d'activer IA Code dans Accessibilité.")
      : e))
    if (donnees) req.write(donnees)
    req.end()
  })
}

// cible : numéro, texte, ou coordonnées
function cible(args) {
  if (args.length >= 2 && /^\d+$/.test(args[0]) && /^\d+$/.test(args[1])) return { x: +args[0], y: +args[1] }
  if (args.length === 1 && /^\d+$/.test(args[0])) return { n: +args[0] }
  if (args.length) return { texte: args.join(' ') }
  throw new Error('Il manque la cible (numéro, texte ou x y).')
}

// Le service répond-il vraiment avec NOTRE jeton ? (sinon une autre appli occupe le port : on ne lui envoie rien)
function verifierService() {
  const defi = crypto.randomBytes(24).toString('hex')
  return new Promise((ok, ko) => {
    const req = http.get({ host: '127.0.0.1', port: PORT, path: '/preuve?defi=' + defi, timeout: 5000 }, res => {
      let b = ''; res.on('data', d => { b += d; if (b.length > 4000) req.destroy() })
      res.on('end', () => {
        const attendu = crypto.createHmac('sha256', JETON).update('tel:' + defi).digest('hex')
        const recu = Buffer.from(b.trim()), bon = Buffer.from(attendu)
        if (recu.length === bon.length && crypto.timingSafeEqual(recu, bon)) ok()
        else ko(new Error("Le port du contrôle du téléphone est occupé par un autre programme : rien n'a été envoyé."))
      })
    })
    req.on('timeout', () => req.destroy(new Error('pas de réponse')))
    req.on('error', e => ko(e.code === 'ECONNREFUSED'
      ? new Error("Le contrôle du téléphone n'est pas activé. L'utilisateur peut l'activer dans IA Code → ☰ → « Contrôle du téléphone », s'il le souhaite.")
      : e))
  })
}

async function main() {
  const [cmd, ...a] = process.argv.slice(2)
  if (!cmd || cmd === 'aide' || cmd === '--help' || cmd === '-h') return console.log(AIDE)
  if (!JETON) throw new Error("Jeton absent : ouvre l'appli IA Code une fois.")
  if (!PORT) throw new Error("Port inconnu : ouvre l'appli IA Code une fois.")
  await verifierService()
  const action = (corps) => appel('/action', corps)
  switch (cmd) {
    case 'etat': return console.log(await appel('/etat'))
    case 'ecran': return console.log(await appel('/ecran'))
    case 'capture': {
      const img = await appel('/capture', null, true)
      const dir = path.join(DOSSIER, 'captures')
      fs.mkdirSync(dir, { recursive: true })
      // garde seulement les 20 dernières
      const vieux = fs.readdirSync(dir).sort().slice(0, -19)
      for (const f of vieux) fs.unlinkSync(path.join(dir, f))
      const f = path.join(dir, 'ecran-' + new Date().toISOString().replace(/[-:T.]/g, '').slice(0, 17) + '.jpg')
      fs.writeFileSync(f, img)
      return console.log(f)
    }
    case 'toucher': return console.log(await action(Object.assign({ type: 'toucher' }, cible(a))))
    case 'long': return console.log(await action(Object.assign({ type: 'long' }, cible(a))))
    case 'ecrire': {
      if (!a.length) throw new Error('Il manque le texte.')
      const n = a.length > 1 && /^\d+$/.test(a[a.length - 1]) ? +a.pop() : undefined
      return console.log(await action({ type: 'ecrire', texte: a.join(' '), n }))
    }
    case 'entree': return console.log(await action({ type: 'entree' }))
    case 'defiler': return console.log(await action({ type: 'defiler', sens: a[0] || 'bas', n: a[1] ? +a[1] : undefined }))
    case 'glisser': {
      if (a.length < 4) throw new Error('Il faut x1 y1 x2 y2.')
      return console.log(await action({ type: 'glisser', x1: +a[0], y1: +a[1], x2: +a[2], y2: +a[3], ms: a[4] ? +a[4] : 350 }))
    }
    case 'retour': case 'accueil': case 'recents': case 'notifications': case 'reglages':
      return console.log(await action({ type: cmd }))
    case 'ouvrir': return console.log(await action({ type: 'ouvrir', nom: a.join(' ') }))
    case 'lien': return console.log(await action({ type: 'lien', adresse: a.join(' ') }))
    case 'applis': return console.log(await appel('/applis?filtre=' + encodeURIComponent(a.join(' '))))
    case 'attendre': {
      await new Promise(r => setTimeout(r, Math.min(60, Number(a[0]) || 2) * 1000))
      return console.log(await appel('/ecran'))
    }
    default: throw new Error('Commande inconnue : ' + cmd + '\n\n' + AIDE)
  }
}
main().catch(e => { console.error('Erreur : ' + e.message); process.exit(1) })
