'use strict'
// ---------- jeton (donné par l'appli Android dans l'adresse) ----------
const params = new URLSearchParams(location.search)
const PREMIER = params.get('premier') === '1' // première ouverture après l'installation
if (params.get('t')) { sessionStorage.setItem('jeton', params.get('t')); history.replaceState(null, '', location.pathname) }
const JETON = sessionStorage.getItem('jeton') || ''
// Pont Android (micro, voix) : présent seulement dans l'appli
const A = window.IACodeAndroid || null

// ---------- textes en 4 langues ----------
const T = {
  fr: { cleAbsente: 'Clé API absente : ferme et rouvre l’appli IA Code.', commandeRefusee: 'Commande refusée par IA Code.', parametres: 'Paramètres', couleur: 'Couleur de l’interface', couleurPerso: 'Autre couleur', langueAuto: 'Langue du téléphone', donTitre: 'Soutenir IA Code', donTexte: 'IA Code est gratuit. Si l’appli t’aide, tu peux faire un don au développeur.', donBouton: 'Faire un don avec PayPal', cleApi: 'Clé API Anthropic', nonAffilie: 'IA Code n’est pas affilié à Anthropic. Il utilise Claude Code, installé par toi depuis la source officielle.', modeVocal: 'Mode vocal', vEcoute: 'Je t’écoute…', vReflechit: 'IA Code réfléchit…', vParle: 'IA Code parle… (touche pour le couper)', vToucher: 'Touche le cercle pour parler', quitter: 'Quitter', copier: 'Copier', copie: 'Copié ✓', partager: 'Partager la discussion', importer: 'Ouvrir une discussion partagée', importOk: 'Discussion ouverte ✓', importKo: 'Ce fichier n’est pas une discussion IA Code', partageDe: (d) => `📥 Discussion partagée par ${d || 'quelqu’un'}. Tu peux continuer à écrire.`, partageTexte: (t) => `Discussion IA Code : « ${t} ». Ouvre ce fichier avec l’appli IA Code.`,
    nouveau: 'Nouvelle discussion', discussions: 'Discussions', historique: 'Discussions', bonjour: (p) => p ? `Salut ${p} 👋` : 'Salut 👋',
    intro: "Dis-moi ce que tu veux faire, à l'écrit ou au micro. Tu peux aussi m'envoyer des photos et des fichiers.",
    idee1: "Qu'est-ce qui est installé sur mon téléphone ?", idee2: "Trouve l'appareil branché en USB", idee3: 'Explique-moi ce que tu sais faire',
    travaille: 'IA Code travaille…', ecrire: 'Écris ton message…', envoyer: 'Envoyer', stop: 'Arrêter', deconnecte: 'Connexion au téléphone…',
    besoin: 'IA Code a besoin d’installer un outil', installer: 'Installer', non: 'Non merci', accepte: 'Tu as accepté.', refuse: 'Tu as refusé.',
    refusMsg: (c) => `Non merci, n'installe pas « ${c} ». Trouve une autre solution sans l'installer, ou explique-moi simplement pourquoi ce n'est pas possible.`,
    pilote: 'Contrôle du téléphone', piloteOui: 'activé', piloteNon: 'désactivé', eteindre: 'Éteindre IA Code', confirmeEteindre: 'Éteindre IA Code ? Il ne consommera plus de batterie.', eteintTexte: "IA Code est éteint. Rouvre l'appli pour le rallumer.",
    installOk: 'Installation réussie ✅', installKo: 'Installation échouée ❌', arrete: 'Arrêté.', occupe: 'IA Code est encore en train de travailler.',
    langue: 'Langue', voixChoix: 'Voix', ecouter: 'Écouter', joindre: 'Joindre', parler: 'Parler', voixBouton: 'Lire les réponses à voix haute',
    prendrePhoto: 'Prendre une photo', choisirPhoto: 'Photo de la galerie', choisirFichier: 'Fichier', lire: '🔊 Écouter',
    ecoute: 'Je t’écoute…', microRefuse: 'Le micro n’est pas autorisé.', microErreur: 'Je n’ai rien entendu.', envoiKo: 'Envoi du fichier impossible',
    supprimer: 'Supprimer cette discussion ?', controle: 'IA Code vient d’être installé sur ce téléphone. Fais un petit contrôle (Termux, Internet, micro, adb, Termux:API, économie de batterie) et dis-moi en quelques phrases simples si tout est prêt et ce qui manque.', essai: 'Bonjour, je suis l’assistant d’IA Code. Je suis prêt à travailler avec toi.', voixN: 'Voix',
    outils: { Bash: 'Commande', Read: 'Lecture', Write: 'Écriture', Edit: 'Modification', Glob: 'Recherche', Grep: 'Recherche', WebFetch: 'Page web', WebSearch: 'Recherche web', TodoWrite: 'Tâches', Task: 'Assistant', NotebookEdit: 'Modification' } },
  en: { cleAbsente: 'API key missing: close and reopen the IA Code app.', commandeRefusee: 'Command refused by IA Code.', parametres: 'Settings', couleur: 'Interface colour', couleurPerso: 'Other colour', langueAuto: 'Phone language', donTitre: 'Support IA Code', donTexte: 'IA Code is free. If the app helps you, you can make a donation to the developer.', donBouton: 'Donate with PayPal', cleApi: 'Anthropic API key', nonAffilie: 'IA Code is not affiliated with Anthropic. It uses Claude Code, which you installed from the official source.', modeVocal: 'Voice mode', vEcoute: 'Listening…', vReflechit: 'IA Code is thinking…', vParle: 'IA Code is speaking… (tap to interrupt)', vToucher: 'Tap the circle to speak', quitter: 'Close', copier: 'Copy', copie: 'Copied ✓', partager: 'Share the chat', importer: 'Open a shared chat', importOk: 'Chat opened ✓', importKo: 'This file is not an IA Code chat', partageDe: (d) => `📥 Chat shared by ${d || 'someone'}. You can keep writing.`, partageTexte: (t) => `IA Code chat: \"${t}\". Open this file with the IA Code app.`,
    nouveau: 'New chat', discussions: 'Chats', historique: 'Chats', bonjour: (p) => p ? `Hi ${p} 👋` : 'Hi 👋',
    intro: 'Tell me what you want to do, typed or by voice. You can also send me photos and files.',
    idee1: "What's installed on my phone?", idee2: 'Find the device plugged in by USB', idee3: 'What can you do for me?',
    travaille: 'IA Code is working…', ecrire: 'Write your message…', envoyer: 'Send', stop: 'Stop', deconnecte: 'Connecting to the phone…',
    besoin: 'IA Code needs to install a tool', installer: 'Install', non: 'No thanks', accepte: 'You accepted.', refuse: 'You declined.',
    refusMsg: (c) => `No thanks, don't install "${c}". Find another way without installing it, or explain simply why it isn't possible.`,
    pilote: 'Phone control', piloteOui: 'on', piloteNon: 'off', eteindre: 'Turn off IA Code', confirmeEteindre: 'Turn off IA Code? It will stop using battery.', eteintTexte: 'IA Code is off. Reopen the app to turn it back on.',
    installOk: 'Installed ✅', installKo: 'Install failed ❌', arrete: 'Stopped.', occupe: 'IA Code is still working.',
    langue: 'Language', voixChoix: 'Voice', ecouter: 'Listen', joindre: 'Attach', parler: 'Speak', voixBouton: 'Read answers aloud',
    prendrePhoto: 'Take a photo', choisirPhoto: 'Photo from gallery', choisirFichier: 'File', lire: '🔊 Listen',
    ecoute: 'Listening…', microRefuse: 'The microphone is not allowed.', microErreur: "I didn't hear anything.", envoiKo: 'Could not send the file',
    supprimer: 'Delete this chat?', controle: 'IA Code was just installed on this phone. Do a quick check (Termux, Internet, microphone, adb, Termux:API, battery saving) and tell me in a few simple sentences if everything is ready and what is missing.', essai: "Hello, I'm the IA Code assistant. I'm ready to work with you.", voixN: 'Voice',
    outils: { Bash: 'Command', Read: 'Read', Write: 'Write', Edit: 'Edit', Glob: 'Search', Grep: 'Search', WebFetch: 'Web page', WebSearch: 'Web search', TodoWrite: 'Tasks', Task: 'Helper', NotebookEdit: 'Edit' } },
  ar: { cleAbsente: 'مفتاح API غير موجود: أغلق تطبيق IA Code وافتحه من جديد.', commandeRefusee: 'رفض IA Code هذا الأمر.', parametres: 'الإعدادات', couleur: 'لون الواجهة', couleurPerso: 'لون آخر', langueAuto: 'لغة الهاتف', donTitre: 'ادعم IA Code', donTexte: 'IA Code مجاني. إذا أفادك التطبيق، يمكنك التبرع للمطوّر.', donBouton: 'تبرّع عبر PayPal', cleApi: 'مفتاح Anthropic API', nonAffilie: 'IA Code غير تابع لشركة Anthropic. يستخدم Claude Code الذي ثبّتّه بنفسك من المصدر الرسمي.', modeVocal: 'الوضع الصوتي', vEcoute: 'أنا أستمع…', vReflechit: 'IA Code يفكر…', vParle: 'IA Code يتكلم… (المس للمقاطعة)', vToucher: 'المس الدائرة لتتكلم', quitter: 'خروج', copier: 'نسخ', copie: 'تم النسخ ✓', partager: 'مشاركة المحادثة', importer: 'فتح محادثة مُشاركة', importOk: 'تم فتح المحادثة ✓', importKo: 'هذا الملف ليس محادثة IA Code', partageDe: (d) => `📥 محادثة شاركها ${d || 'شخص ما'}. يمكنك متابعة الكتابة.`, partageTexte: (t) => `محادثة IA Code: «${t}». افتح هذا الملف بتطبيق IA Code.`,
    nouveau: 'محادثة جديدة', discussions: 'المحادثات', historique: 'المحادثات', bonjour: (p) => p ? `مرحبا ${p} 👋` : 'مرحبا 👋',
    intro: 'قل لي ماذا تريد أن تفعل، كتابةً أو بالميكروفون. يمكنك أيضًا إرسال صور وملفات.',
    idee1: 'ما المثبت على هاتفي؟', idee2: 'ابحث عن الجهاز الموصول بـ USB', idee3: 'ماذا تستطيع أن تفعل لي؟',
    travaille: 'IA Code يعمل…', ecrire: 'اكتب رسالتك…', envoyer: 'إرسال', stop: 'إيقاف', deconnecte: 'جارٍ الاتصال بالهاتف…',
    besoin: 'يحتاج IA Code إلى تثبيت أداة', installer: 'تثبيت', non: 'لا شكرًا', accepte: 'لقد وافقت.', refuse: 'لقد رفضت.',
    refusMsg: (c) => `لا شكرًا، لا تثبّت «${c}». ابحث عن حل آخر بدون تثبيت، أو اشرح لي ببساطة لماذا هذا غير ممكن.`,
    pilote: 'التحكم في الهاتف', piloteOui: 'مفعّل', piloteNon: 'غير مفعّل', eteindre: 'إطفاء IA Code', confirmeEteindre: 'إطفاء IA Code؟ لن يستهلك البطارية بعد ذلك.', eteintTexte: 'IA Code مطفأ. أعد فتح التطبيق لتشغيله.',
    installOk: 'تم التثبيت ✅', installKo: 'فشل التثبيت ❌', arrete: 'تم الإيقاف.', occupe: 'IA Code ما زال يعمل.',
    langue: 'اللغة', voixChoix: 'الصوت', ecouter: 'استماع', joindre: 'إرفاق', parler: 'تحدث', voixBouton: 'قراءة الردود بصوت عالٍ',
    prendrePhoto: 'التقاط صورة', choisirPhoto: 'صورة من المعرض', choisirFichier: 'ملف', lire: '🔊 استماع',
    ecoute: 'أنا أستمع…', microRefuse: 'الميكروفون غير مسموح.', microErreur: 'لم أسمع شيئًا.', envoiKo: 'تعذّر إرسال الملف',
    supprimer: 'حذف هذه المحادثة؟', controle: 'تم تثبيت IA Code للتو على هذا الهاتف. قم بفحص سريع (Termux، الإنترنت، الميكروفون، adb، Termux:API، توفير البطارية) وأخبرني ببضع جمل بسيطة إن كان كل شيء جاهزًا وما الذي ينقص.', essai: 'مرحبا، أنا مساعد IA Code. أنا جاهز للعمل معك.', voixN: 'صوت',
    outils: { Bash: 'أمر', Read: 'قراءة', Write: 'كتابة', Edit: 'تعديل', Glob: 'بحث', Grep: 'بحث', WebFetch: 'صفحة ويب', WebSearch: 'بحث ويب', TodoWrite: 'مهام', Task: 'مساعد', NotebookEdit: 'تعديل' } },
  tn: { cleAbsente: 'Clé API mouch mawjouda : sakker l appli IA Code w 7ellha men jdid.', commandeRefusee: 'IA Code rfadh el commande.', parametres: 'Paramètres', couleur: 'Couleur mta3 l interface', couleurPerso: 'Couleur okhra', langueAuto: 'Lougha mta3 el telifoun', donTitre: '3awen IA Code', donTexte: 'IA Code bleche. Ken l appli 3awnetek, tnajem ta3mel don lel développeur.', donBouton: 'A3mel don b PayPal', cleApi: 'Clé API Anthropic', nonAffilie: 'IA Code mouch tabe3 l Anthropic. Yesta3mel Claude Code elli sabbbtou enti men el source officielle.', modeVocal: 'Mode vocal', vEcoute: 'Nesma3 fik…', vReflechit: 'IA Code ykhammem…', vParle: 'IA Code yahki… (enzel bech t9assou)', vToucher: 'Enzel 3al dayra bech tahki', quitter: 'Okhrej', copier: 'Copier', copie: 'Tcopia ✓', partager: 'Partagi el hadra', importer: '7ell hadra partagée', importOk: 'El hadra t7allet ✓', importKo: 'El fichier hedha mouch hadra IA Code', partageDe: (d) => `📥 Hadra partagaha ${d || 'wa7ed'}. Tnajem tkammel tekteb.`, partageTexte: (t) => `Hadra IA Code : « ${t} ». 7ell el fichier hedha b l appli IA Code.`,
    nouveau: 'Hadra jdida', discussions: 'El hadrat', historique: 'El hadrat', bonjour: (p) => p ? `Ahla ${p} 👋` : 'Ahla 👋',
    intro: '9olli chnowa t7eb ta3mel, bel ktiba walla bel micro. Tnajem zeda tab3athli tsawer w fichiers.',
    idee1: 'Chnowa msabbeb fi telifouni ?', idee2: "Lawej 3al appareil elli mrakeb bel USB", idee3: 'Chnowa tnajem ta3mel ?',
    travaille: 'IA Code ya5dem…', ecrire: 'Ekteb message…', envoyer: 'Ab3ath', stop: 'Wa9ef', deconnecte: 'Y9a3ed yetkonnekta bel telifoun…',
    besoin: 'IA Code yest7a9 ysabbeb outil', installer: 'Sabbeb', non: 'La merci', accepte: 'Wafa9t.', refuse: 'Rfadht.',
    refusMsg: (c) => `La merci, ma tsabbebch « ${c} ». Lawej 3la 7al e5er bla ma tsabbeb, walla fasserli 3lech mouch mumken.`,
    pilote: 'Controle mta3 el portable', piloteOui: 'yemchi', piloteNon: 'msaker', eteindre: 'Taffi IA Code', confirmeEteindre: 'Ntaffi IA Code ? Ma3adech yekel el batterie.', eteintTexte: 'IA Code mtaffi. 7ell l appli men jdid bech techa3lou.',
    installOk: 'Tsabbeb ✅', installKo: 'Ma tsabbebch ❌', arrete: 'Wa9ef.', occupe: 'IA Code mazel ya5dem.',
    langue: 'Lougha', voixChoix: 'Sout', ecouter: 'Esma3', joindre: 'Zid fichier', parler: 'Ahki', voixBouton: '9ra el ejwba b sout',
    prendrePhoto: ' 5oudh taswira', choisirPhoto: 'Taswira mel galerie', choisirFichier: 'Fichier', lire: '🔊 Esma3',
    ecoute: 'Nesma3 fik…', microRefuse: 'El micro mouch msamma7.', microErreur: 'Ma sma3t chay.', envoiKo: 'Ma njamtech nab3ath el fichier',
    supprimer: 'Nfas5ou el hadra hedhi ?', controle: 'IA Code tsabbeb taw 3al telifoun hedha. A3mel contrôle sghir (Termux, internet, micro, adb, Termux:API, batterie) w 9olli b kelmtin sahlin ken kol chay 7adher w chnowa na9es.', essai: 'Ahla, ena l assistant mta3 IA Code. Ena 7adher bech na5dem m3ak.', voixN: 'Sout',
    outils: { Bash: 'Commande', Read: '9raya', Write: 'Ktiba', Edit: 'Tbdil', Glob: 'Lawja', Grep: 'Lawja', WebFetch: 'Page web', WebSearch: 'Lawja web', TodoWrite: 'Les tâches', Task: 'M3awen', NotebookEdit: 'Tbdil' } },
}
// Langue : par défaut celle du téléphone (« auto »), sinon le choix fait dans les paramètres
function langueTelephone() {
  for (const l of (navigator.languages && navigator.languages.length ? navigator.languages : [navigator.language || 'en'])) {
    const c = String(l).toLowerCase()
    if (c.startsWith('fr')) return 'fr'
    if (c.startsWith('ar')) return 'ar'
    if (c.startsWith('en')) return 'en'
  }
  return 'en'
}
let choixLangue = localStorage.getItem('langue') || 'auto'
let langue = choixLangue === 'auto' ? langueTelephone() : choixLangue
let prenom = localStorage.getItem('prenom') || ''
const t = (k) => (T[langue] && T[langue][k] !== undefined ? T[langue][k] : T.fr[k])
const $ = (s) => document.querySelector(s)

function appliquerLangue() {
  document.documentElement.lang = langue === 'tn' ? 'ar-TN' : langue
  document.documentElement.dir = langue === 'ar' ? 'rtl' : 'ltr'
  document.querySelectorAll('[data-t]').forEach(el => { const v = t(el.dataset.t); el.textContent = typeof v === 'function' ? v(prenom) : v })
  document.querySelectorAll('[data-t-title]').forEach(el => { el.title = t(el.dataset.tTitle); el.setAttribute('aria-label', el.title) })
  document.querySelectorAll('[data-t-placeholder]').forEach(el => { el.placeholder = t(el.dataset.tPlaceholder) })
  $('#langue').value = choixLangue
  remplirVoix()
}

// ---------- outils ----------
const fil = $('#fil')
function echapper(s) { return String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])) }
function enBas(force) {
  const proche = fil.scrollHeight - fil.scrollTop - fil.clientHeight < 160
  if (force || proche) requestAnimationFrame(() => { fil.scrollTop = fil.scrollHeight })
}
function ajouter(el, force) { $('#accueil').hidden = true; fil.appendChild(el); enBas(force); return el }
function creer(tag, cls, html) { const e = document.createElement(tag); if (cls) e.className = cls; if (html !== undefined) e.innerHTML = html; return e }
const urlFichier = (nom) => `/api/fichier/${encodeURIComponent(nom)}?t=${encodeURIComponent(JETON)}`

async function api(chemin, corps) {
  const r = await fetch(chemin, { method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Jeton': JETON }, body: JSON.stringify(corps || {}) })
  let j = {}; try { j = await r.json() } catch {}
  if (!r.ok) throw Object.assign(new Error(j.erreur || r.status), { code: r.status })
  return j
}
function erreurApi(e) { alert(e.code === 409 ? t('occupe') : e.code === 503 ? t('cleAbsente') : e.code === 400 && /commande/.test(String(e.message)) ? t('commandeRefusee') : String(e.message)) }

// ---------- mini Markdown (sûr : tout est échappé d'abord) ----------
function enLigne(s) {
  return s
    .replace(/`([^`]+)`/g, '<code>$1</code>')
    .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
    .replace(/(^|[\s(])\*([^*\s][^*]*)\*/g, '$1<em>$2</em>')
    .replace(/\[([^\]]+)\]\((https?:\/\/[^)\s]+)\)/g, '<a href="$2" target="_blank" rel="noopener">$1</a>')
}
function markdown(src) {
  const lignes = src.replace(/\r/g, '').split('\n')
  let html = '', liste = null, para = []
  const finPara = () => { if (para.length) { html += '<p dir="auto">' + enLigne(echapper(para.join('\n'))).replace(/\n/g, '<br>') + '</p>'; para = [] } }
  const finListe = () => { if (liste) { html += `</${liste}>`; liste = null } }
  for (let i = 0; i < lignes.length; i++) {
    const l = lignes[i]
    if (/^```/.test(l)) {
      finPara(); finListe()
      const code = []
      while (++i < lignes.length && !/^```/.test(lignes[i])) code.push(lignes[i])
      html += '<pre><code>' + echapper(code.join('\n')) + '</code></pre>'
      continue
    }
    const titre = l.match(/^#{1,6}\s+(.*)/)
    const puce = l.match(/^\s*[-*•]\s+(.*)/)
    const num = l.match(/^\s*\d+[.)]\s+(.*)/)
    if (titre) { finPara(); finListe(); html += '<h3 dir="auto">' + enLigne(echapper(titre[1])) + '</h3>' }
    else if (puce || num) {
      finPara()
      const type = puce ? 'ul' : 'ol'
      if (liste !== type) { finListe(); html += `<${type} dir="auto">`; liste = type }
      html += '<li>' + enLigne(echapper((puce || num)[1])) + '</li>'
    } else if (!l.trim()) { finPara(); finListe() }
    else { finListe(); para.push(l) }
  }
  finPara(); finListe()
  return html
}
// texte à lire à voix haute : sans code, sans symboles Markdown
function pourLaVoix(src) {
  let s = src.replace(/```[\s\S]*?```/g, ' ')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/\[([^\]]+)\]\([^)]+\)/g, '$1')
    .replace(/https?:\/\/\S+/g, '')
    .replace(/[*_#>|~]/g, '')
    .replace(/^\s*[-•]\s+/gm, '')
    .replace(/[\u{1F300}-\u{1FAFF}\u{2600}-\u{27BF}]/gu, '')
    .replace(/\n{2,}/g, '. ').replace(/\n/g, ' ').replace(/\s{2,}/g, ' ').trim()
  // tunisien écrit avec des chiffres (3, 7, 9…) : on remplace les chiffres collés aux lettres,
  // sinon la voix les lit comme des nombres ou se met à bégayer
  s = s.replace(/[A-Za-zÀ-ÿ']*[A-Za-zÀ-ÿ][2357-9][A-Za-zÀ-ÿ2357-9']*|[2357-9][A-Za-zÀ-ÿ][A-Za-zÀ-ÿ2357-9']*/g,
    m => m.replace(/2/g, 'a').replace(/3/g, 'a').replace(/5/g, 'kh').replace(/7/g, 'h').replace(/8/g, 'gh').replace(/9/g, 'k'))
  return s.slice(0, 4000)
}

// ---------- voix (Supertonic, dans l'appli Android) ----------
// Chaque lecture a un numéro : une fin « périmée » (lecture coupée) est ignorée, rien ne peut tourner en boucle.
const fileVoix = []
let lectureEnCours = null // { id, bulle, bouton }
let numLecture = 0
function langueVoix(texte) {
  if (/[؀-ۿ]/.test(texte)) return 'ar'
  return langue === 'en' ? 'en' : 'fr'
}
function direSuivant() {
  if (!A || lectureEnCours || !fileVoix.length) return
  const l = fileVoix.shift()
  l.id = ++numLecture
  lectureEnCours = l
  if (l.bulle) l.bulle.classList.add('parle')
  if (l.bouton) l.bouton.classList.add('actif')
  vocalEtat()
  try { A.parler(l.texte, langueVoix(l.texte), l.id) } catch { finLecture(l.id) }
}
function finLecture(id) {
  if (!lectureEnCours || lectureEnCours.id !== id) return // fin d'une lecture déjà coupée : on ignore
  const l = lectureEnCours
  lectureEnCours = null
  if (l.bulle) l.bulle.classList.remove('parle')
  if (l.bouton) l.bouton.classList.remove('actif')
  if (fileVoix.length) direSuivant()
  else vocalApresParole()
}
window.iacodeVoix = (ev) => { if (ev && ev.type === 'fin') finLecture(ev.id) }
function dire(texte, bulle, bouton) {
  if (!A) return
  const propre = pourLaVoix(texte)
  if (!propre) return
  fileVoix.push({ texte: propre, bulle, bouton })
  direSuivant()
}
function taire() {
  fileVoix.length = 0
  const l = lectureEnCours
  lectureEnCours = null
  if (l) { if (l.bulle) l.bulle.classList.remove('parle'); if (l.bouton) l.bouton.classList.remove('actif') }
  if (A) try { A.taire() } catch {}
}
function remplirVoix() {
  const s = $('#choix-voix'); if (!A || !s) return
  const choisie = Number(A.voixChoisie ? A.voixChoisie() : 5)
  s.innerHTML = ''
  for (let i = 0; i < 10; i++) { const o = document.createElement('option'); o.value = i; o.textContent = `${t('voixN')} ${i + 1}`; if (i === choisie) o.selected = true; s.appendChild(o) }
}
$('#choix-voix').onchange = (e) => { if (A) A.choisirVoix(Number(e.target.value)) }
$('#essai-voix').onclick = () => { taire(); dire(t('essai')) }

// ---------- micro ----------
// Deux façons de parler, comme dans les assistants vocaux habituels :
//  - la dictée (🎤 dans la barre) : ta voix devient du texte que tu peux corriger, IA Code répond par écrit ;
//  - le mode vocal (bouton en haut) : tu parles, IA Code répond à voix haute puis t'écoute de nouveau.
let ecoute = false
let modeVocal = false
let vocalAttendReponse = false
const codeMicro = () => ({ fr: 'fr-FR', en: 'en-US', ar: 'ar-SA', tn: 'ar-TN' }[langue] || 'fr-FR')
function ecouter() { if (!A || ecoute) return; taire(); A.ecouter(codeMicro()) }
window.iacodeMicro = (ev) => {
  if (ev.type === 'pret') { ecoute = true }
  else if (ev.type === 'partiel') {
    if (modeVocal) $('#vocal-texte').textContent = ev.texte
    else { zone.value = ev.texte; ajuster() }
  } else if (ev.type === 'final') {
    ecoute = false
    const texte = (ev.texte || '').trim()
    if (modeVocal) {
      $('#vocal-texte').textContent = texte
      if (texte) { zone.value = texte; vocalAttendReponse = true; envoyer(true) }
    } else { zone.value = texte; ajuster(); zone.focus() }
  } else if (ev.type === 'erreur' || ev.type === 'refuse') {
    ecoute = false
    if (ev.type === 'refuse') alert(t('microRefuse'))
  }
  majSaisie(); vocalEtat()
}
$('#micro').onclick = () => { if (!A) return; if (ecoute) A.arreterEcoute(); else ecouter() }

// ---------- mode vocal plein écran ----------
function vocalEtat() {
  if (!modeVocal) return
  const v = $('#vocal')
  const etat = ecoute ? 'ecoute' : lectureEnCours ? 'parle' : (occupe || vocalAttendReponse) ? 'reflechit' : 'repos'
  v.className = 'vocal ' + etat
  $('#vocal-etat').textContent = t({ ecoute: 'vEcoute', parle: 'vParle', reflechit: 'vReflechit', repos: 'vToucher' }[etat])
}
function vocalApresParole() {
  // IA Code a fini de parler et de travailler : on réécoute tout seul
  vocalEtat()
  if (modeVocal && !occupe && !lectureEnCours && !fileVoix.length && !vocalAttendReponse) setTimeout(() => { if (modeVocal && !occupe && !lectureEnCours) ecouter() }, 350)
}
function ouvrirVocal() {
  if (!A) return
  modeVocal = true
  $('#vocal').hidden = false
  $('#vocal-texte').textContent = ''
  vocalEtat()
  if (!occupe) ecouter()
}
function fermerVocal() {
  modeVocal = false; vocalAttendReponse = false
  taire()
  if (ecoute && A) A.arreterEcoute()
  $('#vocal').hidden = true
}
$('#mode-vocal').onclick = ouvrirVocal
$('#vocal-quitter').onclick = fermerVocal
$('#vocal-orbe').onclick = () => {
  if (lectureEnCours) { taire(); ecouter() }          // couper la voix et parler
  else if (ecoute) A.arreterEcoute()                 // j'ai fini de parler
  else if (!occupe) ecouter()                        // parler
}

// ---------- copier, partager, ouvrir une discussion partagée ----------
let toastMinuterie = null
function toast(msg) {
  const el = $('#toast'); el.textContent = msg; el.hidden = false
  clearTimeout(toastMinuterie); toastMinuterie = setTimeout(() => { el.hidden = true }, 1800)
}
async function copier(texte) {
  try { if (A && A.copier) A.copier(texte); else await navigator.clipboard.writeText(texte); toast(t('copie')) } catch { }
}
async function partager() {
  try {
    const r = await fetch('/api/exporter', { headers: { 'X-Jeton': JETON } })
    const d = await r.json()
    const contenu = JSON.stringify(d)
    if (A && A.partager) A.partager(contenu, d.titre || 'Discussion', t('partageTexte')(d.titre || ''))
    else {
      const a = document.createElement('a')
      a.href = URL.createObjectURL(new Blob([contenu], { type: 'application/json' }))
      a.download = (d.titre || 'discussion').replace(/[^\p{L}\p{N} _-]/gu, '').slice(0, 40) + '.iacode'
      a.click()
    }
  } catch (e) { alert(String(e.message || e)) }
}
async function importer(contenu) {
  try { await api('/api/importer', { contenu }); toast(t('importOk')) }
  catch (e) { alert(e.code === 409 ? t('occupe') : t('importKo')) }
}
window.iacodeImporter = (contenu) => importer(contenu)
function iconeBouton(svg, titre, action) {
  const b = document.createElement('button'); b.type = 'button'; b.title = titre; b.setAttribute('aria-label', titre)
  b.innerHTML = svg; b.onclick = (e) => { e.stopPropagation(); action(b) }
  return b
}
const SVG_ECOUTER = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 9v6h4l5 4V5L8 9H4z"/><path d="M16.5 8.5a5 5 0 0 1 0 7"/></svg>'
const SVG_COPIER = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="11" height="11" rx="2"/><path d="M5 15V5a2 2 0 0 1 2-2h8"/></svg>'
const SVG_PARTAGER = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="M8.6 13.5l6.8 4M15.4 6.5l-6.8 4"/></svg>'
function actionsReponse(bulle, texte) {
  const r = creer('div', 'actions-reponse')
  if (A) r.appendChild(iconeBouton(SVG_ECOUTER, t('ecouter'), (b) => {
    const dejaElle = lectureEnCours && lectureEnCours.bulle === bulle
    taire()
    if (!dejaElle) dire(texte, bulle, b)
  }))
  r.appendChild(iconeBouton(SVG_COPIER, t('copier'), () => copier(texte)))
  r.appendChild(iconeBouton(SVG_PARTAGER, t('partager'), () => partager()))
  return r
}

// ---------- pièces jointes ----------
const jointes = [] // { nom, image, etat: 'envoi'|'ok'|'ko', res, apercu }
function majJointes() {
  const box = $('#jointes')
  box.hidden = !jointes.length
  box.innerHTML = ''
  jointes.forEach((j, i) => {
    const d = creer('div', 'jointe' + (j.etat === 'envoi' ? ' envoi' : ''))
    if (j.apercu) { const img = document.createElement('img'); img.src = j.apercu; d.appendChild(img) }
    else d.appendChild(document.createTextNode('📄 ' + j.nom.slice(0, 18)))
    const x = creer('button', 'retirer', '✕'); x.type = 'button'
    x.onclick = () => { jointes.splice(i, 1); majJointes(); majSaisie() }
    d.appendChild(x)
    box.appendChild(d)
  })
  majSaisie()
}
async function joindre(fichiers) {
  $('#menu-joindre').hidden = true
  for (const f of fichiers) {
    const j = { nom: f.name || 'photo.jpg', image: /^image\//.test(f.type), etat: 'envoi', apercu: /^image\//.test(f.type) ? URL.createObjectURL(f) : null }
    jointes.push(j); majJointes()
    try {
      const r = await fetch('/api/fichier?nom=' + encodeURIComponent(j.nom), { method: 'POST', headers: { 'X-Jeton': JETON }, body: f })
      const res = await r.json()
      if (!r.ok) throw new Error(res.erreur || r.status)
      j.res = res; j.etat = 'ok'
    } catch (e) {
      jointes.splice(jointes.indexOf(j), 1)
      alert(t('envoiKo') + ' : ' + e.message)
    }
    majJointes()
  }
}
$('#joindre').onclick = () => { $('#menu-joindre').hidden = !$('#menu-joindre').hidden }
$('#j-photo').onclick = () => $('#in-photo').click()
$('#j-galerie').onclick = () => $('#in-galerie').click()
$('#j-fichier').onclick = () => $('#in-fichier').click()
for (const id of ['#in-photo', '#in-galerie', '#in-fichier']) $(id).onchange = (e) => { joindre([...e.target.files]); e.target.value = '' }

// ---------- blocs « installer » proposés par IA Code ----------
const cartesOuvertes = []
function extraireInstallations(texte) {
  const blocs = []
  const reste = texte.replace(/```installer\s*\n([\s\S]*?)```/g, (_, corps) => {
    const commande = (corps.match(/commande\s*:\s*(.+)/i) || [])[1]
    const pourquoi = (corps.match(/pourquoi\s*:\s*([\s\S]+)/i) || [])[1]
    if (commande) blocs.push({ commande: commande.trim().replace(/^`|`$/g, ''), pourquoi: (pourquoi || '').trim() })
    return ''
  })
  return { reste: reste.trim(), blocs }
}
function carteInstallation(b) {
  const c = creer('div', 'install')
  c.innerHTML = `<div class="titre">🧰 ${echapper(t('besoin'))}</div>
    <div class="pourquoi" dir="auto">${echapper(b.pourquoi)}</div>
    <pre><code>${echapper(b.commande)}</code></pre>
    <div class="boutons"><button class="oui">${echapper(t('installer'))}</button><button class="non">${echapper(t('non'))}</button></div>
    <div class="reponse" hidden></div>`
  const fermer = (txt) => { c.classList.add('fait'); const r = c.querySelector('.reponse'); r.hidden = !txt; r.textContent = txt }
  c.querySelector('.oui').onclick = async () => { try { await api('/api/installer', { commande: b.commande }); fermer(t('accepte')) } catch (e) { erreurApi(e) } }
  c.querySelector('.non').onclick = async () => { try { await api('/api/message', { texte: t('refusMsg')(b.commande) }); fermer(t('refuse')) } catch (e) { erreurApi(e) } }
  c.fermer = fermer
  cartesOuvertes.push(c)
  return c
}

// ---------- affichage des événements ----------
const etapes = new Map()
let journalInstall = null
let enDirect = false // faux pendant la relecture de l'historique
function afficher(ev) {
  switch (ev.t) {
    case 'moi': {
      while (cartesOuvertes.length) { const c = cartesOuvertes.pop(); if (!c.classList.contains('fait')) c.fermer(ev.choix ? t('accepte') : '') }
      const b = creer('div', 'bulle moi'); b.dir = 'auto'
      if (ev.fichiers && ev.fichiers.length) {
        const pj = creer('div', 'pj')
        for (const f of ev.fichiers) {
          if (f.image) { const img = document.createElement('img'); img.loading = 'lazy'; img.src = urlFichier(f.fichier); img.alt = f.nom; pj.appendChild(img) }
          else pj.appendChild(creer('span', 'nomf', '📄 ' + echapper(f.nom)))
        }
        b.appendChild(pj)
      }
      if (ev.texte) b.appendChild(document.createTextNode((ev.voix ? '🎤 ' : '') + ev.texte))
      ajouter(b, true)
      break
    }
    case 'claude': {
      const { reste, blocs } = extraireInstallations(ev.texte)
      if (reste) {
        const b = ajouter(creer('div', 'bulle claude', markdown(reste)))
        b.appendChild(actionsReponse(b, reste))
        if (enDirect && modeVocal) { vocalAttendReponse = false; $('#vocal-texte').textContent = pourLaVoix(reste).slice(0, 400); dire(reste, b) }
      }
      for (const bl of blocs) {
        const carte = ajouter(carteInstallation(bl))
        if (ev.importe) carte.fermer('') // discussion partagée : rien à installer ici
        if (enDirect && modeVocal) dire(bl.pourquoi)
      }
      break
    }
    case 'outil': {
      const d = creer('details', 'etape')
      const nom = (t('outils')[ev.nom]) || ev.nom
      d.innerHTML = `<summary><span class="nom">${ev.nom === 'Bash' ? '⌨️' : ev.nom === 'TodoWrite' ? '📝' : '🔧'} ${echapper(nom)}</span><span class="detail">${echapper((ev.detail || '').split('\n')[0])}</span></summary>`
      if ((ev.detail || '').includes('\n') || (ev.detail || '').length > 40) d.appendChild(creer('pre', '', '<code>' + echapper(ev.detail) + '</code>'))
      etapes.set(ev.id, d); ajouter(d); break
    }
    case 'resultat': {
      const d = etapes.get(ev.id)
      if (!d) break
      d.classList.add(ev.erreur ? 'erreur' : 'ok')
      if (ev.texte && ev.texte.trim()) d.appendChild(creer('pre', '', '<code>' + echapper(ev.texte) + '</code>'))
      break
    }
    case 'fin':
      if (!ev.ok && ev.erreur) ajouter(creer('div', 'info erreur', echapper(ev.erreur)))
      if (enDirect) { vocalAttendReponse = false; vocalApresParole() }
      break
    case 'importee': ajouter(creer('div', 'info', echapper(t('partageDe')(ev.de)))); break
    case 'erreur': ajouter(creer('div', 'info erreur', echapper(ev.texte))); break
    case 'arret': ajouter(creer('div', 'info', echapper(t('arrete')))); break
    case 'install-debut': journalInstall = ajouter(creer('div', 'journal-install', '$ ' + echapper(ev.commande) + '\n')); break
    case 'install-ligne': if (journalInstall) { journalInstall.textContent += ev.texte + '\n'; journalInstall.scrollTop = journalInstall.scrollHeight; enBas() } break
    case 'install-fin': journalInstall = null; ajouter(creer('div', 'info', echapper(ev.ok ? t('installOk') : t('installKo') + ' (' + ev.code + ')'))); break
    case 'etat':
      majOccupe(ev.occupe)
      if (ev.prenom !== undefined && ev.prenom !== prenom) { prenom = ev.prenom || ''; localStorage.setItem('prenom', prenom); appliquerLangue() }
      break
    case 'recharger': location.reload(); break
    case 'eteint': eteint(); break
  }
}
let occupe = false
function majOccupe(o) { occupe = !!o; if (A && A.travaille) A.travaille(occupe); $('#statut').hidden = !occupe; majSaisie(); vocalEtat(); if (!occupe) vocalApresParole() }

// ---------- flux en direct ----------
let dernier = 0, source = null, essai = 0
function connecter() {
  if (!$('#eteint').hidden) return
  if (source) source.close()
  enDirect = false
  source = new EventSource(`/api/evenements?t=${encodeURIComponent(JETON)}&depuis=${dernier}`)
  source.onopen = () => { essai = 0; $('#connexion').hidden = true }
  source.onmessage = (m) => {
    const ev = JSON.parse(m.data)
    if (ev.n) { if (ev.n <= dernier) return; dernier = ev.n }
    if (ev.t === 'etat' && !ev.n) { // fin de la relecture
      afficher(ev); enDirect = true
      if (PREMIER && !sessionStorage.getItem('controleFait') && !ev.occupe) {
        sessionStorage.setItem('controleFait', '1')
        api('/api/message', { texte: t('controle') }).catch(() => {})
      }
      return
    }
    afficher(ev)
  }
  source.onerror = () => {
    if (!source) return
    source.close(); $('#connexion').hidden = false
    setTimeout(connecter, Math.min(1000 * 2 ** essai++, 8000))
  }
}

// ---------- saisie ----------
const zone = $('#texte')
function ajuster() { zone.style.height = 'auto'; zone.style.height = Math.min(zone.scrollHeight, innerHeight * 0.4) + 'px' }
function majSaisie() {
  const aEcrire = zone.value.trim().length > 0 || jointes.length > 0
  $('#stop').hidden = !occupe
  $('#envoyer').hidden = occupe || !(aEcrire || !A)
  $('#micro').hidden = occupe || !A || (aEcrire && !ecoute)
  $('#micro').classList.toggle('ecoute', ecoute)
  $('#envoyer').disabled = jointes.some(j => j.etat === 'envoi')
}
zone.addEventListener('input', () => { ajuster(); majSaisie() })
async function envoyer(parVoix) {
  const texte = zone.value.trim()
  if ((!texte && !jointes.length) || occupe) return
  if (jointes.some(j => j.etat === 'envoi')) return
  const fichiers = jointes.filter(j => j.res).map(j => ({ chemin: j.res.chemin, nom: j.res.nom, image: j.res.image }))
  try {
    await api('/api/message', { texte, fichiers, voix: !!parVoix })
    zone.value = ''; ajuster()
    jointes.length = 0; majJointes()
  } catch (e) { erreurApi(e) }
}
$('#formulaire').addEventListener('submit', (e) => { e.preventDefault(); envoyer(false) })
$('#stop').onclick = () => { taire(); api('/api/stop').catch(() => {}) }
document.querySelectorAll('.idee').forEach(b => { b.onclick = () => { zone.value = b.textContent; envoyer(false) } })

// ---------- discussions (tiroir) ----------
function ouvrirTiroir(o) {
  $('#tiroir').hidden = !o; $('#voile').hidden = !o
  if (o) { chargerListe(); majPilote() }
}
// contrôle du téléphone (service d'accessibilité de l'appli)
function majPilote() {
  const e = $('#pilote-etat'); if (!e || !A || !A.piloteActif) return
  const oui = A.piloteActif()
  e.textContent = '· ' + t(oui ? 'piloteOui' : 'piloteNon'); e.classList.toggle('oui', oui)
}
$('#t-pilote').onclick = () => { if (A && A.pilote) A.pilote(langue) }
$('#t-cle').onclick = () => { if (A && A.cleApi) A.cleApi(langue) }
window.iacodeRetour = () => majPilote()
// notification « IA Code a fini » touchée : ouvrir la bonne discussion
window.iacodeOuvrir = (id) => { if (id) api('/api/ouvrir', { id }).catch(() => {}) }
function quand(ms) {
  const d = new Date(ms), maintenant = new Date()
  const memeJour = d.toDateString() === maintenant.toDateString()
  return memeJour ? d.toLocaleTimeString(langue === 'tn' ? 'fr' : langue, { hour: '2-digit', minute: '2-digit' })
    : d.toLocaleDateString(langue === 'tn' ? 'fr' : langue, { day: 'numeric', month: 'short' })
}
async function chargerListe() {
  const ul = $('#liste')
  try {
    const r = await fetch('/api/discussions', { headers: { 'X-Jeton': JETON } })
    const { courante, liste } = await r.json()
    ul.innerHTML = ''
    for (const c of liste) {
      const li = creer('li', c.id === courante ? 'courante' : '')
      const b = creer('button', 'ouvrir', `<span class="titre" dir="auto">${echapper(c.titre)}</span><span class="date">${echapper(quand(c.maj))}</span>`)
      b.onclick = async () => { if (c.id === courante) return ouvrirTiroir(false); try { taire(); await api('/api/ouvrir', { id: c.id }) } catch (e) { erreurApi(e) } }
      li.appendChild(b)
      if (c.id !== courante) {
        const s = creer('button', 'suppr', '🗑'); s.title = t('supprimer')
        s.onclick = async () => { if (confirm(t('supprimer'))) { await api('/api/supprimer', { id: c.id }).catch(() => {}); chargerListe() } }
        li.appendChild(s)
      }
      ul.appendChild(li)
    }
  } catch {}
}
async function nouvelle() {
  taire()
  try {
    if (occupe) await api('/api/stop')
    for (let i = 0; i < 20 && occupe; i++) await new Promise(r => setTimeout(r, 250))
    await api('/api/nouveau')
    ouvrirTiroir(false)
  } catch (e) { erreurApi(e) }
}
$('#t-importer').onclick = () => $('#in-import').click()
$('#in-import').onchange = async (e) => {
  const f = e.target.files[0]; e.target.value = ''
  if (!f) return
  ouvrirTiroir(false)
  importer(await f.text())
}
$('#menu').onclick = () => ouvrirTiroir(true)
$('#voile').onclick = () => ouvrirTiroir(false)
$('#nouveau').onclick = nouvelle
$('#t-nouveau').onclick = nouvelle
$('#langue').onchange = (e) => {
  choixLangue = e.target.value; localStorage.setItem('langue', choixLangue)
  langue = choixLangue === 'auto' ? langueTelephone() : choixLangue
  appliquerLangue()
}

// ---------- paramètres ----------
function ouvrirParametres(o) {
  $('#parametres').hidden = !o; $('#voile-p').hidden = !o
  if (o) { ouvrirTiroir(false); majPilote() }
}
$('#ouvrir-parametres').onclick = () => ouvrirParametres(true)
$('#fermer-parametres').onclick = () => ouvrirParametres(false)
$('#voile-p').onclick = () => ouvrirParametres(false)

// ---------- couleur de l'interface (choisie par l'utilisateur) ----------
const NUANCES = ['#2fc4b2', '#4f8cff', '#9b7bff', '#ff6fa8', '#4cc46a', '#f2b33d', '#ff6b6b', '#3cc7f0']
function hexVersRvb(h) { const m = /^#?([0-9a-f]{6})$/i.exec(h || ''); if (!m) return null; const n = parseInt(m[1], 16); return [n >> 16, (n >> 8) & 255, n & 255] }
const enHex = (r) => '#' + r.map(x => Math.round(Math.max(0, Math.min(255, x))).toString(16).padStart(2, '0')).join('')
function appliquerCouleur(hex) {
  const c = hexVersRvb(hex) || hexVersRvb(NUANCES[0])
  const melange = (avec, part) => c.map((x, i) => x + (avec[i] - x) * part)
  const lum = (0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]) / 255
  const st = document.documentElement.style
  st.setProperty('--accent', enHex(c))
  st.setProperty('--accent2', enHex(melange([255, 255, 255], 0.45)))
  st.setProperty('--accent-sombre', enHex(melange([0, 0, 0], 0.5)))
  st.setProperty('--sur-accent', lum > 0.55 ? '#0b1014' : '#ffffff')
  st.setProperty('--halo', enHex(c) + '55')
  document.querySelectorAll('.nuance').forEach(b => b.setAttribute('aria-checked', String(b.dataset.c === enHex(c))))
  $('#couleur-perso').value = enHex(c)
}
function choisirCouleur(hex) { localStorage.setItem('couleur', hex); appliquerCouleur(hex) }
for (const c of NUANCES) {
  const b = document.createElement('button')
  b.type = 'button'; b.className = 'nuance'; b.dataset.c = c; b.style.setProperty('--c', c)
  b.setAttribute('role', 'radio'); b.setAttribute('aria-label', c)
  b.onclick = () => choisirCouleur(c)
  $('#nuancier').appendChild(b)
}
$('#couleur-perso').oninput = (e) => choisirCouleur(e.target.value)
appliquerCouleur(localStorage.getItem('couleur') || NUANCES[0])

// ---------- don (lien PayPal du développeur ; caché s'il n'est pas configuré) ----------
const DON = { lien: 'https://www.paypal.com/qrcodes/p2pqrc/XP7HM3FZWJDUN', qr: 'don-qr.png' }
if (/^https:\/\/(www\.)?paypal\.(me|com)\//.test(DON.lien)) {
  $('#bloc-don').hidden = false
  $('#don-lien').href = DON.lien
  const img = $('#don-qr'); img.onload = () => { img.hidden = false }; img.src = DON.qr
}

function eteint() { taire(); if (source) source.close(); source = null; $('#eteint').hidden = false }
$('#eteindre').onclick = async () => {
  if (!confirm(t('confirmeEteindre'))) return
  try { await api('/api/quitter') } catch {}
  eteint()
}

if (!A) document.body.classList.add('sans-appli')
appliquerLangue()
$('#mode-vocal').hidden = !A
majSaisie()
connecter()
