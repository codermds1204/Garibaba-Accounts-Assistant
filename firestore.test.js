const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_store_01";
const BOB_UID = "bob_store_02";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validEntryPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    entryDate: "2026-12-09",
    type: "INCOME",
    source: "COURIER_COD",
    amount: 1450.5,
    currencyCode: "USD",
    merchantOrNote: "Steadfast Courier COD Settlement",
    origin: "SCREENSHOT",
    documentType: "PAYOUT_STATEMENT",
    referenceLabel: "BATCH-2026-42",
    lastEditedByName: "Alice Rahman",
    lastEditedByEmail: "alice@garibaba.com",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validProfilePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    businessName: "Garibaba Finance",
    defaultCurrency: "USD",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validDaySessionPayload(uid, sessionDate = "2026-12-09", overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    sessionDate,
    status: "OPEN",
    openingBalance: 500.0,
    closingIncome: 0.0,
    closingExpense: 0.0,
    expectedClosingBalance: 500.0,
    actualClosingBalance: 0.0,
    variance: 0.0,
    currencyCode: "USD",
    openingNote: "Morning cash drawer",
    closingNote: "",
    startedByName: "Alice Rahman",
    closedByName: "",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validAuditLogPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    action: "ENTRY_UPDATED",
    summary: "Updated Courier COD from $1,450.50 to $1,600.00",
    amountDelta: 149.5,
    currencyCode: "USD",
    relatedDate: "2026-12-09",
    actorName: "Alice Rahman",
    actorEmail: "alice@garibaba.com",
    createdAt: now,
    ...overrides,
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write global settings, entries, daySessions, or auditLogs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("settings").doc("store_profile").get());
  await assertFails(unauthDb.collection("entries").get());
  await assertFails(unauthDb.collection("daySessions").get());
  await assertFails(unauthDb.collection("auditLogs").get());
  await assertFails(
    unauthDb.collection("entries").doc("e_unauth").set(validEntryPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb
      .collection("settings")
      .doc("store_profile")
      .set(validProfilePayload(ALICE_UID))
  );
});

test("Shared users see and collaborate on the same global ledger entries and store profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Alice initializes shared store profile; Bob reads and updates it
  await assertSucceeds(
    aliceDb.collection("settings").doc("store_profile").set(validProfilePayload(ALICE_UID))
  );
  await assertSucceeds(bobDb.collection("settings").doc("store_profile").get());
  await assertSucceeds(
    bobDb.collection("settings").doc("store_profile").update({
      businessName: "Garibaba Flagship",
      defaultCurrency: "BDT",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Cannot delete shared store profile or tamper creator userId
  await assertFails(bobDb.collection("settings").doc("store_profile").delete());
  await assertFails(
    bobDb.collection("settings").doc("store_profile").update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice creates entries across all 8 channels in top-level /entries
  const docTypes = ["RECEIPT_SCREENSHOT", "PAYOUT_STATEMENT", "MANUAL_RECORD"];
  const allChannels = [
    ["INCOME", "ONLINE_SALES"],
    ["INCOME", "COURIER_COD"],
    ["INCOME", "IN_SHOP_SALES"],
    ["EXPENSE", "VENDOR_PAYMENTS"],
    ["EXPENSE", "META_ADS"],
    ["EXPENSE", "DELIVERY_INTEGRATION"],
    ["EXPENSE", "INSTALLATION_CHARGES"],
    ["EXPENSE", "PARTNER_WITHDRAWALS"],
  ];

  for (let i = 0; i < allChannels.length; i++) {
    const [type, source] = allChannels[i];
    await assertSucceeds(
      aliceDb.collection("entries").doc(`ch_${i}`).set(
        validEntryPayload(ALICE_UID, {
          type,
          source,
          amount: 100 + i,
          documentType: docTypes[i % docTypes.length],
          referenceLabel: `REF-${1000 + i}`,
        })
      )
    );
  }

  // Bob runs exact Kotlin global query (no userId filter) and sees all of Alice's entries
  const bobSnapshot = await assertSucceeds(
    bobDb.collection("entries").orderBy("entryDate", "desc").get()
  );
  if (bobSnapshot.size !== 8) {
    throw new Error(`Expected Bob to see 8 shared entries, saw ${bobSnapshot.size}`);
  }

  // Bob can edit Alice's entry while updating lastEditedBy attribution (preserving original userId)
  await assertSucceeds(
    bobDb.collection("entries").doc("ch_0").update({
      amount: 1600.0,
      documentType: "PAYOUT_STATEMENT",
      referenceLabel: "STMT-8891",
      lastEditedByName: "Bob Hasan",
      lastEditedByEmail: "bob@garibaba.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob cannot spoof Alice's userId on create or alter immutable creator userId on update
  await assertFails(
    bobDb.collection("entries").doc("spoof_entry").set(validEntryPayload(ALICE_UID))
  );
  await assertFails(
    bobDb.collection("entries").doc("ch_0").update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Reject invalid documentType
  await assertFails(
    bobDb
      .collection("entries")
      .doc("bad_doc")
      .set(validEntryPayload(BOB_UID, { documentType: "UNKNOWN_TYPE" }))
  );

  // Bob can delete a shared entry
  await assertSucceeds(bobDb.collection("entries").doc("ch_1").delete());
});

test("Shared Start Day and Close Day allow team handoff with OPEN->CLOSED terminal lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Cannot create directly as CLOSED
  await assertFails(
    aliceDb
      .collection("daySessions")
      .doc("2026-12-08")
      .set(validDaySessionPayload(ALICE_UID, "2026-12-08", { status: "CLOSED" }))
  );

  // Alice starts the day
  await assertSucceeds(
    aliceDb
      .collection("daySessions")
      .doc("2026-12-09")
      .set(validDaySessionPayload(ALICE_UID, "2026-12-09"))
  );

  // Bob lists shared daySessions (exact Kotlin query) and closes the day Alice started
  await assertSucceeds(
    bobDb.collection("daySessions").orderBy("sessionDate", "desc").get()
  );
  await assertSucceeds(
    bobDb.collection("daySessions").doc("2026-12-09").update({
      status: "CLOSED",
      closingIncome: 1450.5,
      closingExpense: 320.0,
      expectedClosingBalance: 1630.5,
      actualClosingBalance: 1630.5,
      variance: 0.0,
      closingNote: "Evening shift verified drawer",
      startedByName: "Alice Rahman",
      closedByName: "Bob Hasan",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal CLOSED state cannot be reopened or deleted by anyone
  await assertFails(
    aliceDb.collection("daySessions").doc("2026-12-09").update({
      status: "OPEN",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("daySessions").doc("2026-12-09").delete());
});

test("Global Audit Trail is visible to all shared users, prevents UID spoofing, and is immutable", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("auditLogs").doc("log_alice").set(validAuditLogPayload(ALICE_UID))
  );
  await assertSucceeds(
    bobDb.collection("auditLogs").doc("log_bob").set(
      validAuditLogPayload(BOB_UID, {
        actorName: "Bob Hasan",
        actorEmail: "bob@garibaba.com",
      })
    )
  );

  // Both Alice and Bob see the combined global audit trail (exact Kotlin query)
  const bobLogs = await assertSucceeds(
    bobDb.collection("auditLogs").orderBy("createdAt", "desc").limit(150).get()
  );
  if (bobLogs.size !== 2) {
    throw new Error(`Expected Bob to see 2 global audit logs, saw ${bobLogs.size}`);
  }

  // Reject spoofing another user's UID, blank actorName, or invalid action
  await assertFails(
    bobDb.collection("auditLogs").doc("log_spoof").set(validAuditLogPayload(ALICE_UID))
  );
  await assertFails(
    aliceDb
      .collection("auditLogs")
      .doc("log_no_actor")
      .set(validAuditLogPayload(ALICE_UID, { actorName: "" }))
  );
  await assertFails(
    aliceDb
      .collection("auditLogs")
      .doc("log_bad")
      .set(validAuditLogPayload(ALICE_UID, { action: "FAKE_ACTION" }))
  );

  // Immutable: nobody can edit or delete audit trail entries
  await assertFails(
    aliceDb.collection("auditLogs").doc("log_alice").update({ summary: "Altered history" })
  );
  await assertFails(bobDb.collection("auditLogs").doc("log_alice").delete());
});
