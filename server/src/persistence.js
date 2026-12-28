import fs from 'node:fs';
import path from 'node:path';
import { SERVER_CONFIG } from './config.js';

/**
 * Adaptador de persistência com gravação atômica em disco JSON.
 * Pode ser substituído em produção por Firestore, PostgreSQL ou Redis
 * mantendo a mesma interface assíncrona (getProfile / saveProfile / buyItem).
 */
export class PlayerPersistenceStore {
  constructor(dataDir = path.resolve(process.cwd(), 'data')) {
    this.dataDir = dataDir;
    this.filePath = path.join(dataDir, 'players.json');
    this.profiles = new Map();
    this._load();
  }

  _load() {
    try {
      if (fs.existsSync(this.filePath)) {
        const raw = JSON.parse(fs.readFileSync(this.filePath, 'utf8'));
        for (const [id, profile] of Object.entries(raw)) {
          this.profiles.set(id, profile);
        }
      }
    } catch (err) {
      console.warn('[Persistence] Falha ao carregar players.json, iniciando vazio:', err.message);
    }
  }

  _flush() {
    try {
      fs.mkdirSync(this.dataDir, { recursive: true });
      const tmpPath = `${this.filePath}.tmp`;
      const payload = Object.fromEntries(this.profiles.entries());
      fs.writeFileSync(tmpPath, JSON.stringify(payload, null, 2), 'utf8');
      fs.renameSync(tmpPath, this.filePath);
    } catch (err) {
      console.warn('[Persistence] Erro ao salvar players.json:', err.message);
    }
  }

  getOrCreateProfile(playerId, fallbackName = 'Gilla') {
    if (!this.profiles.has(playerId)) {
      const created = {
        playerId,
        displayName: fallbackName,
        coins: SERVER_CONFIG.economy.startingCoins,
        ownedSkins: ['plastic_glossy'],
        ownedHats: ['none'],
        ownedTools: ['none', 'flashlight'],
        equippedSkin: 'plastic_glossy',
        equippedHat: 'none',
        equippedTool: 'flashlight',
        wallsBuiltTotal: 0,
        monstersStunnedTotal: 0,
        updatedAtMs: Date.now(),
      };
      this.profiles.set(playerId, created);
      this._flush();
    }
    return this.profiles.get(playerId);
  }

  addCoins(playerId, amount) {
    const profile = this.getOrCreateProfile(playerId);
    if (amount <= 0) return profile;
    profile.coins += Math.floor(amount);
    profile.updatedAtMs = Date.now();
    this._flush();
    return profile;
  }

  spendCoins(playerId, amount) {
    const profile = this.getOrCreateProfile(playerId);
    if (amount < 0 || profile.coins < amount) {
      return { ok: false, error: 'INSUFFICIENT_COINS', coins: profile.coins };
    }
    profile.coins -= amount;
    profile.updatedAtMs = Date.now();
    this._flush();
    return { ok: true, profile };
  }

  purchaseItem(playerId, category, itemId) {
    const profile = this.getOrCreateProfile(playerId);
    const catalogMap = SERVER_CONFIG.shopCatalog[category];
    if (!catalogMap || !(itemId in catalogMap)) {
      return { ok: false, error: 'UNKNOWN_ITEM' };
    }

    const ownedKey =
      category === 'skins' ? 'ownedSkins' : category === 'hats' ? 'ownedHats' : 'ownedTools';
    if (profile[ownedKey].includes(itemId)) {
      return { ok: true, alreadyOwned: true, profile };
    }

    const cost = catalogMap[itemId];
    if (profile.coins < cost) {
      return { ok: false, error: 'INSUFFICIENT_COINS', required: cost, coins: profile.coins };
    }

    profile.coins -= cost;
    profile[ownedKey].push(itemId);
    profile.updatedAtMs = Date.now();
    this._flush();
    return { ok: true, profile };
  }
}
