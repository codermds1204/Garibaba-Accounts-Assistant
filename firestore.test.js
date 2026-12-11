const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const PARTNER_1_UID = "partner_sakib_01";
const PARTNER_1_EMAIL = "mohammadsakib1204@gmail.com";
const PARTNER_2_UID = "partner_hamim_02";
const PARTNER_2_EMAIL = "hamimhamimhassanb5@gmail.com";
const EMPLOYEE_UID = "employee_rahat_03";
const EMPLOYEE_EMAIL = "rahat.staff@garibaba.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validEntryPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    entryDate: "2026-12-11",
    type: "INCOME",
    source: "COURIER_COD",
    amount: 1450.5,
    currencyCode: "USD",
    merchantOrNote: "Steadfast Courier COD Settlement",
    origin: "SCREENSHOT",
    documentType: "PAYOUT_STATEMENT",
    referenceLabel: "BATCH-2026-42",
    lastEditedByName: "Sakib",
    lastEditedByEmail: PARTNER_1_EMAIL,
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

function validDaySessionPayload(uid, sessionDate = "2026-12-11", overrides = {}) {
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
    startedByName: "Rahat",
    closedByName: "",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validAttendancePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 5000);
  return {
    userId: uid,
    workDate: "2026-12-11",
    memberName: "Rahat Staff",
    memberEmail: EMPLOYEE_EMAIL,
    role: "EMPLOYEE",
    status: "CLOCKED_IN",
    workspaceNote: "Main Office",
    durationMinutes: 0,
    clockInAt: now,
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
    relatedDate: "2026-12-11",
    actorName: "Sakib",
    actorEmail: PARTNER_1_EMAIL,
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

test("Unauthenticated user cannot read or write settings, entries, daySessions, attendance, or auditLogs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("settings").doc("store_profile").get());
  await assertFails(unauthDb.collection("entries").get());
  await assertFails(unauthDb.collection("daySessions").get());
  await assertFails(unauthDb.collection("attendance").get());
  await assertFails(unauthDb.collection("auditLogs").get());
  await assertFails(
    unauthDb
      .collection("attendance")
      .doc("att_unauth")
      .set(validAttendancePayload(EMPLOYEE_UID))
  );
});

test("Shared team members see and collaborate on global ledger entries and store profile", async () => {
  const sakibDb = testEnv
    .authenticatedContext(PARTNER_1_UID, { email: PARTNER_1_EMAIL })
    .firestore();
  const employeeDb = testEnv
    .authenticatedContext(EMPLOYEE_UID, { email: EMPLOYEE_EMAIL })
    .firestore();

  await assertSucceeds(
    sakibDb
      .collection("settings")
      .doc("store_profile")
      .set(validProfilePayload(PARTNER_1_UID))
  );
  await assertSucceeds(employeeDb.collection("settings").doc("store_profile").get());

  await assertSucceeds(
    sakibDb
      .collection("entries")
      .doc("entry_1")
      .set(validEntryPayload(PARTNER_1_UID))
  );
  const employeeSnap = await assertSucceeds(
    employeeDb.collection("entries").orderBy("entryDate", "desc").get()
  );
  if (employeeSnap.size !== 1) {
    throw new Error(`Expected employee to see 1 shared entry, saw ${employeeSnap.size}`);
  }

  await assertSucceeds(
    employeeDb.collection("entries").doc("entry_1").update({
      amount: 1600.0,
      lastEditedByName: "Rahat Staff",
      lastEditedByEmail: EMPLOYEE_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Cannot spoof creator UID
  await assertFails(
    employeeDb
      .collection("entries")
      .doc("spoof")
      .set(validEntryPayload(PARTNER_1_UID))
  );
});

test("Only authorized partners (Sakib or Hamim) can close the day; employees are blocked", async () => {
  const sakibDb = testEnv
    .authenticatedContext(PARTNER_1_UID, { email: PARTNER_1_EMAIL })
    .firestore();
  const hamimDb = testEnv
    .authenticatedContext(PARTNER_2_UID, { email: PARTNER_2_EMAIL })
    .firestore();
  const employeeDb = testEnv
    .authenticatedContext(EMPLOYEE_UID, { email: EMPLOYEE_EMAIL })
    .firestore();

  // Employee can start the day shift
  await assertSucceeds(
    employeeDb
      .collection("daySessions")
      .doc("2026-12-11")
      .set(validDaySessionPayload(EMPLOYEE_UID, "2026-12-11"))
  );

  // Employee CANNOT close the day
  await assertFails(
    employeeDb.collection("daySessions").doc("2026-12-11").update({
      status: "CLOSED",
      closingIncome: 1200.0,
      closingExpense: 200.0,
      expectedClosingBalance: 1500.0,
      actualClosingBalance: 1500.0,
      variance: 0.0,
      closingNote: "Attempted employee close",
      startedByName: "Rahat",
      closedByName: "Rahat",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Partner 2 (Hamim) CAN close the day
  await assertSucceeds(
    hamimDb.collection("daySessions").doc("2026-12-11").update({
      status: "CLOSED",
      closingIncome: 1200.0,
      closingExpense: 200.0,
      expectedClosingBalance: 1500.0,
      actualClosingBalance: 1500.0,
      variance: 0.0,
      closingNote: "Partner Hamim verified & closed",
      startedByName: "Rahat",
      closedByName: "Hamim",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal lock: neither partner can reopen a CLOSED day
  await assertFails(
    sakibDb.collection("daySessions").doc("2026-12-11").update({
      status: "OPEN",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Partner 1 (Sakib) can also close another open day
  await assertSucceeds(
    sakibDb
      .collection("daySessions")
      .doc("2026-12-12")
      .set(validDaySessionPayload(PARTNER_1_UID, "2026-12-12"))
  );
  await assertSucceeds(
    sakibDb.collection("daySessions").doc("2026-12-12").update({
      status: "CLOSED",
      closingIncome: 800.0,
      closingExpense: 100.0,
      expectedClosingBalance: 1200.0,
      actualClosingBalance: 1200.0,
      variance: 0.0,
      closingNote: "Partner Sakib closed",
      startedByName: "Sakib",
      closedByName: "Sakib",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Partners and employees can clock in and clock out; employees cannot impersonate Partner role or delete shifts", async () => {
  const sakibDb = testEnv
    .authenticatedContext(PARTNER_1_UID, { email: PARTNER_1_EMAIL })
    .firestore();
  const employeeDb = testEnv
    .authenticatedContext(EMPLOYEE_UID, { email: EMPLOYEE_EMAIL })
    .firestore();

  // Employee cannot claim PARTNER role
  await assertFails(
    employeeDb
      .collection("attendance")
      .doc("bad_role")
      .set(validAttendancePayload(EMPLOYEE_UID, { role: "PARTNER" }))
  );

  // Partner clocks in as PARTNER
  await assertSucceeds(
    sakibDb.collection("attendance").doc("att_sakib").set(
      validAttendancePayload(PARTNER_1_UID, {
        memberName: "Sakib",
        memberEmail: PARTNER_1_EMAIL,
        role: "PARTNER",
        workspaceNote: "Head Office",
      })
    )
  );

  // Employee clocks in as EMPLOYEE
  await assertSucceeds(
    employeeDb
      .collection("attendance")
      .doc("att_rahat")
      .set(validAttendancePayload(EMPLOYEE_UID))
  );

  // Everyone sees the full team attendance list (exact Kotlin query)
  const teamSnap = await assertSucceeds(
    sakibDb.collection("attendance").orderBy("clockInAt", "desc").limit(120).get()
  );
  if (teamSnap.size !== 2) {
    throw new Error(`Expected 2 attendance records, saw ${teamSnap.size}`);
  }

  // Employee clocks self out
  await assertSucceeds(
    employeeDb.collection("attendance").doc("att_rahat").update({
      status: "CLOCKED_OUT",
      clockOutAt: new Date(Date.now() - 500),
      durationMinutes: 480,
      workspaceNote: "Main Office · Completed orders",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Employee cannot clock out Partner's shift
  await assertFails(
    employeeDb.collection("attendance").doc("att_sakib").update({
      status: "CLOCKED_OUT",
      clockOutAt: new Date(Date.now() - 400),
      durationMinutes: 120,
      workspaceNote: "Forced",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Attendance records cannot be deleted or modified once CLOCKED_OUT
  await assertFails(sakibDb.collection("attendance").doc("att_rahat").delete());
  await assertFails(
    employeeDb.collection("attendance").doc("att_rahat").update({
      durationMinutes: 600,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Audit Trail accepts CLOCK_IN and CLOCK_OUT actions and remains immutable", async () => {
  const employeeDb = testEnv
    .authenticatedContext(EMPLOYEE_UID, { email: EMPLOYEE_EMAIL })
    .firestore();

  await assertSucceeds(
    employeeDb.collection("auditLogs").doc("log_clock_in").set(
      validAuditLogPayload(EMPLOYEE_UID, {
        action: "CLOCK_IN",
        summary: "Rahat clocked in at Main Office",
        amountDelta: 0,
        actorName: "Rahat Staff",
        actorEmail: EMPLOYEE_EMAIL,
      })
    )
  );
  await assertSucceeds(
    employeeDb.collection("auditLogs").doc("log_clock_out").set(
      validAuditLogPayload(EMPLOYEE_UID, {
        action: "CLOCK_OUT",
        summary: "Rahat clocked out (8h 00m)",
        amountDelta: 0,
        actorName: "Rahat Staff",
        actorEmail: EMPLOYEE_EMAIL,
      })
    )
  );
  await assertFails(
    employeeDb.collection("auditLogs").doc("log_clock_in").delete()
  );
});
