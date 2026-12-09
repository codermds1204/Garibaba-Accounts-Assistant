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

test("Unauthenticated user cannot read or write profiles, entries, daySessions, or auditLogs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("entries").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("daySessions").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("auditLogs").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("entries")
      .doc("e_unauth")
      .set(validEntryPayload(ALICE_UID))
  );
});

test("Owner can track transaction screenshots, payout statements, and editor attribution across all 8 channels", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const profileRef = aliceDb.collection("users").doc(ALICE_UID);
  await assertSucceeds(profileRef.set(validProfilePayload(ALICE_UID)));

  const entriesCol = aliceDb.collection("users").doc(ALICE_UID).collection("entries");
  await assertSucceeds(entriesCol.get());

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
      entriesCol.doc(`ch_${i}`).set(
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

  // Reject invalid documentType
  await assertFails(
    entriesCol
      .doc("bad_doc")
      .set(validEntryPayload(ALICE_UID, { documentType: "UNKNOWN_TYPE" }))
  );

  // Update entry with editor attribution
  await assertSucceeds(
    entriesCol.doc("ch_0").update({
      amount: 1600.0,
      documentType: "PAYOUT_STATEMENT",
      referenceLabel: "STMT-8891",
      lastEditedByName: "Alice Rahman",
      lastEditedByEmail: "alice@garibaba.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(entriesCol.doc("ch_1").delete());
});

test("Start Day and Close Day enforce OPEN->CLOSED lifecycle, operator attribution, and terminal lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const sessionsCol = aliceDb.collection("users").doc(ALICE_UID).collection("daySessions");

  await assertSucceeds(sessionsCol.orderBy("sessionDate", "desc").get());
  await assertFails(
    sessionsCol
      .doc("2026-12-08")
      .set(validDaySessionPayload(ALICE_UID, "2026-12-08", { status: "CLOSED" }))
  );

  await assertSucceeds(
    sessionsCol.doc("2026-12-09").set(validDaySessionPayload(ALICE_UID, "2026-12-09"))
  );

  await assertSucceeds(
    sessionsCol.doc("2026-12-09").update({
      status: "CLOSED",
      closingIncome: 1450.5,
      closingExpense: 320.0,
      expectedClosingBalance: 1630.5,
      actualClosingBalance: 1630.5,
      variance: 0.0,
      closingNote: "Counted drawer matches exact balance",
      closedByName: "Alice Rahman",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal CLOSED state cannot be mutated or deleted
  await assertFails(
    sessionsCol.doc("2026-12-09").update({
      status: "OPEN",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(sessionsCol.doc("2026-12-09").delete());
});

test("Audit Trail requires actor attribution, is immutable, and isolates users", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const logsCol = aliceDb.collection("users").doc(ALICE_UID).collection("auditLogs");

  await assertSucceeds(logsCol.orderBy("createdAt", "desc").get());
  await assertSucceeds(logsCol.doc("log_1").set(validAuditLogPayload(ALICE_UID)));

  // Reject blank actorName or invalid action
  await assertFails(
    logsCol.doc("log_no_actor").set(validAuditLogPayload(ALICE_UID, { actorName: "" }))
  );
  await assertFails(
    logsCol.doc("log_bad").set(validAuditLogPayload(ALICE_UID, { action: "FAKE_ACTION" }))
  );

  // Immutable: even owner cannot edit or delete audit trail
  await assertFails(logsCol.doc("log_1").update({ summary: "Altered history" }));
  await assertFails(logsCol.doc("log_1").delete());

  // Cross-user isolation
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("auditLogs").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("entries").get()
  );
});
