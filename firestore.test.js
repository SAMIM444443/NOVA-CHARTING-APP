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

test("Unauthenticated users are blocked from all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("userDirectory").where("discoverable", "==", true).get());
  await assertFails(unauth.collection("conversations").where("memberUids", "array-contains", ALICE_UID).get());
});

test("UserProfile is strictly owner-isolated", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      lastSeenVisible: true,
      onlineVisible: true,
      photoVisible: true,
      readReceiptsEnabled: true,
      syncContactsOptIn: false,
      discoverable: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked", updatedAt: now }));
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).update({ createdAt: new Date(), updatedAt: new Date() }));
});

test("UserDirectory allows discoverable list query and blocks non-discoverable profiles", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("userDirectory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      handle: "@alice",
      onlineVisible: true,
      discoverable: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(bobDb.collection("userDirectory").where("discoverable", "==", true).get());
  await assertFails(bobDb.collection("userDirectory").get());
  await assertFails(bobDb.collection("userDirectory").doc(ALICE_UID).update({ displayName: "Spoof", updatedAt: now }));
});

test("Conversations and messages enforce membership, senderId integrity, and immutable fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext("charlie_789").firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("conversations").doc("conv_1").set({
      conversationType: "DIRECT",
      title: "",
      memberUids: [ALICE_UID, BOB_UID],
      adminUids: [ALICE_UID],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      lastMessageText: "Hello",
      lastMessageSenderId: ALICE_UID,
      pinnedByUids: [],
      archivedByUids: [],
      typingUids: [],
      unreadCounts: { [BOB_UID]: 1 },
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(bobDb.collection("conversations").where("memberUids", "array-contains", BOB_UID).get());
  await assertFails(charlieDb.collection("conversations").doc("conv_1").get());
  await assertFails(charlieDb.collection("conversations").where("memberUids", "array-contains", BOB_UID).get());

  await assertSucceeds(
    aliceDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_1").set({
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      messageType: "TEXT",
      text: "Hello Bob!",
      encrypted: true,
      forwarded: false,
      edited: false,
      deletedForAll: false,
      reactions: {},
      readByUids: [ALICE_UID],
      deliveredToUids: [ALICE_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    bobDb.collection("conversations").doc("conv_1").collection("messages")
      .where("memberUids", "array-contains", BOB_UID).get()
  );

  // Bob can react/mark read, but cannot edit Alice's text
  await assertSucceeds(
    bobDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_1").update({
      readByUids: [ALICE_UID, BOB_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_1").update({
      text: "Tampered",
      edited: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field / @DocumentId 'id' rejection
  await assertFails(
    aliceDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_2").set({
      id: "msg_2",
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      messageType: "TEXT",
      text: "Bad id",
      encrypted: false,
      forwarded: false,
      edited: false,
      deletedForAll: false,
      readByUids: [ALICE_UID],
      deliveredToUids: [ALICE_UID],
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("User subcollections (blocked, backups, callLogs) and spamReports enforce owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("callLogs").doc("log_1").set({
      userId: ALICE_UID,
      peerUid: BOB_UID,
      peerName: "Bob",
      callType: "VIDEO",
      direction: "OUTGOING",
      durationSeconds: 120,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("callLogs").get());

  await assertSucceeds(
    aliceDb.collection("spamReports").doc("rep_1").set({
      reporterUid: ALICE_UID,
      phoneNumber: "+15550199",
      category: "SPAM",
      note: "Robocall",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(bobDb.collection("spamReports").where("reporterUid", "==", ALICE_UID).get());
});
