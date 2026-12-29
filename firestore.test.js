const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_admin_01";
const BOB_UID = "bob_teacher_02";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

function nowPast() {
  return new Date(Date.now() - 2000);
}

test("Unauthenticated users cannot read or write any workspace document", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("students").get());
  await assertFails(
    db.collection("users").doc(ALICE_UID).collection("students").doc("s1").set({
      userId: ALICE_UID,
      studentId: "ARB-2026-001",
      omrRollNumber: "80001",
      fullName: "Unauth Student",
      grade: "Grade 8",
      section: "A",
      gender: "Male",
      createdAt: nowPast(),
      updatedAt: nowPast(),
    })
  );
});

test("Owner can create and update user profile; cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = nowPast();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Ibsa Fatana",
      email: "ibsa@example.com",
      activeRole: "SYSTEM_ADMIN",
      schoolName: "Arabsa Primary & Middle School",
      academicYear: "2026/27",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activeRole: "EXAM_ADMIN",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      activeRole: "TEACHER",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Reject listing /users collection
  await assertFails(aliceDb.collection("users").get());
  // Reject extra shadow field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Students CRUD respects ownership, schema, and rejects @DocumentId id field", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = nowPast();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("students").doc("std_1").set({
      userId: ALICE_UID,
      studentId: "ARB-2026-101",
      omrRollNumber: "80101",
      fullName: "Selamawit Girma",
      grade: "Grade 8",
      section: "A",
      gender: "Female",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // List empty or populated owner subcollection succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("students").get()
  );

  // Partial update preserves createdAt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("students").doc("std_1").update({
      section: "B",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt tamper
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("students").doc("std_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject extra `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("students").doc("std_2").set({
      id: "std_2",
      userId: ALICE_UID,
      studentId: "ARB-2026-102",
      omrRollNumber: "80102",
      fullName: "Invalid Field",
      grade: "Grade 8",
      section: "A",
      gender: "Male",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("students").doc("std_3").set({
      userId: ALICE_UID,
      studentId: "ARB-2026-103",
      omrRollNumber: "80103",
      fullName: "Future Student",
      grade: "Grade 8",
      section: "A",
      gender: "Male",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("students").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("students").doc("std_1").delete()
  );
});

test("Exams and ExamResults enforce parent existence and valid schema", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = nowPast();

  // Create student and exam first
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("students").doc("std_1").set({
      userId: ALICE_UID,
      studentId: "ARB-2026-101",
      omrRollNumber: "80101",
      fullName: "Abebe Bikila",
      grade: "Grade 8",
      section: "A",
      gender: "Male",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("exams").doc("exam_1").set({
      userId: ALICE_UID,
      title: "Mathematics Mid-Term",
      subject: "Mathematics",
      grade: "Grade 8",
      section: "All",
      questionCount: 5,
      status: "ACTIVE",
      examDate: "2026-12-28",
      totalMarks: 7.5,
      answerKey: {
        "1": { ans: "A", mark: 1.0 },
        "2": { ans: "C", mark: 2.0 },
        "3": { ans: "B", mark: 1.5 },
        "4": { ans: "D", mark: 1.0 },
        "5": { ans: "A", mark: 2.0 },
      },
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Result referencing missing exam fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("results").doc("res_bad").set({
      userId: ALICE_UID,
      examId: "missing_exam",
      studentDocId: "std_1",
      studentId: "ARB-2026-101",
      studentName: "Abebe Bikila",
      omrRollNumber: "80101",
      grade: "Grade 8",
      section: "A",
      answers: { "1": "A" },
      flaggedQuestions: [],
      correctCount: 1,
      incorrectCount: 0,
      blankCount: 0,
      multiCount: 0,
      obtainedMarks: 1.0,
      totalMarks: 7.5,
      percentage: 13.3,
      gradeBand: "Needs Support",
      verified: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Valid result referencing existing exam and student succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("results").doc("res_1").set({
      userId: ALICE_UID,
      examId: "exam_1",
      studentDocId: "std_1",
      studentId: "ARB-2026-101",
      studentName: "Abebe Bikila",
      omrRollNumber: "80101",
      grade: "Grade 8",
      section: "A",
      answers: { "1": "A", "2": "C", "3": "BLANK", "4": "D", "5": "MULTI" },
      flaggedQuestions: [3, 5],
      correctCount: 3,
      incorrectCount: 0,
      blankCount: 1,
      multiCount: 1,
      obtainedMarks: 4.0,
      totalMarks: 7.5,
      percentage: 53.3,
      gradeBand: "Satisfactory",
      verified: true,
      confidenceNote: "Sheet clear; Q3 blank and Q5 double-marked.",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Activity log is append-only (update denied)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("activityLogs").doc("log_1").set({
      userId: ALICE_UID,
      actorRole: "OMR Operator",
      action: "OMR Sheet Scored",
      details: "Scored ARB-2026-101 on Mathematics Mid-Term: 4/7.5",
      createdAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("activityLogs").doc("log_1").update({
      details: "Tampered log",
    })
  );
});
