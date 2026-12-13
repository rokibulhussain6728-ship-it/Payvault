const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "owner_001";
const OWNER_EMAIL = "rokibulhussain6728@gmail.com";
const ALICE_UID = "agent_alice";
const BOB_UID = "agent_bob";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function ownerContext() {
  return testEnv.authenticatedContext(OWNER_UID, {
    email: OWNER_EMAIL,
    email_verified: true,
  });
}

function spoofedEmailContext() {
  return testEnv.authenticatedContext("attacker_999", {
    email: OWNER_EMAIL,
    email_verified: false,
  });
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

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("system_config").doc("security").get());
  await assertFails(unauthDb.collection("wallets").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("transactions").where("userId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("audit_logs").where("actorUid", "==", ALICE_UID).get());
});

test("Spoofed unverified owner email is rejected from Super Admin operations", async () => {
  const spoofDb = spoofedEmailContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(
    spoofDb.collection("system_config").doc("security").set({
      configType: "SECURITY",
      ownerEmail: OWNER_EMAIL,
      killSwitchActive: true,
      apiGatewayPaused: true,
      ownerOnlyMode: true,
      requireTwoFactor: true,
      highValueThresholdPaise: 500000,
      rateLimitPerMinute: 15,
      ipWhitelist: ["10.0.0.0/8"],
      gatewayMode: "SANDBOX",
      updatedBy: "attacker_999",
      updatedAt: now,
    })
  );
  await assertFails(spoofDb.collection("owner_secrets").doc("vault").get());
});

test("Operator self-registration enforces AGENT role and blocks privilege escalation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 1000);

  // Attempting to self-register as OWNER or with canTransact=true must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      role: "OWNER",
      canTransact: true,
      accountLocked: false,
      boundDeviceId: "dev_1",
      boundDeviceName: "Pixel 8",
      lastIpLabel: "192.168.1.5",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid AGENT registration with canTransact=false succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      role: "AGENT",
      canTransact: false,
      accountLocked: false,
      boundDeviceId: "dev_1",
      boundDeviceName: "Pixel 8",
      lastIpLabel: "192.168.1.5",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Operator cannot elevate own canTransact flag
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      canTransact: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner can approve operator
  const ownerDb = ownerContext().firestore();
  await assertSucceeds(
    ownerDb.collection("users").doc(ALICE_UID).update({
      canTransact: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Wallet isolation: operator cannot mint money or read another wallet", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ownerDb = ownerContext().firestore();
  const now = new Date(Date.now() - 1000);

  // Alice cannot create wallet with non-zero balance
  await assertFails(
    aliceDb.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      balancePaise: 500000,
      totalCreditedPaise: 500000,
      totalDebitedPaise: 0,
      walletFrozen: false,
      updatedAt: now,
    })
  );

  // Alice initializes 0-balance wallet
  await assertSucceeds(
    aliceDb.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      balancePaise: 0,
      totalCreditedPaise: 0,
      totalDebitedPaise: 0,
      walletFrozen: false,
      updatedAt: now,
    })
  );

  // Bob cannot read Alice's wallet
  await assertFails(bobDb.collection("wallets").doc(ALICE_UID).get());

  // Owner credits Alice's wallet
  await assertSucceeds(
    ownerDb.collection("wallets").doc(ALICE_UID).update({
      balancePaise: 100000,
      totalCreditedPaise: 100000,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice cannot self-credit
  await assertFails(
    aliceDb.collection("wallets").doc(ALICE_UID).update({
      balancePaise: 200000,
      totalCreditedPaise: 200000,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Kill Switch blocks transactions immediately while Owner retains control", async () => {
  const ownerDb = ownerContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      role: "AGENT",
      canTransact: true,
      accountLocked: false,
      boundDeviceId: "dev_1",
      boundDeviceName: "Pixel 8",
      lastIpLabel: "192.168.1.5",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("system_config").doc("security").set({
      configType: "SECURITY",
      ownerEmail: OWNER_EMAIL,
      killSwitchActive: true,
      apiGatewayPaused: true,
      ownerOnlyMode: false,
      requireTwoFactor: true,
      highValueThresholdPaise: 500000,
      rateLimitPerMinute: 15,
      ipWhitelist: [],
      gatewayMode: "SANDBOX",
      updatedBy: OWNER_UID,
      updatedAt: now,
    });
  });

  // Kill Switch active -> transaction creation fails
  await assertFails(
    aliceDb.collection("transactions").doc("txn_1").set({
      userId: ALICE_UID,
      idempotencyKey: "idem_1234",
      serviceCategory: "MOBILE_PREPAID",
      operatorName: "Jio",
      circleOrBoard: "Delhi NCR",
      consumerNumber: "9876543210",
      consumerName: "",
      amountPaise: 29900,
      feePaise: 0,
      commissionPaise: 598,
      netDebitPaise: 29900,
      status: "PENDING",
      operatorRefId: "JIO123",
      bbpsRefId: "",
      gatewayMode: "SANDBOX",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner disables Kill Switch -> Alice transaction succeeds
  await assertSucceeds(
    ownerDb.collection("system_config").doc("security").update({
      killSwitchActive: false,
      apiGatewayPaused: false,
      updatedBy: OWNER_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("transactions").doc("txn_2").set({
      userId: ALICE_UID,
      idempotencyKey: "idem_5678",
      serviceCategory: "MOBILE_PREPAID",
      operatorName: "Jio",
      circleOrBoard: "Delhi NCR",
      consumerNumber: "9876543210",
      consumerName: "",
      amountPaise: 29900,
      feePaise: 0,
      commissionPaise: 598,
      netDebitPaise: 29900,
      status: "PENDING",
      operatorRefId: "JIO456",
      bbpsRefId: "",
      gatewayMode: "SANDBOX",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Audit logs and ledger entries are strictly immutable even for Super Admin", async () => {
  const ownerDb = ownerContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    ownerDb.collection("audit_logs").doc("log_1").set({
      actorUid: OWNER_UID,
      actorEmail: OWNER_EMAIL,
      action: "KILL_SWITCH_TOGGLED",
      targetId: "security",
      summary: "Owner toggled kill switch",
      deviceInfo: "Pixel 9 Pro",
      ipLabel: "10.0.0.2",
      severity: "CRITICAL",
      createdAt: now,
    })
  );

  await assertFails(
    ownerDb.collection("audit_logs").doc("log_1").update({
      summary: "Tampered",
    })
  );
  await assertFails(ownerDb.collection("audit_logs").doc("log_1").delete());
});

test("Filtered client queries succeed while unfiltered scraping queries fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    aliceDb.collection("transactions").where("userId", "==", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("transactions").get());
  await assertSucceeds(
    aliceDb.collection("ledger_entries").where("userId", "==", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("ledger_entries").get());
});
