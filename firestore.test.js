const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_001";
const OWNER_EMAIL = "mhariskhan231@gmail.com";
const SELLER_UID = "seller_001";
const CUSTOMER_A = "customer_a";
const CUSTOMER_B = "customer_b";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

function futureDate(msAhead = 60000) {
  return new Date(Date.now() + msAhead);
}

async function seedAdmin() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("admins").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      email: OWNER_EMAIL,
      bootstrappedAt: pastDate(10000),
    });
    await db.collection("shop").doc("bootstrap").set({
      ownerUid: ADMIN_UID,
      initialized: true,
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      name: "Malik Owner",
      email: OWNER_EMAIL,
      role: "ADMIN",
      accountStatus: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
      lastLoginAt: pastDate(10000),
    });
  });
}

async function seedSeller() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(SELLER_UID).set({
      userId: SELLER_UID,
      name: "Ali Seller",
      email: "seller@malikzidii.test",
      role: "SELLER",
      accountStatus: "ACTIVE",
      createdAt: pastDate(9000),
      updatedAt: pastDate(9000),
      lastLoginAt: pastDate(9000),
    });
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("products").where("active", "==", true).get());
  await assertFails(unauth.collection("users").doc(CUSTOMER_A).get());
  await assertFails(
    unauth.collection("users").doc(CUSTOMER_A).set({
      userId: CUSTOMER_A,
      name: "Anon",
      email: "anon@test.com",
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
      createdAt: pastDate(),
      updatedAt: pastDate(),
      lastLoginAt: pastDate(),
    })
  );
});

test("Google login self-registration enforces CUSTOMER role and rejects ADMIN escalation", async () => {
  const custDb = testEnv.authenticatedContext(CUSTOMER_A, {
    email: "alice@test.com",
    email_verified: true,
  }).firestore();

  await assertFails(
    custDb.collection("users").doc(CUSTOMER_A).set({
      userId: CUSTOMER_A,
      name: "Attacker",
      email: "alice@test.com",
      role: "ADMIN",
      accountStatus: "ACTIVE",
      createdAt: pastDate(),
      updatedAt: pastDate(),
      lastLoginAt: pastDate(),
    })
  );

  await assertSucceeds(
    custDb.collection("users").doc(CUSTOMER_A).set({
      userId: CUSTOMER_A,
      name: "Alice Customer",
      email: "alice@test.com",
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
      createdAt: pastDate(),
      updatedAt: pastDate(),
      lastLoginAt: pastDate(),
    })
  );

  // Customer cannot self-promote to ADMIN or SELLER
  await assertFails(
    custDb.collection("users").doc(CUSTOMER_A).update({
      role: "ADMIN",
      updatedAt: pastDate(500),
    })
  );

  // Future timestamp spoofing rejected
  await assertFails(
    custDb.collection("users").doc(CUSTOMER_A).update({
      name: "Alice Future",
      updatedAt: futureDate(),
    })
  );
});

test("Email spoofing test: unverified owner email cannot bootstrap admin", async () => {
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: OWNER_EMAIL,
    email_verified: false,
  }).firestore();

  const batch = spoofDb.batch();
  batch.set(spoofDb.collection("admins").doc("spoof_uid"), {
    userId: "spoof_uid",
    email: OWNER_EMAIL,
    bootstrappedAt: pastDate(),
  });
  batch.set(spoofDb.collection("shop").doc("bootstrap"), {
    ownerUid: "spoof_uid",
    initialized: true,
    updatedAt: pastDate(),
  });
  await assertFails(batch.commit());
});

test("Verified owner email can perform one-time Admin bootstrap atomically", async () => {
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: OWNER_EMAIL,
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    ownerDb.collection("users").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      name: "Malik Owner",
      email: OWNER_EMAIL,
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
      lastLoginAt: pastDate(5000),
    })
  );

  const batch = ownerDb.batch();
  batch.set(ownerDb.collection("admins").doc(ADMIN_UID), {
    userId: ADMIN_UID,
    email: OWNER_EMAIL,
    bootstrappedAt: pastDate(2000),
  });
  batch.set(ownerDb.collection("shop").doc("bootstrap"), {
    ownerUid: ADMIN_UID,
    initialized: true,
    updatedAt: pastDate(2000),
  });
  batch.update(ownerDb.collection("users").doc(ADMIN_UID), {
    role: "ADMIN",
    accountStatus: "ACTIVE",
    updatedAt: pastDate(1000),
    lastLoginAt: pastDate(1000),
  });
  await assertSucceeds(batch.commit());

  // Second bootstrap attempt must fail
  const batch2 = ownerDb.batch();
  batch2.set(ownerDb.collection("admins").doc("other_uid"), {
    userId: "other_uid",
    email: OWNER_EMAIL,
    bootstrappedAt: pastDate(500),
  });
  await assertFails(batch2.commit());
});

test("Cross-user isolation protects customer PII and orders", async () => {
  await seedAdmin();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("customers").doc(CUSTOMER_B).set({
      userId: CUSTOMER_B,
      displayName: "Bob Private",
      email: "bob@test.com",
      phone: "03001234567",
      address: "Lahore Private Street 9",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("orders").doc("order_bob").set({
      customerId: CUSTOMER_B,
      channel: "ONLINE",
      status: "PENDING",
      paymentStatus: "UNPAID",
      subtotalPaisa: 150000,
      taxPaisa: 0,
      discountPaisa: 0,
      totalPaisa: 150000,
      operationId: "op-uuid-123456",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
  });

  const alice = testEnv.authenticatedContext(CUSTOMER_A).firestore();
  await assertFails(alice.collection("customers").doc(CUSTOMER_B).get());
  await assertFails(alice.collection("orders").doc("order_bob").get());
  await assertFails(alice.collection("orders").get());
  await assertSucceeds(
    alice.collection("orders").where("customerId", "==", CUSTOMER_A).get()
  );
});

test("Product cost pricing is hidden from customers and readable by Seller/Admin", async () => {
  await seedAdmin();
  await seedSeller();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("categories").doc("cat_1").set({
      name: "Apparel",
      sortOrder: 0,
      active: true,
      createdAt: pastDate(8000),
      updatedAt: pastDate(8000),
    });
    await db.collection("products").doc("prod_1").set({
      name: "Cotton Kurta",
      categoryId: "cat_1",
      sku: "MZ-KUR-01",
      sellingPricePaisa: 350000,
      stockQuantity: 18,
      unit: "pcs",
      lowStockThreshold: 5,
      taxRateBps: 0,
      active: true,
      createdAt: pastDate(8000),
      updatedAt: pastDate(8000),
    });
    await db.collection("productPricing").doc("prod_1").set({
      productId: "prod_1",
      costPricePaisa: 210000,
      updatedBy: ADMIN_UID,
      updatedAt: pastDate(8000),
    });
  });

  const customer = testEnv.authenticatedContext(CUSTOMER_A).firestore();
  const seller = testEnv.authenticatedContext(SELLER_UID).firestore();
  await assertSucceeds(customer.collection("products").where("active", "==", true).get());
  await assertFails(customer.collection("products").get());
  await assertFails(customer.collection("productPricing").doc("prod_1").get());
  await assertSucceeds(seller.collection("productPricing").doc("prod_1").get());
  await assertFails(
    seller.collection("products").doc("prod_1").update({
      sellingPricePaisa: 100,
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    seller.collection("products").doc("prod_1").update({
      stockQuantity: 17,
      updatedAt: pastDate(500),
    })
  );
});

test("Shadow update test rejects ghost fields and immutable financial record edits", async () => {
  await seedAdmin();
  await seedSeller();
  const admin = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const seller = testEnv.authenticatedContext(SELLER_UID).firestore();

  await assertFails(
    admin.collection("categories").doc("cat_shadow").set({
      name: "Footwear",
      sortOrder: 1,
      active: true,
      isVerified: true,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  await assertSucceeds(
    seller.collection("payments").doc("pay_1").set({
      orderId: "ord_1",
      customerId: CUSTOMER_A,
      recordedBy: SELLER_UID,
      amountPaisa: 250000,
      method: "CASH",
      operationId: "pay-op-uuid-1234",
      createdAt: pastDate(),
    })
  );

  await assertFails(
    admin.collection("payments").doc("pay_1").update({ amountPaisa: 100 })
  );
  await assertFails(admin.collection("payments").doc("pay_1").delete());
});

test("Session revocation blocks further owner heartbeats", async () => {
  await seedAdmin();
  const cust = testEnv.authenticatedContext(CUSTOMER_A).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID).firestore();

  await assertSucceeds(
    cust.collection("userSessions").doc("sess_1").set({
      userId: CUSTOMER_A,
      deviceName: "Pixel 9",
      appVersion: "1.0",
      sessionStatus: "ACTIVE",
      startedAt: pastDate(5000),
      lastHeartbeatAt: pastDate(5000),
      expiresAt: futureDate(600000),
    })
  );

  await assertSucceeds(
    admin.collection("userSessions").doc("sess_1").update({
      sessionStatus: "REVOKED",
      expiresAt: pastDate(1000),
    })
  );

  await assertFails(
    cust.collection("userSessions").doc("sess_1").update({
      lastHeartbeatAt: pastDate(500),
      expiresAt: futureDate(600000),
      sessionStatus: "ACTIVE",
    })
  );
});

test("Phase 2: orderStatusEvents append-only & CHEQUE payment & costPriceSnapshotPaisa", async () => {
  await seedAdmin();
  await seedSeller();
  const seller = testEnv.authenticatedContext(SELLER_UID).firestore();
  const customer = testEnv.authenticatedContext(CUSTOMER_A).firestore();

  await assertSucceeds(
    seller.collection("orderStatusEvents").doc("evt_1").set({
      orderId: "ord_p2",
      fromStatus: "PENDING",
      toStatus: "CONFIRMED",
      actorId: SELLER_UID,
      note: "Confirmed at counter",
      createdAt: pastDate(),
    })
  );
  await assertFails(customer.collection("orderStatusEvents").doc("evt_1").get());
  await assertFails(
    seller.collection("orderStatusEvents").doc("evt_1").update({ toStatus: "RETURNED" })
  );

  await assertSucceeds(
    seller.collection("payments").doc("pay_chq").set({
      orderId: "ord_p2",
      customerId: CUSTOMER_A,
      recordedBy: SELLER_UID,
      amountPaisa: 120000,
      method: "CHEQUE",
      reference: "CHQ-8891",
      proofNote: "Verified bank slip",
      status: "VERIFIED",
      operationId: "op-chq-uuid-1234",
      createdAt: pastDate(),
    })
  );

  await assertSucceeds(
    seller.collection("orderItems").doc("item_snap").set({
      orderId: "ord_p2",
      customerId: CUSTOMER_A,
      productId: "prod_1",
      productName: "Cotton Kurta",
      unitPricePaisa: 350000,
      costPriceSnapshotPaisa: 210000,
      quantity: 2,
      taxRateBps: 0,
      lineTotalPaisa: 700000,
      createdAt: pastDate(),
    })
  );
});

test("Phase 3: customer payment proof must stay PENDING and only Admin verifies", async () => {
  await seedAdmin();
  const alice = testEnv.authenticatedContext(CUSTOMER_A).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID).firestore();

  // Customer cannot self-mark VERIFIED
  await assertFails(
    alice.collection("payments").doc("pay_spoof").set({
      orderId: "ord_c1",
      customerId: CUSTOMER_A,
      recordedBy: CUSTOMER_A,
      amountPaisa: 200000,
      method: "JAZZCASH",
      reference: "TID-9911",
      status: "VERIFIED",
      operationId: "op-c1-spoof-1234",
      createdAt: pastDate(),
    })
  );

  // Customer creates PENDING proof
  await assertSucceeds(
    alice.collection("payments").doc("pay_pending").set({
      orderId: "ord_c1",
      customerId: CUSTOMER_A,
      recordedBy: CUSTOMER_A,
      amountPaisa: 200000,
      method: "JAZZCASH",
      reference: "TID-9911",
      status: "PENDING",
      operationId: "op-c1-valid-1234",
      createdAt: pastDate(),
    })
  );

  // Customer cannot verify own payment
  await assertFails(
    alice.collection("payments").doc("pay_pending").update({ status: "VERIFIED" })
  );

  // Admin can verify
  await assertSucceeds(
    admin.collection("payments").doc("pay_pending").update({
      status: "VERIFIED",
      proofNote: "Matched bank ledger",
    })
  );
});

test("Phase 3: owner-only customerCarts, customerAddresses, customerFavorites, and supportRequests", async () => {
  await seedAdmin();
  const alice = testEnv.authenticatedContext(CUSTOMER_A).firestore();
  const bob = testEnv.authenticatedContext(CUSTOMER_B).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID).firestore();

  await assertSucceeds(
    alice.collection("customerCarts").doc(CUSTOMER_A).set({
      customerId: CUSTOMER_A,
      itemsJson: "prod_1|2|L|Black",
      updatedAt: pastDate(),
    })
  );
  await assertFails(bob.collection("customerCarts").doc(CUSTOMER_A).get());

  await assertSucceeds(
    alice.collection("customerAddresses").doc("addr_1").set({
      customerId: CUSTOMER_A,
      label: "Home",
      recipientName: "Alice",
      phone: "03001112233",
      address: "Street 10, Gulberg",
      city: "Lahore",
      isDefault: true,
      createdAt: pastDate(),
    })
  );
  await assertFails(bob.collection("customerAddresses").doc("addr_1").get());

  await assertSucceeds(
    alice.collection("customerFavorites").doc(`${CUSTOMER_A}_prod_1`).set({
      customerId: CUSTOMER_A,
      productId: "prod_1",
      createdAt: pastDate(),
    })
  );
  await assertFails(bob.collection("customerFavorites").doc(`${CUSTOMER_A}_prod_1`).get());

  await assertSucceeds(
    alice.collection("supportRequests").doc("sup_1").set({
      customerId: CUSTOMER_A,
      customerName: "Alice",
      subject: "Delivery timing",
      message: "Can you deliver after 5 PM?",
      status: "OPEN",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
  await assertFails(bob.collection("supportRequests").doc("sup_1").get());
  await assertFails(
    alice.collection("supportRequests").doc("sup_1").update({
      status: "RESOLVED",
      adminReply: "Fake reply",
      updatedAt: pastDate(),
    })
  );
  await assertSucceeds(
    admin.collection("supportRequests").doc("sup_1").update({
      status: "RESOLVED",
      adminReply: "Yes, rider will call before 5 PM.",
      updatedAt: pastDate(),
    })
  );
});

test("Phase 3: customer notification restricted to shop owner bootstrap UID & unread false", async () => {
  await seedAdmin();
  const alice = testEnv.authenticatedContext(CUSTOMER_A).firestore();

  await assertFails(
    alice.collection("notifications").doc("n_spoof").set({
      recipientUserId: CUSTOMER_B,
      title: "Spam",
      body: "Fake alert",
      type: "NEW_ORDER",
      read: false,
      createdAt: pastDate(),
    })
  );

  await assertSucceeds(
    alice.collection("notifications").doc("n_valid").set({
      recipientUserId: ADMIN_UID,
      title: "New Online Order",
      body: "MZ-123456 by Alice",
      type: "NEW_ORDER",
      read: false,
      createdAt: pastDate(),
    })
  );
});

test("Phase 3: processedOperations supports idempotency check on unused UUID before creation", async () => {
  const alice = testEnv.authenticatedContext(CUSTOMER_A).firestore();
  await assertSucceeds(alice.collection("processedOperations").doc("fresh-uuid-0001").get());
});
