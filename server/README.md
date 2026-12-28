# Gilla Primo — Servidor Multiplayer Autoritativo (Node.js)

Servidor autoritativo em tempo real (60 Hz física / 20 Hz snapshots) projetado para **cross-play real entre Android Mobile (Dual Hand Joysticks e Convencional) e OpenXR VR**.

## Arquitetura

- `src/index.js`: Servidor HTTP (`/health`, `/rooms`, `/api/physics-config`) + WebSocket (`/ws`).
- `src/handPhysics.js`: Simulação autoritativa **baseada exclusivamente na física das mãos** (estilo Gorilla Tag). O servidor **nunca** aceita posição do corpo enviada pelo cliente — apenas alvos locais de mão, rotação da cabeça e estado de garra. Valida alcance máximo do braço, velocidade máxima da mão, rate limit e calcula IK analítico de 2 ossos para sincronizar cotovelos e animações procedurais.
- `src/worldColliders.js`: Mapa gigante multi-bioma compartilhado (Floresta, Montanhas, Rio/Lago, Cachoeira, Cavernas, Vilarejo Abandonado, Instalação Misteriosa e Área Secreta Flutuante), moedas com respawn e paredes defensivas dinâmicas.
- `src/monsters.js`: IA autoritativa de monstros (`PATROL → CHASE → ATTACK → STUNNED → RETURN`), golpe em paredes defensivas e knockback físico.
- `src/rooms.js`: Salas cross-play com loop fixo de 60 Hz, snapshots a 20 Hz e ring buffer de lag compensation.
- `src/persistence.js`: Persistência atômica JSON (`data/players.json`) com adaptador desacoplado pronto para Firestore / PostgreSQL / Redis.
- `src/protocol.js`: Validação estrita contra `NaN`, `Infinity`, payloads malformados e spoofing de skins/ferramentas.

## Interpolação Suave nos Clientes (Android e VR)

Cada snapshot envia `serverTimeMs`, `interpDelayMs` (padrão `100 ms`), `ack` (último `seq` validado), posição, velocidade, mãos (`lh`, `rh`), cotovelos (`le`, `re`) e estado de animação (`an`).

- **Jogadores remotos:** renderizar em `renderTime = estimatedServerTime - interpDelayMs`, interpolando linearmente (`lerp`) posição, mãos e cotovelos entre o snapshot anterior `A` e o posterior `B`, e `slerp/lerpAngle` para `yw`/`pt`.
- **Jogador local:** predição local com os mesmos parâmetros de `/api/physics-config` e reconciliação suave sempre que o `ack` do servidor divergir acima de `0.15 m`.

## Como Iniciar o Servidor

```bash
cd server
npm install
npm start
```

Para executar a suíte de testes da física autoritativa e anti-cheat:

```bash
cd server
npm test
```

## Endpoints

- `GET /health` — status e taxa de ticks.
- `GET /rooms` — lista salas cross-play ativas (Mobile + VR).
- `GET /api/physics-config` — constantes físicas exatas para sincronizar com o cliente.
- `WS /ws` — conexão em tempo real (`JOIN`, `HAND_INPUT`, `BUILD_WALL`, `STUN_PULSE`, `BUY_ITEM`, `EQUIP_LOADOUT`, `PING`).
