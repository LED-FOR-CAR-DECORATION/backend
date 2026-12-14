# Flow 1 — Customer purchases product

Phase 1 of the test rewrite: **inventory**. Phase 2 rules: [flow-1-rules.md](flow-1-rules.md). Every step of the Flow 1 diagram mapped to the backend code that runs it.
No rules yet. Rules (Given / When / Then) come in phase 2, after this list is reviewed.

Read against `develop` @ `48875ac`, 2026-12-10. Sources, in order of authority: supersheet **Business Rules** tab (BR-FL1-xx), code, `state-machine-diagram-Order_STATE.drawio.png` (known to be outdated).

Legend: **E** = HTTP endpoint · **J** = scheduled job · **L** = event listener · **W** = webhook called by an outside system

---

## Features by diagram step

### 1. Customer browses products

**F1.1 Catalog browsing** (public, no login)

| Kind | Entry point | Code |
|---|---|---|
| E | `GET /api/store/products` | `ListProductsUseCase` |
| E | `GET /api/store/products/facets` | `GetProductFacetsUseCase` |
| E | `GET /api/store/products/{id}` | `GetProductDetailUseCase` |
| E | `GET /api/store/tags` | `ListStoreTagsUseCase` |
| E | `GET /api/store/products/best-sellers` | `GetBestSellingProductsUseCase` |
| E | `GET /api/store/products/new-led-arrivals` | `GetNewLedArrivalsUseCase` |
| E | `GET /api/store/products/recommendations/cart` (CUSTOMER) | `GetCartRecommendationsUseCase` |

Likely rule topics: only published products visible; stock shown; best-sellers count only paid orders.
Product detail and tags are cached (`StoreProductUpdatedCacheListener`, `StoreStockChangedCacheListener`) — topic: a change by the manager shows up after it is saved.

### 2. Customer adds products to cart

**F1.2 Shopping cart** (CUSTOMER)

| Kind | Entry point | Code |
|---|---|---|
| E | `GET /api/cart` | `ViewCartUseCase` |
| E | `POST /api/cart/items` | `AddCartItemUseCase` |
| E | `PUT /api/cart/items/{itemId}` | `UpdateCartItemQuantityUseCase` |
| E | `DELETE /api/cart/items/{itemId}` | `RemoveCartItemUseCase` |
| E | `DELETE /api/cart` | `ClearCartUseCase` |

Likely rule topics: LED quantity capped by stock (also across bundles sharing the same LED), digital items quantity 1, already-owned characters / bundles, another customer's cart item.

### 3. Customer fills out billing information

**F1.3 Delivery addresses** (CUSTOMER)

| Kind | Entry point | Code |
|---|---|---|
| E | `GET /api/users/me/addresses` | `ListUserAddressesUseCase` |
| E | `POST /api/users/me/addresses` | `AddUserAddressUseCase` |
| E | `PUT /api/users/me/addresses/{id}` | `UpdateUserAddressUseCase` |
| E | `DELETE /api/users/me/addresses/{id}` | `DeleteUserAddressUseCase` |
| E | `PATCH /api/users/me/addresses/{id}/default` | `SetDefaultUserAddressUseCase` |

Likely rule topics: exactly one default, another customer's address, deleting the default.

### 4. Customer purchases order

**F1.4 Checkout** (CUSTOMER)

| Kind | Entry point | Code |
|---|---|---|
| E | `POST /api/orders/checkout` | `CheckoutOrderUseCase` |

What it does today: takes selected cart items → order `PENDING_PAYMENT`, `expiresAt = now + 15 min`, **deducts LED stock immediately**, creates the SePay payment, removes those items from the cart. A 0 VND order skips payment and is settled at once.

### 5. Payment gateway processes transaction

**F1.5 Payment session & status polling** (CUSTOMER)

| Kind | Entry point | Code |
|---|---|---|
| E | `GET /api/payments/{paymentCode}` | `GetPaymentSessionUseCase` |

**F1.6 Payment confirmation**

| Kind | Entry point | Code |
|---|---|---|
| W | `POST /api/payments/webhooks/sepay` (public) | `ProcessSePayWebhookUseCase` → publishes `PaymentSucceededEvent` |
| E | `POST /api/payments/mock-success/{paymentCode}` (public, demo) | `MockPaymentSuccessUseCase` |

Already visible in code: ignores payments not PENDING (so a late payment after expiry is ignored), ignores transfers below the amount.

**F1.7 Payment expiry** — *not drawn on the diagram*

| Kind | Entry point | Code |
|---|---|---|
| J | every 60 s | `ExpirePaymentsScheduler.expirePendingPaymentsAt(now)` → marks payment `EXPIRED`, publishes `PaymentExpiredEvent` |

### 6. System grants digital product access

**F1.8 Order settlement after payment**

| Kind | Entry point | Code |
|---|---|---|
| L | `PaymentSucceededEvent` (target ORDER) | `OrderPaymentEventListener` → `OrderFulfillmentService.completeSettledOrder` |

What it does: `PENDING_PAYMENT` → `PROCESSING` (LED only) / `PARTIALLY_FULFILLED` (LED + digital) / `COMPLETED` (digital only); grants owned characters and activates subscriptions (bundles expanded).

**F1.9 Customer sees what they own** (CUSTOMER)

| Kind | Entry point | Code |
|---|---|---|
| E | `GET /api/customer/characters/owned` | `ListCustomerOwnedCharactersUseCase` |
| E | `GET /api/customer/subscriptions/active` | `CustomerSubscriptionEntitlementService` |
| E | `GET /api/customer/subscriptions/active/all` | `CustomerSubscriptionEntitlementService` |
| E | `GET /api/customer/subscriptions/benefits` | `CustomerSubscriptionEntitlementService` |

### 7. Staff confirms and packages order

**F1.10 Staff order handling** (STAFF / MANAGER / ADMIN)

| Kind | Entry point | Code |
|---|---|---|
| E | `GET /api/management/staff/orders` | `ListStaffOrdersUseCase` |
| E | `GET /api/management/staff/orders/status-counts` | `CountStaffOrdersByStatusUseCase` |
| E | `GET /api/management/staff/orders/{id}` | `GetStaffOrderDetailUseCase` |
| E | `GET /api/management/staff/orders/{id}/fulfillment-options` | `GetOrderFulfillmentOptionsUseCase` |
| E | `POST /api/management/staff/orders/{id}/fulfillment-devices` | `LinkOrderFulfillmentDeviceUseCase` (scan LED unit to order) |
| E | `DELETE /api/management/staff/orders/{id}/fulfillment-devices/{instanceId}` | `UnlinkOrderFulfillmentDeviceUseCase` |
| E | `PATCH /api/management/staff/orders/{id}/delivery-address` | `UpdateStaffOrderDeliveryAddressUseCase` |
| E | `PATCH /api/management/staff/orders/{id}/status` | `UpdateStaffOrderStatusUseCase` |
| E | `POST /api/management/staff/orders/{id}/return-inspection` | `InspectReturnedOrderUseCase` |

Staff status changes allowed today: `PENDING_PAYMENT → CANCELED`, `DELIVERY_FAILED → PROCESSING | REFUND`, `REFUND → REFUNDED`. Cancel/refund restores LED stock; refund also releases linked LED units and revokes granted characters.

### 8. Staff contacts logistics provider

**F1.11 Delivery via AhaMove**

| Kind | Entry point | Code |
|---|---|---|
| E | `POST /api/management/staff/orders/{id}/dispatch` (STAFF/MANAGER/ADMIN) | `DispatchOrderUseCase` |
| W | `POST /api/commerce/webhooks/ahamove` (public) | `ProcessAhamoveWebhookUseCase` |

Webhook mapping today: ASSIGNING/ACCEPTED → `SHIPPING`; IN PROCESS → `SHIPPING`; COMPLETED → `DELIVERED`; CANCELLED/FAILED → `DELIVERY_FAILED`; returned → `DELIVERY_FAILED`.

### 9. Customer receives device

**F1.12 Customer order history & closing the order** (CUSTOMER)

| Kind | Entry point | Code |
|---|---|---|
| E | `GET /api/orders` | `ListOrdersUseCase` |
| E | `GET /api/orders/{id}` | `GetOrderDetailUseCase` |
| E | `POST /api/orders/{id}/confirm-delivery` | `ConfirmOrderDeliveryUseCase` (`DELIVERED → COMPLETED`) |
| E | `POST /api/orders/{id}/cancel` | `CancelOrderUseCase` (`PENDING_PAYMENT → CANCELED`; `PROCESSING / PARTIALLY_FULFILLED → REFUND`; blocked once dispatched) |

---

## Decisions on code vs. rules

Legend for what the test does: **fail** = test describes the correct rule and is expected to fail until the code is fixed (marked `@Disabled("BUG: …")` or tagged `known-bug` so the build stays green) · **pass** = test pins current behaviour.

| # | Rule | Code today | Decision | Test |
|---|---|---|---|---|
| D1 | BR-FL1-03: payment session expires 15 min after checkout; the unpaid order is closed automatically (diagram: `PENDING_PAYMENT → CANCELED`) and its stock hold is released | Payment row becomes `EXPIRED`; nothing in commerce listens to `PaymentExpiredEvent`. Order stays `PENDING_PAYMENT`, LED stock deducted at checkout is never returned | **Bug** (fix later). Expected order status: `CANCELED` (BR-FL1-03 to be reworded) | **fail** |
| D2 | BR-FL1-05 / BR-FL1-11: `DELIVERED → COMPLETED` when the customer confirms **or** 7 days after delivery with no confirmation | Only customer confirm exists; no job | **Bug** (fix later) | **fail** |
| D3 | Diagram: `PROCESSING / PARTIALLY_FULFILLED / DELIVERY_FAILED → REFUNDED` in one step | Two steps: `→ REFUND` (refund owed: stock restored, linked LED units released, granted characters revoked) then staff `REFUND → REFUNDED` (money returned, payment marked refunded). See D3 notes | **Code is the design; diagram outdated** | **pass** |
| D4 | — | `POST /api/payments/mock-success/{code}` is public | **Intended (demo)** | one pass test: only works on a PENDING payment |
| D5 | BR-FL1-09 (**to be reworded**, see below): stock is checked **and deducted at checkout**, and given back when the order expires or is cancelled/refunded before dispatch | Deducted at checkout ✔; given back on customer/staff cancel and refund ✔; **not given back on payment expiry** (same root cause as D1) | **Code is right, rule text outdated.** No new LED unit state needed (see stock model below) | **pass** for checkout/cancel, **fail** for expiry |
| D6 | BR-FL1-10: a job polls AhaMove every 30 min for in-transit orders whose webhook is overdue | Not implemented. If a webhook is lost, the order stays `SHIPPING` forever: staff have no manual `SHIPPING → DELIVERED` | **Keep rule → bug.** Also add a `DELIVERED` LED unit state (delivered, not yet claimed) | **fail** (job + unit state) |
| D7 | BR-FL1-13 (**to be reworded**: email only): invoice email to the customer after successful payment | Not implemented | **Bug** | **fail** |
| D8 | Refunding an order takes back everything it granted | Characters **and subscriptions** are revoked, on both customer cancel and staff → `REFUND` (my first reading was wrong) | **Already correct** | **pass** |
| D9 | BR-FL1-12 says an order is only created after payment succeeds | Contradicts BR-FL1-03 (which expires unpaid orders) and the code | **Rule text outdated → reword** | — |
| D11 | Cancelling an unpaid order should close its payment too | Customer/staff cancel of a `PENDING_PAYMENT` order leaves the payment `PENDING` until it expires; a transfer in that window is accepted and the order stays `CANCELED` | ❓ Q2 in the rules file | — |
| D12 | An order's payment is the order's own | Payments of orders and commissions share `payment_transaction.order_id` with no type column. Order detail/list show the newest payment with that number, and staff `REFUND → REFUNDED` marks every `SUCCESS` payment with that number refunded. Order 42 and commission 42 collide | **Bug** (found in the coverage check) | **fail** (ORD-04, STAFF-31) |
| D13 | A webhook for an old shipment doesn't move the order | After staff send a failed order back to `PROCESSING`, the old tracking number stays on the delivery. A late AhaMove webhook for it still changes the order status (only the delivery update checks the current state) | **Bug** (found in the coverage check) | **fail** (SHIP-19) |
| D14 | Concurrent requests leave one consistent result | No guard on: the same checkout sent twice (CHK-25), two scans filling the last slot (STAFF-27), a scan while the customer cancels (STAFF-28). AhaMove is booked before the order is claimed (Q9) | **Bug** (found in the coverage check) | **fail** / ❓ Q9 |

### D3 notes — the refund paths that actually exist

| From | Who | To | What else happens |
|---|---|---|---|
| `PROCESSING` (paid, LED not shipped) | customer cancel | `REFUND` | LED stock restored |
| `PARTIALLY_FULFILLED` (paid mixed order, LED not shipped) | customer cancel | `REFUND` | LED stock restored, granted characters revoked |
| `DELIVERY_FAILED` | staff | `REFUND` | after return inspection: only intact units go back to stock, damaged ones are decommissioned |
| `REFUND` | staff | `REFUNDED` | payment marked refunded |
| Digital-only order (`COMPLETED` right after payment) | — | cannot be cancelled | matches BR-FL1-01 |

So "refund digital purchases" exists only as part of a mixed order, all or nothing. There is no refund for a digital-only order. That matches BR-FL1-01.

### Payment ↔ order/commission cardinality (for the ERD)

- **Order: 1 payment.** Checkout creates exactly one payment and there is no "pay again" on an expired order. Once D1 is fixed, expiry closes the order, so 1–1 holds.
- **Commission: stays 1–N.** A commission has its initial quote payment plus one payment per paid extra revision (`LMTCMS…` and `LMTREV…` codes).
- Note: the column is named `order_id` but also stores commission and revision ids; the target type is read from the payment code prefix. Worth labelling in the ERD.
- No schema change needed. "An order has at most one payment" becomes a **test rule** instead.

## Test scope recommendation

| Feature | Depth | Why |
|---|---|---|
| F1.2 Cart | **Full** | Stock caps and ownership checks are easy to get wrong and invisible until checkout fails |
| F1.4 Checkout | **Full** | Money, stock, address rules (BR-FL1-04), price snapshot (BR-FL5-03) |
| F1.6 Payment confirmation | **Full** | Money; duplicate, late and short payments |
| F1.7 Payment expiry | **Full** | Time-based; D1 |
| F1.8 Settlement & digital grant | **Full** | What the customer actually receives |
| F1.10 Staff handling (status, link device, inspection) | **Full** | Every allowed and refused transition; BR-FL1-02 |
| F1.11 AhaMove dispatch & webhook | **Full** | Status mapping, out-of-order and repeated webhooks |
| F1.12 Cancel / confirm delivery / auto-complete | **Full** | BR-FL1-01, D2 |
| F1.3 Addresses | **Medium** | One default, ownership, BR-FL1-06 (deleting an address doesn't change an order in transit) |
| F1.9 Owned items lists | **Medium** | Only own items; revoked items disappear |
| F1.12 Order history list/detail | **Medium** | Only own orders; filters |
| F1.1 Catalog list/detail | **Light** | Only published products; out-of-stock flagged (BR-FL1-07) |
| F1.5 Payment session polling | **Light** | Only the owner can read it; status reflects the payment |
| Best-sellers, new arrivals, cart recommendations | **Light (1–2 rules each)** | Only count paid orders; nothing ranked that isn't published |
| Facets, tags list, staff status counts | **Skip or 1 rule** | Plain read-outs; a bug is visible on screen immediately |
| Cache listeners | **Skip** | Infrastructure; covered implicitly when a manager change shows up in the catalog |
| HTTP layer | **1 matrix per controller** | Role → 200/401/403 and a few 400s, no business rules |

## LED unit (led_instance) lifecycle in Flow 1 today

`IN_STOCK` → (staff scans unit into the order, before dispatch) `IN_TRANSIT` → (customer claims by QR, Flow 3) `BOUND`.
Failed delivery: `IN_TRANSIT` → `RETURNED` → `IN_STOCK` / `DECOMMISSIONED` (damaged) / `IN_TRANSIT` (redelivery).
Cancel/refund before dispatch: `IN_TRANSIT` → `IN_STOCK`.

Note: the stock **count** is per LED model and moves at checkout; individual units are only picked when staff scan them. A unit that is delivered but not yet claimed stays `IN_TRANSIT`.

## How LED stock works (answers the D5 question)

- `led_model.stock_quantity` is **its own number**, not a live count of units. It goes **up** when staff stock in new units (`StockInLedInstancesUseCase`, +1 per unit), **down** at checkout, and back **up** on cancel/refund.
- At checkout the system only promises a quantity. **Staff still choose the actual unit** later: the fulfillment options list shows `IN_STOCK` units of that model and staff scan/pick one.
- So deducting at checkout and staff choosing units work together through this invariant, which becomes a test rule:
  **`stock_quantity` = units `IN_STOCK` − units owed to open orders that staff have not scanned yet.**
- A `RESERVED`/`PACKED` unit state is not needed for correctness. BR-FL1-02 already says a scanned unit becomes `IN_TRANSIT`.

⚠️ **D10 (Flow 5, not Flow 1):** the manager's "update LED model" form sets `stockQuantity` to any number, which can break the invariant above. Decide when we do Flow 5.

## Supersheet edits (applied 2026-12-10 in the Google Sheet, Business Rules tab)

| Rule | Cell | New text (Vietnamese, same style) |
|---|---|---|
| BR-FL1-09 | C29 | Hệ thống không khóa tồn kho tại bước thêm và chỉnh sửa số lượng trong giỏ hàng. Khi khách hàng bấm 'Tiến hành đặt hàng' (Proceed to Checkout), hệ thống kiểm tra tồn kho khả dụng của sản phẩm phần cứng và giảm trừ ngay số lượng đặt mua để giữ hàng cho đơn. Số lượng đã giữ được hoàn trả vào tồn kho khi đơn hàng hết hạn thanh toán, hoặc bị hủy/hoàn tiền trước khi bàn giao cho đơn vị vận chuyển. |
| BR-FL1-09 | E29 | Tránh bán vượt tồn kho khi nhiều khách hàng thanh toán cùng lúc, đồng thời không chiếm dụng tồn kho khi khách hàng chỉ để hàng trong giỏ. |
| BR-FL1-09 | I29 | Giảm trừ tồn kho khi tạo đơn (trước khi tạo Payment Intent); hoàn trả khi đơn hết hạn hoặc bị hủy/hoàn tiền trước khi giao vận. |
| BR-FL1-03 | C23 | Phiên giao dịch thanh toán trực tuyến phải tự động hết hạn sau 15 phút kể từ thời điểm khởi tạo đơn hàng nếu hệ thống chưa nhận được phản hồi thanh toán thành công từ cổng thanh toán. Đơn hàng quá hạn sẽ tự động chuyển sang trạng thái "Đã hủy" (Canceled) và số lượng tồn kho đã giữ cho đơn được hoàn trả. |
| BR-FL1-12 | C32 | Mua hàng bắt buộc phải đăng nhập. Đơn hàng được tạo ở trạng thái "Chờ thanh toán" (Pending Payment) khi khách hàng đặt hàng và chỉ được xử lý tiếp sau khi giao dịch thanh toán hoàn tất thành công. |
| BR-FL1-10 | I30 | (append) Khi đơn vị vận chuyển xác nhận giao thành công, thiết bị LED của đơn chuyển sang trạng thái DELIVERED (đã giao, chưa kích hoạt). |
| BR-FL1-13 | C33 | Ngay sau khi thanh toán thành công, hệ thống phải tự động gửi email thông báo hóa đơn đến khách hàng. |

Not changed: **C34**, an unnumbered English copy of BR-FL1-03 that still says "Expired". The sheet would not accept edits to that cell. Update it to the new rule or delete the row.

## Deliverables to update because of these decisions

| Deliverable (Resources tab) | What to change |
|---|---|
| Supersheet, Business Rules tab | Done above, except row 34 |
| State machine diagram: Order | Expired payment → `CANCELED`. Refund is two steps (`REFUND` → `REFUNDED`) from `PROCESSING`, `PARTIALLY_FULFILLED` and `DELIVERY_FAILED`. `DELIVERED` → `COMPLETED` on customer confirm or after 7 days |
| State machine diagram: LED unit | New `DELIVERED` state (delivered, not yet claimed): `IN_TRANSIT` → `DELIVERED` → `BOUND`. Scan → `IN_TRANSIT`; cancel/refund before dispatch → `IN_STOCK` |
| ERD | Order ↔ payment 1–1; commission ↔ payment 1–N; `payment_transaction.order_id` also stores commission and revision ids |
| Flowchart / swimlane (Flow 1) | Payment-expiry branch (order cancelled, stock returned), AhaMove polling fallback, 7-day auto-complete, invoice email |
| Reports (software design document) | Same rule wording as the sheet; the order and LED unit state machines |

