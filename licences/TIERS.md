# Logiciels tiers utilisés par IA Code

IA Code (licence MIT) n'est pas affilié à Anthropic, ni à Supertone, ni à k2-fsa.

| Composant | Où | Licence | Fichier |
|---|---|---|---|
| sherpa-onnx (k2-fsa) — moteur de voix | inclus dans l'APK (`sherpa-onnx-2.0.3.aar`) | Apache-2.0 — Copyright Xiaomi Corporation et contributeurs k2-fsa | `Apache-2.0.txt` |
| ONNX Runtime (Microsoft) — inclus dans sherpa-onnx | inclus dans l'APK | MIT — Copyright Microsoft Corporation | `onnxruntime-MIT.txt` |
| Apache Commons Compress — décompression de la voix | inclus dans l'APK | Apache-2.0 — Copyright The Apache Software Foundation | `Apache-2.0.txt` |
| Modèle de voix Supertonic 3 (Supertone Inc.), version int8 de sherpa-onnx | **pas inclus** : téléchargé au premier usage depuis https://github.com/k2-fsa/sherpa-onnx/releases (tts-models), avec l'accord de l'utilisateur | OpenRAIL-M (BigScience) — https://huggingface.co/Supertone/supertonic-3/blob/main/LICENSE ; l'archive contient aussi un fichier LICENSE MIT de Supertone Inc. | — |
| Claude Code (Anthropic) | **pas inclus** : installé par l'utilisateur lui-même depuis npm (`@anthropic-ai/claude-code-linux-arm64`), jamais modifié | Propriétaire, conditions d'Anthropic — https://code.claude.com/docs/en/legal-and-compliance | — |
| Termux, Node.js, glibc-runner | **pas inclus** : appli et paquets officiels de Termux | leurs propres licences | — |

## Restrictions d'usage du modèle de voix (OpenRAIL-M, annexe A, résumé)
En utilisant la voix de lecture, tu t'engages à ne pas l'utiliser : pour enfreindre la loi ; pour exploiter ou nuire à des mineurs ;
pour de la désinformation destinée à nuire ; pour usurper l'identité de quelqu'un, diffamer ou harceler ; pour publier du contenu
généré sans indiquer qu'il est généré par une machine ; pour du conseil médical ou des décisions automatisées ayant un effet juridique ;
pour discriminer des personnes. Le texte complet de la licence fait foi.
