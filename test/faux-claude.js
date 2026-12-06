// Faux assistant pour tester l'interface sans dépenser : imite `claude -p --output-format stream-json`
const texte = process.argv[process.argv.indexOf('-p') + 1] || ''
const out = (o) => process.stdout.write(JSON.stringify(o) + '\n')
const attendre = (ms) => new Promise(r => setTimeout(r, ms))
;(async () => {
  if (process.argv.includes('json') && !process.argv.includes('stream-json')) {
    // test de contrôle (« Réponds seulement : OK »)
    out({ type: 'result', is_error: !process.env.ANTHROPIC_API_KEY, result: 'OK' }); return
  }
  out({ type: 'system', subtype: 'init', session_id: 'test-123' })
  await attendre(400)
  if (/\[Appli\]/.test(texte)) {
    out({ type: 'assistant', message: { content: [{ type: 'text', text: "Super, **jq** est installé. Je lis le fichier :" }, { type: 'tool_use', id: 't2', name: 'Bash', input: { command: 'jq . exemple.json' } }] } })
    await attendre(600)
    out({ type: 'user', message: { content: [{ type: 'tool_result', tool_use_id: 't2', content: '{ "ok": true }' }] } })
    out({ type: 'assistant', message: { content: [{ type: 'text', text: 'Le fichier est valide.' }] } })
  } else if (/non merci|no thanks|la merci|لا شكرًا/i.test(texte)) {
    out({ type: 'assistant', message: { content: [{ type: 'text', text: "D'accord, je fais sans. J'utilise `node` à la place." }] } })
  } else {
    out({ type: 'assistant', message: { content: [{ type: 'text', text: 'Je regarde ce que tu as déjà.' }, { type: 'tool_use', id: 't1', name: 'Bash', input: { command: 'command -v jq || echo absent' } }] } })
    await attendre(700)
    out({ type: 'user', message: { content: [{ type: 'tool_result', tool_use_id: 't1', content: 'absent' }] } })
    await attendre(500)
    out({ type: 'assistant', message: { content: [{ type: 'text', text: "Pour lire ce fichier JSON, il me manque un outil.\n\n```installer\ncommande: pkg install -y jq\npourquoi: jq sert à lire et vérifier les fichiers JSON.\n```" }] } })
  }
  out({ type: 'result', subtype: 'success', is_error: false, duration_ms: 2000, num_turns: 2, session_id: 'test-123' })
})()
