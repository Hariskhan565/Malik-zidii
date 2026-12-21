# Malik Zidii — Release, Operations & Architecture Guide

**Package ID:** `com.malikzidii.pos`  
**Version:** `1.0.0` (`versionCode = 2`)  
**Min SDK:** API 26 (Android 8.0+)  
**Business Model:** Single-shop business management, POS, inventory, billing, and online customer ordering.

---

## 1. Roles & Access Control

All three roles share the same Firebase project, Google Sign-In authentication via Android Credential Manager, and central Cloud Firestore database (`ai-studio-android-malikzid-aea2cc34-b14e-4e9a-959c-aa03b08bcaae`):

1. **ADMIN (Shop Owner)** — Full access to dashboard analytics, categories, products, private cost prices (`productPricing`), variants, sellers & permissions, customers, expenses, reports, support replies, online payment verification, order fulfillment, shop settings, audit logs, and outbox sync.
   - Owner bootstrap email: `mhariskhan231@gmail.com` (one-time atomic claim gated by `shop/bootstrap` and verified email claim).
2. **SELLER (Staff)** — POS billing, barcode/SKU search, discounts capped by Admin's `maxSellerDiscountPercent`, credit sales when customer selected, assigned online order fulfillment (`PENDING` → `CONFIRMED` → `PROCESSING` → `READY` → `OUT_FOR_DELIVERY` → `COMPLETED`), and permitted payment collection. Cannot alter selling prices, cost prices, shop settings, or staff roles.
3. **CUSTOMER (Shopper)** — Browse active products (selling price only — cost prices are strictly blocked by Firestore rules), filter/sort, manage favourites, persistent cart, saved addresses, online checkout with UUID idempotency, payment proof submission (`PENDING_VERIFICATION` only), order tracking timeline, branded PDF invoices, reorder, cancellation requests, and customer support requests.

---

## 2. Admin Setup Checklist

1. Install the app and sign in with the verified owner Google account (`mhariskhan231@gmail.com`).
2. Tap **Claim Owner Admin** once from the Owner Bootstrap card.
3. Open **More → Settings** and configure:
   - Shop name, address, phone, opening hours, and receipt footer.
   - Support Phone & Support WhatsApp number (digits with country code, e.g., `923001234567`).
   - Delivery Fee (PKR) and Free Delivery Threshold (PKR; `0` disables free-delivery threshold).
   - Bank Transfer, JazzCash, and Easypaisa manual payment instructions.
   - Online stock deduction policy: **Reserve on Confirm** (`ON_CONFIRM`) or **Deduct on Submit** (`ON_SUBMIT`).
   - Default Tax %, Seller Max Discount %, Thermal Printer width (`58mm` / `80mm`).
4. Open **Catalog** to add categories, products (selling price + private cost price), variants, and opening stock.

---

## 3. Seller Onboarding Guide

1. Have the employee sign in once with their Google account (defaults to `CUSTOMER` role).
2. As **Admin**, go to **More → Sellers**.
3. Locate the user under *Promote Customer to Seller* and tap **Promote**.
4. Tap the edit icon to fine-tune permissions (`VIEW_PRODUCTS`, `PROCESS_SALES`, `MANAGE_ASSIGNED_ORDERS`, `UPDATE_STOCK`, `RECORD_PAYMENTS`, `VIEW_CUSTOMERS`, `VIEW_PERSONAL_REPORTS`) or deactivate/suspend access at any time.

---

## 4. Customer Experience Guide

- **Home & Catalogue**: Hero banner, search, category chips, sorting (`Featured`, `Price: Low`, `Price: High`, `A–Z`), curated strips (New Arrivals, Featured & Limited Stock, Shop Picks / Order Again), favourite hearts, and variant picker modal.
- **Cart & Checkout**: Persisted per signed-in user in `/customerCarts/{uid}`. Re-reads authoritative Firestore product selling prices, active flag, tax, and live stock inside an atomic transaction on submission. UUID `processedOperations/{operationId}` prevents duplicate orders on retries.
- **Payment Options**: Cash on Delivery (`COD`), Shop Pickup (`CASH`), Bank Transfer, JazzCash, Easypaisa, Cheque, and Other. Manual digital transfers are strictly saved as `PENDING_VERIFICATION` until verified by Admin.
- **Orders & Invoices**: Filter by All/Active/Completed/Cancelled, track status steps, download branded PDF invoices (`FileProvider` share sheet), share plain-text receipts, reorder, or request cancellation while `PENDING`.
- **Support**: Call shop dialer, WhatsApp deep link (`wa.me`), submit support tickets, and view Admin replies.

---

## 5. Firestore Collections Summary

Core Phase 1–3 collections (all protected by deny-by-default `/firestore.rules`):
- `/users/{userId}`, `/admins/{adminId}`, `/shop/{docId}` (`bootstrap`, `settings`)
- `/categories/{categoryId}`, `/products/{productId}`, `/productPricing/{productId}`, `/productVariants/{variantId}`, `/inventoryMovements/{movementId}`
- `/sellers/{sellerId}`, `/customers/{customerId}`
- `/orders/{orderId}`, `/orderItems/{itemId}`, `/orderStatusEvents/{eventId}`
- `/invoices/{invoiceId}`, `/payments/{paymentId}`, `/customerLedger/{entryId}`, `/expenses/{expenseId}`, `/dailyTotals/{dateKey}`
- `/notifications/{notificationId}`, `/userSessions/{sessionId}`, `/auditLogs/{logId}`, `/processedOperations/{operationId}`, `/stockReviewFlags/{flagId}`
- **Phase 3:** `/customerCarts/{userId}`, `/customerAddresses/{addressId}`, `/customerFavorites/{favoriteId}`, `/supportRequests/{requestId}`

---

## 6. Cloud Functions Reference (`backend/functions/src/index.ts`)

Deploy on Firebase Blaze plan via `firebase deploy --only functions`:
- Phase 1/2: `bootstrapAdmin`, `createSeller`, `updateSeller`, `deactivateSeller`, `updateSellerPermissions`, `getAdminDashboard`, `createProduct`, `updateProduct`, `updateInventory`, `createOrder`, `updateOrderStatus`, `createInvoice`, `recordPayment`, `getCustomerOrders`, `getSellerPerformance`, `getSalesReport`
- Phase 3: `submitOnlineOrder`, `verifyOnlinePayment`, `cancelOrderWithStockRestore`, `submitSupportRequest`

> **Manual Firebase Console Setup Required (not automated by platform RPC):**
> - **Firebase Cloud Messaging (FCM)** background push notifications (in-app notifications are live today).
> - **Email/Password Authentication** provider if desired alongside Google Sign-In.
> - **Firebase Storage** bucket rules for multi-photo gallery uploads from device camera/picker.
> - **Firebase Crashlytics** & **App Check** Play Integrity enforcement.
> - **Cloud Functions deployment** (requires Firebase Blaze billing plan).

---

## 7. Security Rules Testing & Verification

Run the rules test suite locally where Node.js and Firebase Emulator CLI are installed:
```bash
npm install --save-dev @firebase/rules-unit-testing
firebase emulators:exec --only firestore "node --test firestore.test.js"
```

---

## 8. Backup, Recovery & Release APK Signing

### Backup & Recovery
- Schedule automated Firestore exports via Google Cloud Scheduler to a GCS bucket in the same region.
- Keep `processedOperations` and `auditLogs` append-only for reconciliation.
- Never hard-delete user, invoice, or payment records; use `DEACTIVATED`, `VOID`, or `REFUNDED` states.

### Signed Release APK Build
The release signing config in `app/build.gradle.kts` reads:
- `KEYSTORE_PATH` (defaults to `${rootDir}/my-upload-key.jks`)
- `STORE_PASSWORD`
- `KEY_PASSWORD`
- `keyAlias = "upload"`

Generate an upload keystore (outside source control!) and build:
```bash
keytool -genkeypair -v -keystore my-upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
export KEYSTORE_PATH=/path/to/my-upload-key.jks
export STORE_PASSWORD=your_store_password
export KEY_PASSWORD=your_key_password
./gradlew :app:assembleRelease
```
Output APK path: `app/build/outputs/apk/release/app-release.apk`.

### Direct APK Download Link & Hosting
This build container cannot host public URLs or access release signing secrets (`my-upload-key.jks`, `STORE_PASSWORD`, `KEY_PASSWORD`). After signing `app-release.apk` locally, publish it safely via **Firebase Hosting** or **Firebase App Distribution**:

1. **Compute SHA-256 checksum:**
   ```bash
   sha256sum app/build/outputs/apk/release/app-release.apk
   ```
2. **Option A — Firebase Hosting Download Page:**
   ```bash
   mkdir -p public/downloads
   cp app/build/outputs/apk/release/app-release.apk public/downloads/malik-zidii-v1.0.0.apk
   firebase init hosting   # set public directory to 'public'
   firebase deploy --only hosting
   ```
   Share `https://<your-firebase-project>.web.app/downloads/malik-zidii-v1.0.0.apk` with your client alongside the SHA-256 checksum.
3. **Option B — Firebase App Distribution (Recommended for Private Testing):**
   ```bash
   firebase appdistribution:distribute app/build/outputs/apk/release/app-release.apk \
     --app <FIREBASE_ANDROID_APP_ID> \
     --groups "shop-owners" \
     --release-notes "Malik Zidii v1.0.0 commercial release"
   ```

**Do not commit keystores or passwords to Git.**
