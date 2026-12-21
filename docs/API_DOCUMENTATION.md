# Malik Zidii — Cloud Functions API Documentation

**Runtime:** Firebase Cloud Functions v2 (`onCall` HTTPS Callable)  
**Source File:** `backend/functions/src/index.ts`  
**Database ID:** `ai-studio-android-malikzid-aea2cc34-b14e-4e9a-959c-aa03b08bcaae`  
**Currency Unit:** Integer **paisa** (`100 paisa = PKR 1`). All tax rates use integer **basis points** (`100 bps = 1%`).

> **Deployment Note:** Deploy these functions on a Firebase Blaze plan via `firebase deploy --only functions`. Direct Firestore writes from the Android app are enforced by `/firestore.rules`.

---

## Standard Error Format

All errors throw `HttpsError` with the following structured payload in `details`:

```json
{
  "code": "ERROR_CODE",
  "message": "Human-readable explanation.",
  "details": null
}
```

Common gRPC error codes:
- `unauthenticated` (`UNAUTHENTICATED`) — Missing Firebase Auth session.
- `permission-denied` (`ADMIN_REQUIRED`, `STAFF_REQUIRED`, `BOOTSTRAP_FORBIDDEN`) — Insufficient role or inactive account.
- `invalid-argument` (`INVALID_FIELD`, `INVALID_INTEGER`, `INVALID_DELTA`, `INVALID_AMOUNT`, `EMPTY_CART`, `INVALID_QTY`) — Input validation failed.
- `failed-precondition` (`ALREADY_INITIALIZED`, `PRODUCT_UNAVAILABLE`, `OUT_OF_STOCK`) — Business state precondition violated.
- `not-found` (`PRODUCT_NOT_FOUND`, `ORDER_NOT_FOUND`, `PAYMENT_NOT_FOUND`) — Target document does not exist.

---

## 1. Identity & Staff Management

### `bootstrapAdmin`
- **Purpose:** One-time atomic claim promoting the verified shop owner account to `ADMIN` and initializing `shop/bootstrap`.
- **Authentication:** Required (`email_verified == true` and `email == mhariskhan231@gmail.com`).
- **Authorization:** Verified owner bootstrap email only, and `shop/bootstrap` must not already exist.
- **Input Schema:** `{}` (empty object)
- **Output Schema:**
  ```json
  { "status": "OK", "ownerUid": "string" }
  ```
- **Error Responses:** `unauthenticated` (`UNAUTHENTICATED`), `permission-denied` (`BOOTSTRAP_FORBIDDEN`), `failed-precondition` (`ALREADY_INITIALIZED`).

### `createSeller`
- **Purpose:** Promotes an existing signed-in user to `SELLER` and creates `/sellers/{userId}`.
- **Authentication:** Required.
- **Authorization:** Active `ADMIN` only.
- **Input Schema:**
  ```json
  {
    "userId": "string (1..128)",
    "displayName": "string (1..120)",
    "permissions": ["string (max 25 items)"]
  }
  ```
- **Output Schema:** `{ "sellerId": "string" }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`ADMIN_REQUIRED`), `invalid-argument` (`INVALID_FIELD`).

### `updateSeller`
- **Purpose:** Updates a seller's display name and writes an audit log entry.
- **Authentication:** Required.
- **Authorization:** Active `ADMIN` only.
- **Input Schema:**
  ```json
  {
    "sellerId": "string (1..128)",
    "displayName": "string (1..120)"
  }
  ```
- **Output Schema:** `{ "sellerId": "string" }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`ADMIN_REQUIRED`), `invalid-argument` (`INVALID_FIELD`).

### `deactivateSeller`
- **Purpose:** Sets user `accountStatus = "DEACTIVATED"` and seller `employmentStatus = "SUSPENDED"`.
- **Authentication:** Required.
- **Authorization:** Active `ADMIN` only.
- **Input Schema:** `{ "sellerId": "string (1..128)" }`
- **Output Schema:** `{ "sellerId": "string", "accountStatus": "DEACTIVATED" }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`ADMIN_REQUIRED`), `invalid-argument` (`INVALID_FIELD`).

### `updateSellerPermissions`
- **Purpose:** Replaces the seller's fine-grained permission list.
- **Authentication:** Required.
- **Authorization:** Active `ADMIN` only.
- **Input Schema:**
  ```json
  {
    "sellerId": "string (1..128)",
    "permissions": ["string (max 25 items)"]
  }
  ```
- **Output Schema:** `{ "sellerId": "string", "permissions": ["string"] }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`ADMIN_REQUIRED`), `invalid-argument` (`INVALID_FIELD`).

---

## 2. Dashboard, Reports & Performance

### `getAdminDashboard`
- **Purpose:** Returns summary shop counts for the Admin Dashboard.
- **Authentication:** Required.
- **Authorization:** Active `ADMIN` only.
- **Input Schema:** `{}`
- **Output Schema:**
  ```json
  {
    "productCount": 0,
    "lowStockCount": 0,
    "orderCount": 0,
    "sellerCount": 0,
    "unresolvedStockFlags": 0
  }
  ```
- **Error Responses:** `unauthenticated`, `permission-denied` (`ADMIN_REQUIRED`).

### `getSellerPerformance`
- **Purpose:** Aggregates order count and revenue for a seller.
- **Authentication:** Required.
- **Authorization:** Active `ADMIN` (any seller) or active `SELLER` (own UID only).
- **Input Schema:** `{ "sellerId": "string (optional; respected only for ADMIN)" }`
- **Output Schema:**
  ```json
  { "sellerId": "string", "orderCount": 0, "totalSalesPaisa": 0 }
  ```
- **Error Responses:** `unauthenticated`, `permission-denied` (`STAFF_REQUIRED`).

### `getSalesReport`
- **Purpose:** Returns aggregate revenue, collected payments, expenses, and net operating cash flow.
- **Authentication:** Required.
- **Authorization:** Active `ADMIN` only.
- **Input Schema:** `{}`
- **Output Schema:**
  ```json
  {
    "orderCount": 0,
    "totalRevenuePaisa": 0,
    "totalPaymentsPaisa": 0,
    "totalExpensesPaisa": 0,
    "netOperatingPaisa": 0
  }
  ```
- **Error Responses:** `unauthenticated`, `permission-denied` (`ADMIN_REQUIRED`).

---

## 3. Catalogue & Inventory

### `createProduct`
- **Purpose:** Atomically creates a public product document (`/products/{id}`), private cost document (`/productPricing/{id}`), and audit log.
- **Authentication:** Required.
- **Authorization:** Active `ADMIN` only.
- **Input Schema:**
  ```json
  {
    "name": "string (1..160)",
    "categoryId": "string (1..128)",
    "sku": "string (1..64)",
    "sellingPricePaisa": 0,
    "costPricePaisa": 0,
    "stockQuantity": 0,
    "unit": "string (optional, default 'pcs', max 24)",
    "lowStockThreshold": 5,
    "taxRateBps": 0
  }
  ```
- **Output Schema:** `{ "productId": "string" }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`ADMIN_REQUIRED`), `invalid-argument` (`INVALID_FIELD`, `INVALID_INTEGER`).

### `updateProduct`
- **Purpose:** Updates product metadata, selling price, active state, and optional private wholesale cost price.
- **Authentication:** Required.
- **Authorization:** Active `ADMIN` only.
- **Input Schema:**
  ```json
  {
    "productId": "string (1..128)",
    "name": "string (optional)",
    "sellingPricePaisa": 0,
    "costPricePaisa": 0,
    "active": true
  }
  ```
- **Output Schema:** `{ "productId": "string" }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`ADMIN_REQUIRED`), `invalid-argument` (`INVALID_FIELD`).

### `updateInventory`
- **Purpose:** Idempotently adjusts stock quantity using `processedOperations/{operationId}`, records an append-only `inventoryMovements` row, and flags negative stock if triggered.
- **Authentication:** Required.
- **Authorization:** Active Staff (`ADMIN` or `SELLER`).
- **Input Schema:**
  ```json
  {
    "productId": "string (1..128)",
    "operationId": "string (UUID, 1..128)",
    "reason": "string (1..32)",
    "delta": 1
  }
  ```
- **Output Schema:**
  ```json
  { "duplicate": false, "productId": "string", "stockQuantity": 10 }
  ```
  (If replayed: `{ "duplicate": true, "operationId": "string" }`)
- **Error Responses:** `unauthenticated`, `permission-denied` (`STAFF_REQUIRED`), `invalid-argument` (`INVALID_FIELD`, `INVALID_DELTA`), `not-found` (`PRODUCT_NOT_FOUND`).

---

## 4. Orders, Invoices & Payments

### `createOrder`
- **Purpose:** Creates an idempotent POS or online order record.
- **Authentication:** Required.
- **Authorization:** Any signed-in user for `ONLINE`; active Staff (`ADMIN` or `SELLER`) for `POS`.
- **Input Schema:**
  ```json
  {
    "operationId": "string (UUID)",
    "channel": "ONLINE | POS",
    "customerId": "string (optional for POS)",
    "subtotalPaisa": 0,
    "taxPaisa": 0,
    "discountPaisa": 0
  }
  ```
- **Output Schema:** `{ "duplicate": false, "orderId": "string", "totalPaisa": 0 }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`STAFF_REQUIRED` for POS), `invalid-argument`.

### `submitOnlineOrder`
- **Purpose:** Authoritative customer checkout transaction: checks UUID idempotency, re-reads live product prices/tax/stock, calculates delivery fee and total, creates `orders`, `orderItems`, optional `PENDING` payment proof record, and deducts stock if `stockPolicy == "ON_SUBMIT"`.
- **Authentication:** Required.
- **Authorization:** Any signed-in user (order `customerId` is locked to `request.auth.uid`).
- **Input Schema:**
  ```json
  {
    "operationId": "string (UUID)",
    "customerName": "string (1..120)",
    "customerPhone": "string (1..32)",
    "deliveryAddress": "string (optional, max 400)",
    "deliveryCity": "string (optional, max 80)",
    "deliveryNotes": "string (optional, max 400)",
    "paymentMethod": "COD | CASH | BANK_TRANSFER | JAZZCASH | EASYPAISA | CHEQUE | OTHER",
    "paymentReference": "string (optional, max 128)",
    "paymentProofNote": "string (optional, max 300)",
    "items": [{ "productId": "string", "quantity": 1 }]
  }
  ```
- **Output Schema:**
  ```json
  {
    "duplicate": false,
    "orderId": "string",
    "orderNumber": "MZ-123456",
    "totalPaisa": 0,
    "paymentStatus": "UNPAID | PENDING_VERIFICATION"
  }
  ```
- **Error Responses:** `unauthenticated`, `invalid-argument` (`EMPTY_CART`, `INVALID_QTY`, `INVALID_FIELD`), `failed-precondition` (`PRODUCT_UNAVAILABLE`, `OUT_OF_STOCK`).

### `updateOrderStatus`
- **Purpose:** Transitions an order's lifecycle status and appends an audit log entry.
- **Authentication:** Required.
- **Authorization:** Active Staff (`ADMIN` or `SELLER`).
- **Input Schema:** `{ "orderId": "string", "status": "string (1..32)" }`
- **Output Schema:** `{ "orderId": "string", "status": "string" }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`STAFF_REQUIRED`), `invalid-argument`.

### `cancelOrderWithStockRestore`
- **Purpose:** Cancels an order, atomically restores stock if `stockDeducted == true`, appends an `orderStatusEvents` entry, and records an audit log.
- **Authentication:** Required.
- **Authorization:** Active Staff (`ADMIN` or `SELLER`).
- **Input Schema:** `{ "orderId": "string", "reason": "string (1..300)" }`
- **Output Schema:** `{ "orderId": "string", "status": "CANCELLED" }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`STAFF_REQUIRED`), `invalid-argument`, `not-found` (`ORDER_NOT_FOUND`).

### `createInvoice`
- **Purpose:** Issues an idempotent invoice snapshot linked to an order.
- **Authentication:** Required.
- **Authorization:** Active Staff (`ADMIN` or `SELLER`).
- **Input Schema:** `{ "orderId": "string", "operationId": "string (UUID)" }`
- **Output Schema:** `{ "duplicate": false, "invoiceId": "string", "invoiceNumber": "MZ-1234567" }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`STAFF_REQUIRED`), `invalid-argument`, `not-found` (`ORDER_NOT_FOUND`).

### `recordPayment`
- **Purpose:** Idempotently records a payment in integer paisa and marks the order `PAID`.
- **Authentication:** Required.
- **Authorization:** Active Staff (`ADMIN` or `SELLER`).
- **Input Schema:**
  ```json
  {
    "orderId": "string",
    "customerId": "string",
    "method": "string (1..32)",
    "operationId": "string (UUID)",
    "amountPaisa": 100
  }
  ```
- **Output Schema:** `{ "duplicate": false, "paymentId": "string" }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`STAFF_REQUIRED`), `invalid-argument` (`INVALID_AMOUNT`, `INVALID_FIELD`, `INVALID_INTEGER`).

### `verifyOnlinePayment`
- **Purpose:** Approves or rejects a customer-submitted digital payment proof, updates order balances and status, and logs the action.
- **Authentication:** Required.
- **Authorization:** Active `ADMIN` only.
- **Input Schema:**
  ```json
  {
    "paymentId": "string",
    "approved": true,
    "note": "string (optional, max 300)"
  }
  ```
- **Output Schema:** `{ "paymentId": "string", "status": "VERIFIED | REJECTED" }`
- **Error Responses:** `unauthenticated`, `permission-denied` (`ADMIN_REQUIRED`), `invalid-argument`, `not-found` (`PAYMENT_NOT_FOUND`).

### `getCustomerOrders`
- **Purpose:** Returns all orders belonging to the authenticated customer.
- **Authentication:** Required.
- **Authorization:** Signed-in user (strictly filtered by `customerId == request.auth.uid`).
- **Input Schema:** `{}`
- **Output Schema:** `{ "orders": [ /* OrderRecord[] */ ] }`
- **Error Responses:** `unauthenticated`.

---

## 5. Support

### `submitSupportRequest`
- **Purpose:** Creates a new `OPEN` customer support ticket scoped to the caller's UID.
- **Authentication:** Required.
- **Authorization:** Any signed-in user.
- **Input Schema:**
  ```json
  {
    "customerName": "string (1..120)",
    "customerPhone": "string (optional, max 32)",
    "subject": "string (1..120)",
    "message": "string (1..1000)"
  }
  ```
- **Output Schema:** `{ "requestId": "string", "status": "OPEN" }`
- **Error Responses:** `unauthenticated`, `invalid-argument`.
