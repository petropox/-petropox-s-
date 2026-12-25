const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner_123";
const BOB_UID = "bob_other_456";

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

const past = () => new Date(Date.now() - 2000);
const future = () => new Date(Date.now() + 120000);

test("Unauthenticated user is denied across all user collections", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection(`users/${ALICE_UID}/tasks`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/notes`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/events`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/logs`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/messages`).get());
  await assertFails(db.doc(`users/${ALICE_UID}/pending_email/current`).get());
  await assertFails(db.doc(`users/${ALICE_UID}/settings/preferences`).get());
});

test("Cross-user access is strictly denied", async () => {
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = past();

  await assertSucceeds(
    bobDb.doc(`users/${BOB_UID}/tasks/task_1`).set({
      userId: BOB_UID,
      seqId: 1,
      title: "کار محرمانه",
      dueIso: "",
      done: false,
      reminded: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(aliceDb.doc(`users/${BOB_UID}/tasks/task_1`).get());
  await assertFails(aliceDb.collection(`users/${BOB_UID}/tasks`).get());
  await assertFails(aliceDb.doc(`users/${BOB_UID}/tasks/task_1`).update({ done: true, updatedAt: past() }));
  await assertFails(aliceDb.doc(`users/${BOB_UID}/tasks/task_1`).delete());
});

test("Tasks: owner CRUD, partial update, immutable fields, and ghost-field rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/tasks/task_1`).set({
      userId: ALICE_UID,
      seqId: 1,
      title: "تماس با تأمین‌کننده",
      dueIso: "2026-12-26T10:00:00+03:30",
      done: false,
      reminded: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // List query succeeds even with empty or populated collection
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/tasks`).orderBy("seqId", "desc").get());

  // Partial update succeeds
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/tasks/task_1`).update({
      done: true,
      updatedAt: past(),
    })
  );

  // Reject mutating immutable seqId or createdAt
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/tasks/task_1`).update({
      seqId: 99,
      updatedAt: past(),
    })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/tasks/task_1`).update({
      createdAt: past(),
      updatedAt: past(),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/tasks/task_2`).set({
      userId: ALICE_UID,
      seqId: 2,
      title: "آینده نامعتبر",
      dueIso: "",
      done: false,
      reminded: false,
      createdAt: future(),
      updatedAt: past(),
    })
  );

  // Reject @DocumentId 'id' ghost field
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/tasks/task_3`).set({
      id: "task_3",
      userId: ALICE_UID,
      seqId: 3,
      title: "فیلد اضافی",
      dueIso: "",
      done: false,
      reminded: false,
      createdAt: past(),
      updatedAt: past(),
    })
  );

  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/tasks/task_1`).delete());
});

test("Notes, Events, Logs, Messages obey bounds and immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = past();

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/notes/n1`).set({
      userId: ALICE_UID,
      text: "یادداشت آزمایشی",
      createdAt: ts,
    })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/notes/n2`).set({
      userId: ALICE_UID,
      text: "ا".repeat(201),
      createdAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/events/e1`).set({
      userId: ALICE_UID,
      title: "جلسه هفتگی",
      startIso: "2026-12-26T16:00:00+03:30",
      endIso: "2026-12-26T17:00:00+03:30",
      createdAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/logs/l1`).set({
      userId: ALICE_UID,
      message: "انجام شد: تماس با تأمین‌کننده",
      dateKey: "2026-12-25",
      timeLabel: "14:30",
      createdAt: ts,
    })
  );
  await assertFails(aliceDb.doc(`users/${ALICE_UID}/logs/l1`).update({ message: "تغییر" }));

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/messages/m1`).set({
      userId: ALICE_UID,
      role: "assistant",
      text: "سلام! کار ثبت شد.",
      actionSummaries: ["✅ کار #1 ثبت شد"],
      createdAt: ts,
    })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/messages/m2`).set({
      userId: ALICE_UID,
      role: "system",
      text: "نقش نامعتبر",
      actionSummaries: [],
      createdAt: ts,
    })
  );
  await assertFails(aliceDb.doc(`users/${ALICE_UID}/messages/m1`).update({ text: "دستکاری" }));
});

test("Pending email and preferences enforce validation rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = past();

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/pending_email/current`).set({
      userId: ALICE_UID,
      to: "info@example.com",
      subject: "استعلام قیمت",
      body: "سلام، لطفاً لیست قیمت ارسال کنید.",
      createdAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/pending_email/current`).set({
      userId: ALICE_UID,
      to: "sales@example.com",
      subject: "پیگیری",
      body: "متن جدید",
      createdAt: past(),
    })
  );
  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/pending_email/current`).delete());

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/settings/preferences`).set({
      userId: ALICE_UID,
      nextTaskId: 1,
      reportHour: 21,
      macroUrl: "",
      dailyReportEnabled: true,
      updatedAt: ts,
    })
  );
  // Reject non-HTTPS MacroDroid webhook URL
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/settings/preferences`).update({
      macroUrl: "http://insecure.example.com/hook",
      updatedAt: past(),
    })
  );
  // Accept valid HTTPS URL
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/settings/preferences`).update({
      macroUrl: "https://trigger.macrodroid.com/abc123/karpardaz",
      updatedAt: past(),
    })
  );
  // Reject deleting preferences
  await assertFails(aliceDb.doc(`users/${ALICE_UID}/settings/preferences`).delete());
});
