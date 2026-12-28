const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_gilla";
const BOB_UID = "bob_gilla";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function sampleProfile(uid, ts) {
  return {
    userId: uid,
    displayName: "GillaPro",
    coins: 120,
    ownedSkins: ["plastic_glossy"],
    ownedHats: ["none"],
    ownedTools: ["none", "flashlight"],
    equippedSkin: "plastic_glossy",
    equippedHat: "none",
    equippedTool: "flashlight",
    controlMode: "MOBILE_DUAL",
    graphicsQuality: "MEDIUM",
    joystickScale: 1.0,
    joystickSensitivity: 1.0,
    joystickReach: 1.0,
    wallsBuiltTotal: 0,
    monstersStunnedTotal: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Usuário não autenticado é bloqueado em todas as coleções", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("rooms").where("visibility", "==", "public").get());
  await assertFails(db.collection("users").doc(ALICE_UID).set(sampleProfile(ALICE_UID, new Date(Date.now() - 1000))));
});

test("Perfil de usuário: dono cria/atualiza; outro usuário é bloqueado", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(sampleProfile(ALICE_UID, created)));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      coins: 180,
      equippedSkin: "plastic_glossy",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Não pode alterar createdAt ou injetar campo fantasma
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      adminOverride: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob não lê nem edita perfil de Alice
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ coins: 0, updatedAt: new Date(Date.now() - 500) }));
});

test("Salas públicas cross-play, sincronização de jogador e paredes defensivas", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("rooms").doc("FLORESTA-01").set({
      ownerId: ALICE_UID,
      name: "Floresta Esmeralda",
      code: "FLORESTA-01",
      visibility: "public",
      memberUids: [ALICE_UID],
      vrCount: 0,
      mobileCount: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Consulta alinhada às regras (public)
  await assertSucceeds(bobDb.collection("rooms").where("visibility", "==", "public").get());
  // Consulta sem filtro deve falhar
  await assertFails(bobDb.collection("rooms").get());

  // Bob publica seu próprio estado de jogador na sala pública
  await assertSucceeds(
    bobDb.collection("rooms").doc("FLORESTA-01").collection("players").doc(BOB_UID).set({
      userId: BOB_UID,
      roomId: "FLORESTA-01",
      visibility: "public",
      displayName: "BobVR",
      controlMode: "VR_OPENXR",
      skin: "robot_metal",
      hat: "vr_visor",
      tool: "build_hammer",
      flashlightOn: true,
      posX: 1.5, posY: 2.0, posZ: -1.0,
      velX: 0.0, velY: 0.0, velZ: 0.0,
      yaw: 0.4, pitch: -0.1,
      leftHandX: 1.0, leftHandY: 1.6, leftHandZ: -1.4,
      rightHandX: 2.0, rightHandY: 1.6, rightHandZ: -1.4,
      animState: "IDLE",
      biome: "EMERALD_FOREST",
      hp: 100,
      updatedAt: ts,
    })
  );

  // Alice não pode falsificar a posição de Bob
  await assertFails(
    aliceDb.collection("rooms").doc("FLORESTA-01").collection("players").doc(BOB_UID).update({
      posX: 99,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob constrói parede defensiva
  await assertSucceeds(
    bobDb.collection("rooms").doc("FLORESTA-01").collection("walls").doc("wall_1").set({
      ownerId: BOB_UID,
      roomId: "FLORESTA-01",
      visibility: "public",
      posX: 2.0, posY: 1.0, posZ: -3.0,
      hp: 100,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Listagem alinhada de jogadores e paredes públicas
  await assertSucceeds(
    aliceDb.collection("rooms").doc("FLORESTA-01").collection("players").where("visibility", "==", "public").get()
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc("FLORESTA-01").collection("walls").where("visibility", "==", "public").get()
  );
});
