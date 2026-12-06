// Relais local pour Claude Code (officiel, non modifié) sur Termux.
// Le programme officiel (glibc) ne sait pas trouver les adresses Internet sur Android.
// Ce relais, lancé par le Node de Termux, ouvre la connexion à sa place.
// Il ne fait que transmettre : le contenu reste chiffré de bout en bout (HTTPS).
// Sécurité : jamais vers le téléphone lui-même (127.0.0.1, ::1) : les services locaux restent hors d'atteinte.
const http = require('http')
const net = require('net')
const fs = require('fs')

const PORT = Number(process.argv[2]) || 41080
const pidFile = process.argv[3]

function interdit(host) {
  const h = host.replace(/^\[|\]$/g, '').toLowerCase()
  if (h === 'localhost' || h.endsWith('.localhost')) return true
  if (net.isIP(h) === 4) return /^(127\.|0\.)/.test(h)
  if (net.isIP(h) === 6) return h === '::1' || h === '::' || /^::ffff:(127\.|0\.)/.test(h)
  return false
}

const server = http.createServer((_req, res) => { res.writeHead(405); res.end() })
server.on('connect', (req, client, head) => {
  const i = req.url.lastIndexOf(':')
  const host = req.url.slice(0, i)
  const port = Number(req.url.slice(i + 1))
  if (!(port > 0 && port < 65536) || !host || interdit(host)) { client.end('HTTP/1.1 403 Forbidden\r\n\r\n'); return }
  const up = net.connect(port, host, () => {
    // vérifie aussi l'adresse réelle (un nom peut pointer vers une adresse locale)
    if (interdit(up.remoteAddress || '')) { up.destroy(); client.end('HTTP/1.1 403 Forbidden\r\n\r\n'); return }
    client.write('HTTP/1.1 200 Connection Established\r\n\r\n')
    if (head && head.length) up.write(head)
    up.pipe(client)
    client.pipe(up)
  })
  up.on('error', () => { try { client.end() } catch {} })
  client.on('error', () => { try { up.end() } catch {} })
})
server.on('error', () => process.exit(1))
server.listen(PORT, '127.0.0.1', () => {
  if (pidFile) fs.writeFileSync(pidFile, String(process.pid))
})
