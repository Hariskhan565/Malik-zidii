import * as admin from "firebase-admin";
import { onCall, HttpsError, CallableRequest } from "firebase-functions/v2/https";

admin.initializeApp();

const DATABASE_ID = "ai-studio-android-malikzid-aea2cc34-b14e-4e9a-959c-aa03b08bcaae";
const OWNER_BOOTSTRAP_EMAIL = "mhariskhan231@gmail.com";
const db = admin.firestore();
db.settings({ databaseId: DATABASE_ID });

type Role = "ADMIN" | "SELLER" | "CUSTOMER";

interface ApiErrorPayload {
  code: string;
  message: string;
  details?: unknown;
}

function fail(
  grpcCode: "unauthenticated" | "permission-denied" | "invalid-argument" | "failed-precondition" | "already-exists" | "not-found",
  payload: ApiErrorPayload
): never {
  throw new HttpsError(grpcCode, payload.message, payload);
}

function requireAuth(request: CallableRequest): { uid: string; email: string; emailVerified: boolean } {
  if (!request.auth) {
    fail("unauthenticated", { code: "UNAUTHENTICATED", message: "Authentication is required." });
  }
  return {
    uid: request.auth.uid,
    email: String(request.auth.token.email ?? ""),
    emailVerified: Boolean(request.auth.token.email_verified),
  };
}

async function getUserRole(uid: string): Promise<{ role: Role; active: boolean }> {
  const userSnap = await db.collection("users").doc(uid).get();
  if (!userSnap.exists) {
    return { role: "CUSTOMER", active: false };
  }
  const data = userSnap.data() ?? {};
  const role = (data.role as Role) ?? "CUSTOMER";
  const active = data.accountStatus === "ACTIVE";
  return { role, active };
}

async function requireAdmin(request: CallableRequest): Promise<string> {
  const auth = requireAuth(request);
  const { role, active } = await getUserRole(auth.uid);
  const adminMarker = await db.collection("admins").doc(auth.uid).get();
  if ((!active || role !== "ADMIN") && !adminMarker.exists) {
    fail("permission-denied", { code: "ADMIN_REQUIRED", message: "Admin authorization required." });
  }
  return auth.uid;
}

async function requireStaff(request: CallableRequest): Promise<{ uid: string; role: Role }> {
  const auth = requireAuth(request);
  const { role, active } = await getUserRole(auth.uid);
  if (!active || (role !== "ADMIN" && role !== "SELLER")) {
    fail("permission-denied", { code: "STAFF_REQUIRED", message: "Active Admin or Seller authorization required." });
  }
  return { uid: auth.uid, role };
}

function requireString(obj: Record<string, unknown>, key: string, maxLen = 200): string {
  const val = obj[key];
  if (typeof val !== "string" || val.trim().length === 0 || val.length > maxLen) {
    fail("invalid-argument", { code: "INVALID_FIELD", message: `Field '${key}' must be a non-empty string.` });
  }
  return val.trim();
}

function requireNonNegInt(obj: Record<string, unknown>, key: string): number {
  const val = obj[key];
  if (typeof val !== "number" || !Number.isInteger(val) || val < 0) {
    fail("invalid-argument", { code: "INVALID_INTEGER", message: `Field '${key}' must be a non-negative integer.` });
  }
  return val;
}

async function claimIdempotency(tx: FirebaseFirestore.Transaction, operationId: string, actorId: string, opType: string): Promise<boolean> {
  const ref = db.collection("processedOperations").doc(operationId);
  const snap = await tx.get(ref);
  if (snap.exists) return false;
  tx.set(ref, { actorId, operationType: opType, createdAt: admin.firestore.FieldValue.serverTimestamp() });
  return true;
}

function appendAudit(tx: FirebaseFirestore.Transaction, actorId: string, action: string, targetPath: string, summary: string): void {
  const ref = db.collection("auditLogs").doc();
  tx.set(ref, { actorId, action, targetPath, summary, createdAt: admin.firestore.FieldValue.serverTimestamp() });
}

export const bootstrapAdmin = onCall({ enforceAppCheck: false }, async (request) => {
  const auth = requireAuth(request);
  if (!auth.emailVerified || auth.email.toLowerCase() !== OWNER_BOOTSTRAP_EMAIL) {
    fail("permission-denied", { code: "BOOTSTRAP_FORBIDDEN", message: "Only the verified owner email may bootstrap Admin." });
  }
  return db.runTransaction(async (tx) => {
    const bootRef = db.collection("shop").doc("bootstrap");
    const bootSnap = await tx.get(bootRef);
    if (bootSnap.exists) {
      fail("failed-precondition", { code: "ALREADY_INITIALIZED", message: "Admin bootstrap has already been completed." });
    }
    const now = admin.firestore.FieldValue.serverTimestamp();
    tx.set(db.collection("admins").doc(auth.uid), { userId: auth.uid, email: auth.email, bootstrappedAt: now });
    tx.set(bootRef, { ownerUid: auth.uid, initialized: true, shopName: "Malik Zidii", currency: "PKR", updatedAt: now });
    tx.set(db.collection("users").doc(auth.uid), {
      userId: auth.uid,
      name: "Malik Owner",
      email: auth.email,
      role: "ADMIN",
      accountStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
      lastLoginAt: now,
    }, { merge: true });
    appendAudit(tx, auth.uid, "BOOTSTRAP_ADMIN", `admins/${auth.uid}`, "One-time owner Admin bootstrap completed");
    return { status: "OK", ownerUid: auth.uid };
  });
});

export const createSeller = onCall(async (request) => {
  const adminUid = await requireAdmin(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const userId = requireString(body, "userId", 128);
  const displayName = requireString(body, "displayName", 120);
  const permissions = Array.isArray(body.permissions) ? body.permissions.filter((p) => typeof p === "string").slice(0, 25) : [];

  await db.runTransaction(async (tx) => {
    const now = admin.firestore.FieldValue.serverTimestamp();
    tx.update(db.collection("users").doc(userId), { role: "SELLER", accountStatus: "ACTIVE", updatedAt: now });
    tx.set(db.collection("sellers").doc(userId), {
      userId,
      displayName,
      permissions,
      employmentStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    });
    appendAudit(tx, adminUid, "CREATE_SELLER", `sellers/${userId}`, `Assigned seller role to ${displayName}`);
  });
  return { sellerId: userId };
});

export const updateSeller = onCall(async (request) => {
  const adminUid = await requireAdmin(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const sellerId = requireString(body, "sellerId", 128);
  const displayName = requireString(body, "displayName", 120);
  await db.runTransaction(async (tx) => {
    tx.update(db.collection("sellers").doc(sellerId), { displayName, updatedAt: admin.firestore.FieldValue.serverTimestamp() });
    appendAudit(tx, adminUid, "UPDATE_SELLER", `sellers/${sellerId}`, `Updated displayName=${displayName}`);
  });
  return { sellerId };
});

export const deactivateSeller = onCall(async (request) => {
  const adminUid = await requireAdmin(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const sellerId = requireString(body, "sellerId", 128);
  await db.runTransaction(async (tx) => {
    const now = admin.firestore.FieldValue.serverTimestamp();
    tx.update(db.collection("users").doc(sellerId), { accountStatus: "DEACTIVATED", updatedAt: now });
    tx.update(db.collection("sellers").doc(sellerId), { employmentStatus: "SUSPENDED", updatedAt: now });
    appendAudit(tx, adminUid, "DEACTIVATE_SELLER", `sellers/${sellerId}`, "Seller access deactivated");
  });
  return { sellerId, accountStatus: "DEACTIVATED" };
});

export const updateSellerPermissions = onCall(async (request) => {
  const adminUid = await requireAdmin(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const sellerId = requireString(body, "sellerId", 128);
  const permissions = Array.isArray(body.permissions) ? body.permissions.filter((p) => typeof p === "string").slice(0, 25) : [];
  await db.runTransaction(async (tx) => {
    tx.update(db.collection("sellers").doc(sellerId), { permissions, updatedAt: admin.firestore.FieldValue.serverTimestamp() });
    appendAudit(tx, adminUid, "UPDATE_SELLER_PERMISSIONS", `sellers/${sellerId}`, `Permissions count=${permissions.length}`);
  });
  return { sellerId, permissions };
});

export const getAdminDashboard = onCall(async (request) => {
  await requireAdmin(request);
  const [productsSnap, ordersSnap, sellersSnap, flagsSnap] = await Promise.all([
    db.collection("products").get(),
    db.collection("orders").get(),
    db.collection("sellers").get(),
    db.collection("stockReviewFlags").where("resolved", "==", false).get(),
  ]);
  let lowStockCount = 0;
  for (const d of productsSnap.docs) {
    const data = d.data();
    if ((data.stockQuantity ?? 0) <= (data.lowStockThreshold ?? 5)) lowStockCount++;
  }
  return {
    productCount: productsSnap.size,
    lowStockCount,
    orderCount: ordersSnap.size,
    sellerCount: sellersSnap.size,
    unresolvedStockFlags: flagsSnap.size,
  };
});

export const createProduct = onCall(async (request) => {
  const adminUid = await requireAdmin(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const name = requireString(body, "name", 160);
  const categoryId = requireString(body, "categoryId", 128);
  const sku = requireString(body, "sku", 64);
  const sellingPricePaisa = requireNonNegInt(body, "sellingPricePaisa");
  const costPricePaisa = requireNonNegInt(body, "costPricePaisa");
  const stockQuantity = requireNonNegInt(body, "stockQuantity");
  const unit = typeof body.unit === "string" ? body.unit.slice(0, 24) : "pcs";
  const lowStockThreshold = typeof body.lowStockThreshold === "number" ? Math.max(0, Math.floor(body.lowStockThreshold)) : 5;
  const taxRateBps = typeof body.taxRateBps === "number" ? Math.min(10000, Math.max(0, Math.floor(body.taxRateBps))) : 0;

  const productRef = db.collection("products").doc();
  const now = admin.firestore.FieldValue.serverTimestamp();
  await db.runTransaction(async (tx) => {
    tx.set(productRef, { name, categoryId, sku, sellingPricePaisa, stockQuantity, unit, lowStockThreshold, taxRateBps, active: true, createdAt: now, updatedAt: now });
    tx.set(db.collection("productPricing").doc(productRef.id), { productId: productRef.id, costPricePaisa, updatedBy: adminUid, updatedAt: now });
    appendAudit(tx, adminUid, "CREATE_PRODUCT", `products/${productRef.id}`, `Created ${name} (${sku})`);
  });
  return { productId: productRef.id };
});

export const updateProduct = onCall(async (request) => {
  const adminUid = await requireAdmin(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const productId = requireString(body, "productId", 128);
  const updates: Record<string, unknown> = { updatedAt: admin.firestore.FieldValue.serverTimestamp() };
  if (typeof body.name === "string") updates.name = body.name.trim().slice(0, 160);
  if (typeof body.sellingPricePaisa === "number" && body.sellingPricePaisa >= 0) updates.sellingPricePaisa = Math.floor(body.sellingPricePaisa);
  if (typeof body.active === "boolean") updates.active = body.active;

  await db.runTransaction(async (tx) => {
    tx.update(db.collection("products").doc(productId), updates);
    if (typeof body.costPricePaisa === "number" && body.costPricePaisa >= 0) {
      tx.set(db.collection("productPricing").doc(productId), {
        productId,
        costPricePaisa: Math.floor(body.costPricePaisa),
        updatedBy: adminUid,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      }, { merge: true });
    }
    appendAudit(tx, adminUid, "UPDATE_PRODUCT", `products/${productId}`, "Product updated");
  });
  return { productId };
});

export const updateInventory = onCall(async (request) => {
  const { uid } = await requireStaff(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const productId = requireString(body, "productId", 128);
  const operationId = requireString(body, "operationId", 128);
  const reason = requireString(body, "reason", 32);
  const delta = body.delta;
  if (typeof delta !== "number" || !Number.isInteger(delta) || delta === 0) {
    fail("invalid-argument", { code: "INVALID_DELTA", message: "Delta must be a non-zero integer." });
  }
  return db.runTransaction(async (tx) => {
    const claimed = await claimIdempotency(tx, operationId, uid, "INVENTORY_ADJUSTMENT");
    if (!claimed) return { duplicate: true, operationId };
    const prodRef = db.collection("products").doc(productId);
    const prodSnap = await tx.get(prodRef);
    if (!prodSnap.exists) fail("not-found", { code: "PRODUCT_NOT_FOUND", message: "Product not found." });
    const current = Number(prodSnap.data()?.stockQuantity ?? 0);
    const next = current + delta;
    tx.update(prodRef, { stockQuantity: next, updatedAt: admin.firestore.FieldValue.serverTimestamp() });
    tx.set(db.collection("inventoryMovements").doc(operationId), {
      productId, delta, reason, actorId: uid, operationId, createdAt: admin.firestore.FieldValue.serverTimestamp(),
    });
    if (next < 0) {
      tx.set(db.collection("stockReviewFlags").doc(operationId), {
        productId, reason: `Negative stock (${next})`, resolved: false, operationId, createdAt: admin.firestore.FieldValue.serverTimestamp(),
      });
    }
    return { duplicate: false, productId, stockQuantity: next };
  });
});

export const createOrder = onCall(async (request) => {
  const auth = requireAuth(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const operationId = requireString(body, "operationId", 128);
  const subtotalPaisa = requireNonNegInt(body, "subtotalPaisa");
  const taxPaisa = requireNonNegInt(body, "taxPaisa");
  const discountPaisa = requireNonNegInt(body, "discountPaisa");
  const totalPaisa = Math.max(0, subtotalPaisa + taxPaisa - discountPaisa);
  const channel = body.channel === "POS" ? "POS" : "ONLINE";

  if (channel === "POS") {
    await requireStaff(request);
  }
  return db.runTransaction(async (tx) => {
    const claimed = await claimIdempotency(tx, operationId, auth.uid, "CREATE_ORDER");
    if (!claimed) return { duplicate: true, operationId };
    const orderRef = db.collection("orders").doc();
    const now = admin.firestore.FieldValue.serverTimestamp();
    tx.set(orderRef, {
      customerId: channel === "ONLINE" ? auth.uid : String(body.customerId ?? "walk_in_customer"),
      sellerId: channel === "POS" ? auth.uid : "",
      channel,
      status: channel === "POS" ? "COMPLETED" : "PENDING",
      paymentStatus: "UNPAID",
      subtotalPaisa, taxPaisa, discountPaisa, totalPaisa, operationId, createdAt: now, updatedAt: now,
    });
    return { duplicate: false, orderId: orderRef.id, totalPaisa };
  });
});

export const updateOrderStatus = onCall(async (request) => {
  const { uid } = await requireStaff(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const orderId = requireString(body, "orderId", 128);
  const status = requireString(body, "status", 32);
  await db.runTransaction(async (tx) => {
    tx.update(db.collection("orders").doc(orderId), { status, updatedAt: admin.firestore.FieldValue.serverTimestamp() });
    appendAudit(tx, uid, "UPDATE_ORDER_STATUS", `orders/${orderId}`, `Status -> ${status}`);
  });
  return { orderId, status };
});

export const createInvoice = onCall(async (request) => {
  const { uid } = await requireStaff(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const orderId = requireString(body, "orderId", 128);
  const operationId = requireString(body, "operationId", 128);
  return db.runTransaction(async (tx) => {
    const claimed = await claimIdempotency(tx, operationId, uid, "CREATE_INVOICE");
    if (!claimed) return { duplicate: true, operationId };
    const orderSnap = await tx.get(db.collection("orders").doc(orderId));
    if (!orderSnap.exists) fail("not-found", { code: "ORDER_NOT_FOUND", message: "Order not found." });
    const o = orderSnap.data() ?? {};
    const invoiceRef = db.collection("invoices").doc();
    const invoiceNumber = `MZ-${Date.now().toString().slice(-7)}`;
    tx.set(invoiceRef, {
      orderId,
      customerId: o.customerId ?? "walk_in_customer",
      sellerId: uid,
      invoiceNumber,
      subtotalPaisa: o.subtotalPaisa ?? 0,
      taxPaisa: o.taxPaisa ?? 0,
      discountPaisa: o.discountPaisa ?? 0,
      totalPaisa: o.totalPaisa ?? 0,
      status: "ISSUED",
      operationId,
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
    });
    return { duplicate: false, invoiceId: invoiceRef.id, invoiceNumber };
  });
});

export const recordPayment = onCall(async (request) => {
  const { uid } = await requireStaff(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const orderId = requireString(body, "orderId", 128);
  const customerId = requireString(body, "customerId", 128);
  const method = requireString(body, "method", 32);
  const operationId = requireString(body, "operationId", 128);
  const amountPaisa = requireNonNegInt(body, "amountPaisa");
  if (amountPaisa <= 0) fail("invalid-argument", { code: "INVALID_AMOUNT", message: "Amount must be positive integer paisa." });

  return db.runTransaction(async (tx) => {
    const claimed = await claimIdempotency(tx, operationId, uid, "RECORD_PAYMENT");
    if (!claimed) return { duplicate: true, operationId };
    const paymentRef = db.collection("payments").doc();
    tx.set(paymentRef, {
      orderId, customerId, recordedBy: uid, amountPaisa, method, operationId,
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
    });
    tx.update(db.collection("orders").doc(orderId), {
      paymentStatus: "PAID",
      updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    });
    return { duplicate: false, paymentId: paymentRef.id };
  });
});

export const getCustomerOrders = onCall(async (request) => {
  const auth = requireAuth(request);
  const snap = await db.collection("orders").where("customerId", "==", auth.uid).get();
  return { orders: snap.docs.map((d) => ({ id: d.id, ...d.data() })) };
});

export const getSellerPerformance = onCall(async (request) => {
  const { uid, role } = await requireStaff(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const targetSellerId = role === "ADMIN" && typeof body.sellerId === "string" ? body.sellerId : uid;
  const snap = await db.collection("orders").where("sellerId", "==", targetSellerId).get();
  let totalSalesPaisa = 0;
  for (const d of snap.docs) totalSalesPaisa += Number(d.data().totalPaisa ?? 0);
  return { sellerId: targetSellerId, orderCount: snap.size, totalSalesPaisa };
});

export const getSalesReport = onCall(async (request) => {
  await requireAdmin(request);
  const [ordersSnap, paymentsSnap, expensesSnap] = await Promise.all([
    db.collection("orders").get(),
    db.collection("payments").get(),
    db.collection("expenses").get(),
  ]);
  const totalRevenuePaisa = ordersSnap.docs.reduce((sum, d) => sum + Number(d.data().totalPaisa ?? 0), 0);
  const totalPaymentsPaisa = paymentsSnap.docs.reduce((sum, d) => sum + Number(d.data().amountPaisa ?? 0), 0);
  const totalExpensesPaisa = expensesSnap.docs.reduce((sum, d) => sum + Number(d.data().amountPaisa ?? 0), 0);
  return {
    orderCount: ordersSnap.size,
    totalRevenuePaisa,
    totalPaymentsPaisa,
    totalExpensesPaisa,
    netOperatingPaisa: totalPaymentsPaisa - totalExpensesPaisa,
  };
});

export const submitOnlineOrder = onCall(async (request) => {
  const auth = requireAuth(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const operationId = requireString(body, "operationId", 128);
  const customerName = requireString(body, "customerName", 120);
  const customerPhone = requireString(body, "customerPhone", 32);
  const deliveryAddress = typeof body.deliveryAddress === "string" ? body.deliveryAddress.trim().slice(0, 400) : "";
  const deliveryCity = typeof body.deliveryCity === "string" ? body.deliveryCity.trim().slice(0, 80) : "";
  const deliveryNotes = typeof body.deliveryNotes === "string" ? body.deliveryNotes.trim().slice(0, 400) : "";
  const paymentMethod = requireString(body, "paymentMethod", 32);
  const paymentReference = typeof body.paymentReference === "string" ? body.paymentReference.trim().slice(0, 128) : "";
  const paymentProofNote = typeof body.paymentProofNote === "string" ? body.paymentProofNote.trim().slice(0, 300) : "";
  const rawItems = Array.isArray(body.items) ? body.items : [];
  if (rawItems.length === 0) {
    fail("invalid-argument", { code: "EMPTY_CART", message: "Cart must contain at least one item." });
  }

  return db.runTransaction(async (tx) => {
    const claimed = await claimIdempotency(tx, operationId, auth.uid, "ONLINE_ORDER");
    if (!claimed) return { duplicate: true, operationId };

    const settingsSnap = await tx.get(db.collection("shop").doc("settings"));
    const settings = settingsSnap.data() ?? {};
    const stockPolicy = settings.stockPolicy === "ON_SUBMIT" ? "ON_SUBMIT" : "ON_CONFIRM";
    const defaultTaxBps = Number(settings.taxRateBps ?? 0);
    const feePaisa = Number(settings.deliveryFeePaisa ?? 0);
    const freeAbovePaisa = Number(settings.freeDeliveryAbovePaisa ?? 0);

    let subtotalPaisa = 0;
    let taxPaisa = 0;
    const resolved: Array<{ productId: string; name: string; unitPricePaisa: number; taxRateBps: number; quantity: number; stockQuantity: number; lineTotalPaisa: number }> = [];

    for (const raw of rawItems) {
      const itemObj = (raw ?? {}) as Record<string, unknown>;
      const productId = requireString(itemObj, "productId", 128);
      const quantity = requireNonNegInt(itemObj, "quantity");
      if (quantity <= 0) fail("invalid-argument", { code: "INVALID_QTY", message: "Quantity must be positive." });
      const prodSnap = await tx.get(db.collection("products").doc(productId));
      if (!prodSnap.exists || prodSnap.data()?.active !== true) {
        fail("failed-precondition", { code: "PRODUCT_UNAVAILABLE", message: `Product ${productId} is unavailable.` });
      }
      const p = prodSnap.data() ?? {};
      const stockQuantity = Number(p.stockQuantity ?? 0);
      if (stockQuantity < quantity) {
        fail("failed-precondition", { code: "OUT_OF_STOCK", message: `${String(p.name ?? productId)} has insufficient stock.` });
      }
      const unitPricePaisa = Number(p.sellingPricePaisa ?? 0);
      const itemTaxBps = Number(p.taxRateBps ?? 0);
      const lineSub = unitPricePaisa * quantity;
      const lineTax = Math.floor((lineSub * itemTaxBps) / 10000);
      subtotalPaisa += lineSub;
      taxPaisa += lineTax;
      resolved.push({ productId, name: String(p.name ?? "Product"), unitPricePaisa, taxRateBps: itemTaxBps, quantity, stockQuantity, lineTotalPaisa: lineSub + lineTax });
    }

    const effectiveTax = taxPaisa === 0 && defaultTaxBps > 0 ? Math.floor((subtotalPaisa * defaultTaxBps) / 10000) : taxPaisa;
    const deliveryFeePaisa =
      paymentMethod === "CASH" || feePaisa <= 0
        ? 0
        : freeAbovePaisa > 0 && subtotalPaisa + effectiveTax >= freeAbovePaisa
        ? 0
        : feePaisa;
    const totalPaisa = subtotalPaisa + effectiveTax + deliveryFeePaisa;
    const isManualDigital = ["BANK_TRANSFER", "JAZZCASH", "EASYPAISA", "CHEQUE", "OTHER"].includes(paymentMethod);
    const paymentStatus = isManualDigital ? "PENDING_VERIFICATION" : "UNPAID";
    const orderNumber = `MZ-${Date.now().toString().slice(-6)}`;
    const now = admin.firestore.FieldValue.serverTimestamp();
    const orderRef = db.collection("orders").doc();

    tx.set(orderRef, {
      customerId: auth.uid,
      orderNumber,
      customerName,
      customerPhone,
      deliveryAddress,
      deliveryCity,
      deliveryNotes,
      deliveryFeePaisa,
      paymentMethod,
      paymentReference,
      paymentProofNote,
      stockDeducted: stockPolicy === "ON_SUBMIT",
      channel: "ONLINE",
      status: "PENDING",
      paymentStatus,
      subtotalPaisa,
      taxPaisa: effectiveTax,
      discountPaisa: 0,
      totalPaisa,
      amountPaidPaisa: 0,
      balanceDuePaisa: totalPaisa,
      operationId,
      createdAt: now,
      updatedAt: now,
    });

    for (const line of resolved) {
      tx.set(db.collection("orderItems").doc(), {
        orderId: orderRef.id,
        customerId: auth.uid,
        productId: line.productId,
        productName: line.name,
        unitPricePaisa: line.unitPricePaisa,
        quantity: line.quantity,
        taxRateBps: line.taxRateBps,
        lineTotalPaisa: line.lineTotalPaisa,
        createdAt: now,
      });
      if (stockPolicy === "ON_SUBMIT") {
        tx.update(db.collection("products").doc(line.productId), {
          stockQuantity: line.stockQuantity - line.quantity,
          updatedAt: now,
        });
      }
    }

    if (isManualDigital) {
      tx.set(db.collection("payments").doc(), {
        orderId: orderRef.id,
        customerId: auth.uid,
        recordedBy: auth.uid,
        amountPaisa: totalPaisa,
        method: paymentMethod,
        reference: paymentReference,
        proofNote: paymentProofNote,
        status: "PENDING",
        operationId,
        createdAt: now,
      });
    }

    return { duplicate: false, orderId: orderRef.id, orderNumber, totalPaisa, paymentStatus };
  });
});

export const verifyOnlinePayment = onCall(async (request) => {
  const adminUid = await requireAdmin(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const paymentId = requireString(body, "paymentId", 128);
  const approved = Boolean(body.approved);
  const note = typeof body.note === "string" ? body.note.trim().slice(0, 300) : "";

  await db.runTransaction(async (tx) => {
    const payRef = db.collection("payments").doc(paymentId);
    const paySnap = await tx.get(payRef);
    if (!paySnap.exists) fail("not-found", { code: "PAYMENT_NOT_FOUND", message: "Payment record not found." });
    const pay = paySnap.data() ?? {};
    const orderId = String(pay.orderId ?? "");
    const amountPaisa = Number(pay.amountPaisa ?? 0);
    const orderRef = db.collection("orders").doc(orderId);
    const orderSnap = await tx.get(orderRef);
    const orderTotal = Number(orderSnap.data()?.totalPaisa ?? amountPaisa);
    const now = admin.firestore.FieldValue.serverTimestamp();

    tx.update(payRef, { status: approved ? "VERIFIED" : "REJECTED", proofNote: note });
    tx.update(orderRef, {
      paymentStatus: approved ? "PAID" : "REJECTED",
      amountPaidPaisa: approved ? Math.min(amountPaisa, orderTotal) : 0,
      balanceDuePaisa: approved ? Math.max(0, orderTotal - amountPaisa) : orderTotal,
      updatedAt: now,
    });
    appendAudit(tx, adminUid, approved ? "VERIFY_PAYMENT" : "REJECT_PAYMENT", `payments/${paymentId}`, `Order ${orderId}: ${note}`);
  });
  return { paymentId, status: approved ? "VERIFIED" : "REJECTED" };
});

export const cancelOrderWithStockRestore = onCall(async (request) => {
  const { uid } = await requireStaff(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const orderId = requireString(body, "orderId", 128);
  const reason = requireString(body, "reason", 300);

  await db.runTransaction(async (tx) => {
    const orderRef = db.collection("orders").doc(orderId);
    const orderSnap = await tx.get(orderRef);
    if (!orderSnap.exists) fail("not-found", { code: "ORDER_NOT_FOUND", message: "Order not found." });
    const alreadyDeducted = orderSnap.data()?.stockDeducted === true;
    const prevStatus = String(orderSnap.data()?.status ?? "PENDING");
    const itemsSnap = await tx.get(db.collection("orderItems").where("orderId", "==", orderId));
    const now = admin.firestore.FieldValue.serverTimestamp();

    if (alreadyDeducted) {
      for (const d of itemsSnap.docs) {
        const pid = String(d.data().productId ?? "");
        const qty = Number(d.data().quantity ?? 0);
        if (pid && qty > 0) {
          tx.update(db.collection("products").doc(pid), {
            stockQuantity: admin.firestore.FieldValue.increment(qty),
            updatedAt: now,
          });
        }
      }
    }
    tx.update(orderRef, { status: "CANCELLED", stockDeducted: false, cancellationReason: reason, updatedAt: now });
    tx.set(db.collection("orderStatusEvents").doc(), {
      orderId,
      fromStatus: prevStatus,
      toStatus: "CANCELLED",
      actorId: uid,
      note: reason,
      createdAt: now,
    });
    appendAudit(tx, uid, "CANCEL_ORDER", `orders/${orderId}`, `Cancelled: ${reason}`);
  });
  return { orderId, status: "CANCELLED" };
});

export const submitSupportRequest = onCall(async (request) => {
  const auth = requireAuth(request);
  const body = (request.data ?? {}) as Record<string, unknown>;
  const customerName = requireString(body, "customerName", 120);
  const customerPhone = typeof body.customerPhone === "string" ? body.customerPhone.trim().slice(0, 32) : "";
  const subject = requireString(body, "subject", 120);
  const message = requireString(body, "message", 1000);
  const now = admin.firestore.FieldValue.serverTimestamp();
  const ref = db.collection("supportRequests").doc();
  await ref.set({
    customerId: auth.uid,
    customerName,
    customerPhone,
    subject,
    message,
    status: "OPEN",
    createdAt: now,
    updatedAt: now,
  });
  return { requestId: ref.id, status: "OPEN" };
});

