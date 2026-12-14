const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write user profiles, recipes, or pantry items", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Hacker",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("recipes").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("pantry").get());
});

test("Authenticated owner can create and update their own UserProfile while preserving uid and createdAt", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Chef Alice",
      email: "alice@example.com",
      allergies: ["PEANUTS"],
      strictDietaryTags: ["VEGETARIAN"],
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Valid update preserving uid and createdAt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Chef Alice Pro",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt mutation must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Tampered future updatedAt must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cannot list top-level /users collection
  await assertFails(aliceDb.collection("users").get());
});

test("Authenticated owner can CRUD recipes and pantry items matching Kotlin payloads; cross-user access is denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("recipes").doc("rec_1").set({
      userId: ALICE_UID,
      title: "Herb Roasted Salmon",
      subtitle: "Crispy dill fillet",
      cuisine: "Mediterranean",
      mealType: "DINNER",
      cookMinutes: 18,
      prepMinutes: 10,
      defaultServings: 2,
      aiGenerated: true,
      threeDModelAssetRef: "dish_glb_herb_salmon_v1",
      ingredientsSummary: "Salmon, Lemon, Dill",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject extra @DocumentId 'id' key on fresh create
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("recipes").doc("rec_bad").set({
      id: "rec_bad",
      userId: ALICE_UID,
      title: "Invalid Extra Key",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Pantry item create & list
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("pantry").doc("item_1").set({
      userId: ALICE_UID,
      name: "Roma Tomato",
      storageLocation: "Fridge",
      quantityLabel: "4 pcs",
      freshnessLabel: "Fresh",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("recipes").orderBy("updatedAt", "desc").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("pantry").orderBy("updatedAt", "desc").get()
  );

  // Cross-user isolation checks
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("recipes").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("pantry").doc("item_1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("recipes").doc("rec_1").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
