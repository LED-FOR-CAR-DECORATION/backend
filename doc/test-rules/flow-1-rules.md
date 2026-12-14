# Flow 1 — Customer purchases product: rules (phase 2)

Each row below becomes one test. Read it as: **Given** this starting state, **When** this happens, **Then** this is the expected result. The test asserts the Then column.

**Today's code** says what the code on `develop` does now. "Same" means it already gives the expected result.

Built from the supersheet Business Rules tab (as edited 2026-12-10) and the code on `develop`. Feature list and decisions D1–D14 are in [flow-1-customer-purchase.md](flow-1-customer-purchase.md).

**Status column**
- ✅ **pass**: today's code gives the expected result; the test pins it.
- ❌ **fail**: today's code differs from the expected result. The test is written now and marked as a known bug, so the build stays green.
- ⚠️ **ask**: the expected result depends on a question at the end. Then holds the recommended answer; if you answer differently, Then changes, and so does pass or fail.

**Type column** (as in the team's `Unit Test.xls`): **N** Normal = valid input, expected path · **A** Abnormal = invalid input, refusal, or error · **B** Boundary = exactly at a limit (stock, amount, time cutoff, max count).

**Where the test runs** (so you know what "When" means)
- **UC**: call the use case directly with a real database (H2); only outside systems (SePay, AhaMove, email, file storage) are faked.
- **Job**: call the scheduled job's method with a chosen "now" (no waiting).
- **HTTP**: send a real request through the controller (used only for the role/validation matrix at the end).

Example data used in many rules: LED model **M** has stock 5; LED product **P-LED** sells model M at 1,000,000 VND; character product **P-CHAR**; subscription product **P-SUB** (30 days); bundle **B-LED+CHAR** = 1 × M + 1 character.

---

## F1.2 Shopping cart (UC)

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| CART-01 | Customer has no cart | adds P-LED × 2 | cart exists with one line P-LED × 2; LED stock is **not** reduced | Same | BR-FL1-08, BR-FL1-09 | ✅ | N |
| CART-02 | Cart has P-LED × 2 | adds P-LED × 1 again | still one line, quantity 3 | Same | code | ✅ | N |
| CART-03 | Model M stock is 5 | adds P-LED × 5, then (new cart) × 6 | × 5 accepted; × 6 refused "out of stock" with the remaining count (5), cart unchanged | Same | BR-FL1-07 | ✅ | B |
| CART-04 | Cart has P-LED × 4; stock 5 | adds bundle B-LED+CHAR × 2 (needs 2 more of M) | refused: LED + bundle together need 6 of M | Same | code | ✅ | B |
| CART-05 | Product is a draft / archived | adds it | refused "not available" | Same | BR-FL1-07 | ✅ | A |
| CART-06 | Customer owns the character in P-CHAR | adds P-CHAR | refused "already owned" | Same | code | ✅ | A |
| CART-07 | Customer has an active P-SUB | adds P-SUB | refused "already owned" | Same | code | ✅ | A |
| CART-08 | Customer's P-SUB has expired | adds P-SUB | accepted | Same | code | ✅ | N |
| CART-09 | — | adds P-CHAR × 2, or adds P-CHAR when it's already in the cart | refused: digital items are limited to 1 | Same | code | ✅ | A |
| CART-10 | — | adds B-LED+CHAR × 2 | refused: a bundle with a character is limited to 1 | Same | code | ✅ | A |
| CART-11 | Customer owns every character of a bundle that has no LED | adds the bundle | refused "already owned" | Same | code | ✅ | A |
| CART-12 | Customer owns 1 of the 2 characters in a bundle | adds the bundle | accepted at a reduced price: bundle price × (retail of the items not owned ÷ retail of all items), rounded half-up to whole VND (e.g. 100,000 × 60,000 ÷ 90,000 = 66,666.67 → 66,667) | Same | code ("Complete-Your-Bundle") | ✅ | N |
| CART-13 | Bundle's sale window hasn't started or has ended | adds the bundle | refused "not available" | Same | code | ✅ | A |
| CART-14 | Cart has P-LED × 2 | changes quantity to 5 | quantity 5 | Same | code | ✅ | N |
| CART-15 | Cart has P-LED × 2; stock 5 | changes quantity to 6 | refused; quantity stays 2 | Same | code | ✅ | B |
| CART-16 | Cart has P-CHAR | changes its quantity (any value) | refused: a digital item's quantity can't be changed (it is always 1) | Same | code | ⚠️ Q1 | A |
| CART-17 | Customer A's cart item | customer B changes or removes it | "cart item not found"; A's cart unchanged | Same | code | ✅ | A |
| CART-18 | Cart has 2 lines | removes one | the other line remains | Same | code | ✅ | N |
| CART-19 | Cart has 2 lines | clears the cart | cart is empty | Same | code | ✅ | N |
| CART-20 | Cart has P-LED × 4; stock drops to 2 | customer views the cart | line is lowered to 2 and the response lists the adjustment (reason "reduced") | Same | code | ✅ | B |
| CART-21 | Cart has P-LED × 3; stock drops to 0 | customer views the cart | line becomes quantity 0, reason "out of stock"; line is kept | Same | code | ✅ | B |
| CART-22 | Line was set to 0 by CART-21; stock comes back | customer views the cart | line goes back to quantity 1 | Same | code | ✅ | B |
| CART-23 | A product in the cart is later unpublished | customer views the cart | line is kept and flagged unavailable | Same | BR-FL1-07 | ✅ | A |
| CART-24 | Cart has P-LED × 2 added at 1,000,000; manager then raises the price to 1,200,000 | customer views the cart | line shows unit price 1,200,000 and subtotal 2,400,000 (the current price, not the price when added) | Same | code | ✅ | N |
| CART-25 | Bundle of 2 characters whose items have no retail price; customer owns 1 | adds the bundle | price = bundle price × 1 ÷ 2 (split by item count), rounded to whole VND | Same | code | ✅ | B |
| CART-26 | Customer owns version 1 of a character; a bundle contains version 2 of the same character | adds the bundle | that character counts as owned: reduced price as in CART-12, or "already owned" as in CART-11 | Same for bundles. A single P-CHAR for version 2 is not refused (Q6) | code | ✅ | N |

## F1.3 Delivery addresses (UC)

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| ADDR-01 | Customer has no address | adds one (default not ticked) | it becomes the default anyway | Same | code | ✅ | B |
| ADDR-02 | Customer has a default address A | adds B with default ticked | B is default, A is not; exactly one default | Same | code | ✅ | N |
| ADDR-03 | Default A and address B | sets B as default | B is default, A is not | Same | code | ✅ | N |
| ADDR-04 | Default A and address B (B updated most recently) | deletes A | A is hidden from the list; B becomes default | Same | code | ✅ | N |
| ADDR-05 | Customer has only one address | deletes it | list is empty, no error | Same | code | ✅ | B |
| ADDR-06 | Customer A's address | customer B updates, deletes or sets it default | "address not found"; nothing changes | Same | code | ✅ | A |
| ADDR-07 | — | lists addresses | only own, not deleted; default first, then most recently updated | Same | code | ✅ | N |
| ADDR-08 | An order was placed to address A | customer edits or deletes A | the order's delivery address is unchanged | Same | BR-FL1-06 | ✅ | N |
| ADDR-09 | Account is locked | any address action | refused | Same | code | ✅ | A |

## F1.4 Checkout (UC)

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| CHK-01 | Cart has P-LED × 2; stock 5 | checks out with a saved address | order `PENDING_PAYMENT`; expires at now + 15 min; stock of M is 3; one PENDING payment for the order total; the checked-out line is removed from the cart | Same | BR-FL1-03, BR-FL1-09 | ✅ | N |
| CHK-02 | Cart has 2 lines | checks out only one of them | the other line stays in the cart | Same | code | ✅ | N |
| CHK-03 | Stock of M is 1 | checks out P-LED × 2 | refused "insufficient stock"; no order, no payment; stock still 1; cart unchanged | Same | BR-FL1-09 | ✅ | A |
| CHK-04 | Two customers each check out the last unit of M at the same time | both submit | exactly one order is created; stock is 0, never negative | Same | BR-FL1-09 | ✅ | B |
| CHK-05 | Order contains an LED or an LED bundle | checks out with no address and no shipping details | refused "delivery address required" | Same | BR-FL1-04 | ✅ | A |
| CHK-06 | Cart has only P-CHAR / P-SUB | checks out with no address | accepted; order has no delivery | Same | BR-FL1-04 | ✅ | N |
| CHK-07 | — | any checkout | shipping fee is 0 | Same | BR-FL1-04 | ✅ | N |
| CHK-08 | — | checks out using another customer's address id | refused "address not found" | Same | code | ✅ | A |
| CHK-09 | — | checks out with typed-in shipping details | order delivery holds those details | Same | code | ✅ | N |
| CHK-10 | Cart line price was 100,000; product price is now 120,000 | checks out | order line price is 120,000 (price at checkout) | Same | code | ✅ | N |
| CHK-11 | Order was placed at 120,000 | manager changes the price to 150,000 | the order line still shows 120,000 | Same | BR-FL5-03 | ✅ | N |
| CHK-12 | — | checks out cart item ids that aren't in the customer's cart | refused; nothing created | Same | code | ✅ | A |
| CHK-13 | Product was unpublished after being added | checks out that line | refused "not available" | Same | BR-FL1-07 | ✅ | A |
| CHK-14 | Line quantity is 0 (CART-21) | checks it out | refused "out of stock" | Same | code | ✅ | B |
| CHK-15 | Customer bought P-CHAR after adding it to the cart | checks out P-CHAR | refused "already owned" | Same | code | ✅ | A |
| CHK-16 | Cart has P-CHAR and a bundle containing the same character | checks out both | refused "duplicate character" | Same | code | ✅ | A |
| CHK-17 | Cart has only items whose total is 0 VND | checks out | no payment is created; order is settled at once, as in SETTLE-* | Same | code | ✅ | B |
| CHK-18 | — | any checkout | the order has at most one payment | Same | ERD decision | ✅ | N |
| CHK-19 | Not logged in | checks out | 401 (HTTP matrix) | Same | BR-FL1-12 | ✅ | A |
| CHK-20 | Cart: P-LED × 2 at 1,000,000; P-SUB at 99,000; B-LED+CHAR at a reduced 450,000 (CART-12) | checks out all three | subtotal 2,549,000; shipping 0; total = subtotal; payment amount = total; each order line keeps its own unit price | Same | BR-FL1-04, code | ✅ | N |
| CHK-21 | Bundle added at full price; customer then buys one of its characters on its own | checks out the bundle | bundle price is worked out again at checkout (reduced, CART-12 formula), not taken from the cart | Same | code | ✅ | N |
| CHK-22 | Cart: P-LED of model M × 1 (stock 5) and P-LED of model N × 2 (stock 1) | checks out | refused "insufficient stock"; stock of M is still 5 (all or nothing) | Same | BR-FL1-09 | ✅ | B |
| CHK-23 | Bundle's sale window ended after it was added to the cart | checks out that line | refused "not available" | Same | code | ✅ | A |
| CHK-24 | Customer has an unpaid (`PENDING_PAYMENT`) order containing P-CHAR | adds P-CHAR again and checks out | refused: the item is already in an unpaid order (until that order is paid, cancelled or expired). Same for P-SUB | Accepted: two unpaid orders for the same character. If both are paid, the second grants nothing and the money is kept | code | ⚠️ Q6 | A |
| CHK-25 | Cart has P-LED × 2 | the same checkout request is sent twice at the same moment (double click) | exactly one order; stock reduced once | Both requests read the cart lines before either deletes them, so two orders can be created and stock reduced twice | BR-FL1-09 | ❌ | B |

## F1.5 Payment status polling (UC)

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| PAYQ-01 | Customer's own pending payment | reads it | status `PENDING` with QR details and expiry time | Same | code | ✅ | N |
| PAYQ-02 | Payment still `PENDING` in the database but its expiry time has passed | reads it | status shown as `EXPIRED` | Same | code | ✅ | B |
| PAYQ-03 | Order was cancelled while payment is `PENDING` | reads it | status shown as `CANCELLED` | Same | code | ✅ | N |
| PAYQ-04 | Another customer's payment | reads it | refused (403) | Same | code | ✅ | A |
| PAYQ-05 | Unknown code | reads it | "not found" | Same | code | ✅ | A |

## F1.6 Payment confirmation (UC: SePay webhook, mock-success)

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| PAY-01 | Pending payment for 1,000,000 | SePay sends an incoming transfer of 1,000,000 with the payment code | payment `SUCCEEDED` with paid time; order settled (SETTLE-*) | Same | code | ✅ | N |
| PAY-02 | Same | transfer is 1,200,000 (overpaid) | accepted as PAY-01 | Same | code | ✅ | B |
| PAY-03 | Same | transfer is 999,999 (1 VND short) | ignored; payment stays `PENDING` | Same | code | ✅ | B |
| PAY-04 | PAY-01 already processed | SePay re-sends the same transaction id | ignored; settlement doesn't run twice (no second character, no second subscription) | Same | code | ✅ | A |
| PAY-05 | Payment is `EXPIRED` | transfer arrives | ignored; payment stays `EXPIRED`; order unchanged | Same | BR-FL1-03 | ✅ | A |
| PAY-06 | — | webhook with a wrong or missing API key | refused; nothing changes | Same | code | ✅ | A |
| PAY-07 | — | outgoing transfer, or SePay's test call (id ≤ 0) | ignored | Same | code | ✅ | A |
| PAY-08 | — | transfer whose content matches no payment | answered "unmatched"; nothing changes | Same | code | ✅ | A |
| PAY-09 | Pending payment (demo) | mock-success is called | same result as PAY-01 | Same | D4 | ✅ | N |
| PAY-10 | Payment `EXPIRED` | mock-success is called | refused "no longer payable"; order unchanged | Same | D4 | ✅ | A |
| PAY-11 | Payment already `SUCCEEDED` | mock-success is called again | no change; settlement doesn't run twice | Same | D4 | ✅ | A |
| PAY-12 | Customer cancelled the `PENDING_PAYMENT` order 2 min ago | transfer arrives | transfer ignored, because cancelling the order also cancelled its payment; order stays `CANCELED` | Payment becomes `SUCCEEDED`, order stays `CANCELED`, customer gets nothing | D11 | ⚠️ Q2 | A |
| PAY-13 | Pending payment for 1,000,000 | two transfers arrive: 600,000, then 400,000 | both ignored; payment stays `PENDING` (part payments are not added up) | Same | code | ⚠️ Q8 | B |
| PAY-14 | PAY-01 already processed | customer transfers 1,000,000 again (new SePay transaction id) | ignored; order settled only once | Same. Nothing records the extra money for a refund (Q8) | code | ⚠️ Q8 | A |
| PAY-15 | Pending payment expires at 10:15:00; the expiry job has not run yet | transfer arrives at 10:15:30 | ignored as in PAY-05, whether or not the job has run yet (the transfer came after the expiry time) | Accepted and the order settled if the job hasn't run yet; ignored if it has | BR-FL1-03 | ⚠️ Q7 | B |
| PAY-16 | Pending payment | SePay webhook and mock-success (or the same webhook twice) run at the same moment | payment `SUCCEEDED` once; settlement runs once | Same | code | ✅ | B |
| PAY-17 | Pending payment past its expiry time | a transfer arrives at the same moment the expiry job runs | exactly one wins: `SUCCEEDED` + order settled, or `EXPIRED` + transfer ignored. Never both | Same | BR-FL1-03 | ✅ | B |
| PAY-18 | `PENDING_PAYMENT` order | a transfer arrives at the same moment the customer cancels | exactly one wins: order settled and the cancel refused "status changed", or order `CANCELED` (for the transfer, see PAY-12) | Same | code | ✅ | B |
| PAY-19 | Pending payment | transfer whose payment code appears in lower case inside the description text | matched and processed as PAY-01 | Same | code | ✅ | N |

## F1.7 Payment expiry (Job)

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| EXP-01 | Order checked out at 10:00 (pending, expires 10:15:00) | job runs at exactly 10:15:00 | nothing changes | Same | BR-FL1-03 | ✅ | B |
| EXP-02 | Same | job runs at 10:15:01 | payment `EXPIRED` | Same | BR-FL1-03 | ✅ | B |
| EXP-03 | Same | job runs at 10:16 | order `CANCELED` | Order stays `PENDING_PAYMENT`; only the payment becomes `EXPIRED` | BR-FL1-03, D1 | ❌ | N |
| EXP-04 | Order held 2 of M (stock went 5 → 3) | job runs at 10:16 | stock of M is back to 5 | Stock stays 3 | BR-FL1-03, BR-FL1-09, D1 | ❌ | N |
| EXP-05 | Payment already `SUCCEEDED` | job runs after the expiry time | nothing changes | Same | code | ✅ | A |
| EXP-06 | EXP-02 already ran | job runs again | nothing changes; stock not restored twice | Same for the payment; closing the order and returning stock don't exist yet (D1) | code | ✅ (payment) / ❌ (order, stock) | B |
| EXP-07 | Two orders past expiry; closing one of them fails | job runs | the other order is still cancelled and its stock returned | Closing the order doesn't exist yet (D1). The job expires every payment in one transaction, so once it does, one failure would undo them all | D1 | ❌ | A |

## F1.8 Settlement after payment (UC: listener)

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| SETTLE-01 | Order with only P-LED | payment succeeds | order `PROCESSING`; nothing granted | Same | code | ✅ | N |
| SETTLE-02 | Order with only P-CHAR | payment succeeds | order `COMPLETED`; customer owns the character | Same | code | ✅ | N |
| SETTLE-03 | Order with only P-SUB | payment succeeds | order `COMPLETED`; subscription active from now, ends now + 30 days | Same | code | ✅ | N |
| SETTLE-04 | Order with P-LED and P-CHAR | payment succeeds | order `PARTIALLY_FULFILLED`; character owned | Same | code | ✅ | N |
| SETTLE-05 | Order with B-LED+CHAR | payment succeeds | order `PARTIALLY_FULFILLED`; the bundle's character is owned | Same | code | ✅ | N |
| SETTLE-06 | Bundle has a character the customer already owns | payment succeeds | not granted twice | Same | code | ✅ | B |
| SETTLE-07 | Order is no longer `PENDING_PAYMENT` | a success event arrives | nothing changes | Same | code | ✅ | A |
| SETTLE-08 | A commission payment succeeds | event arrives | orders are untouched | Same | code | ✅ | A |
| SETTLE-09 | Any order | payment succeeds | one invoice email is sent to the customer: order id, items, total | No email is sent | BR-FL1-13, D7 | ❌ | N |
| SETTLE-10 | Payment succeeded | — | LED stock is not reduced again (it was reduced at checkout) | Same | BR-FL1-09 | ✅ | N |
| SETTLE-11 | Order with a bundle that has only characters | payment succeeds | order `COMPLETED`; the characters are owned | Same | code | ✅ | N |
| SETTLE-12 | Order with a bundle that has only LEDs | payment succeeds | order `PROCESSING`; nothing granted | Same | code | ✅ | N |
| SETTLE-13 | Customer has active plan P-SUB-A | buys a different plan P-SUB-B and pays | both plans active; benefits are the better of the two | Same | code | ✅ | N |

## F1.9 What the customer owns (UC)

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| OWN-01 | Customer owns 2 characters, 1 revoked | lists owned characters | 1 shown | Same | code | ✅ | N |
| OWN-02 | Another customer's characters | lists owned characters | not shown | Same | code | ✅ | A |
| OWN-03 | 30-day plan activated exactly 30 days ago | lists active subscriptions | not shown | Same | code | ✅ | B |
| OWN-04 | Lifetime subscription | lists active subscriptions | shown, no end date | Same | code | ✅ | N |
| OWN-05 | Two active plans with 3 and 5 free revisions | reads benefits | bonus 5 (the best of the active plans); revisions allowed = 1 default + 5 = 6; mobile profiles and DIY designs never below the default 3 | Same | code | ✅ | N |

## F1.10 Staff order handling (UC)

**Linking LED units (BR-FL1-02)**

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| STAFF-01 | `PROCESSING` order for P-LED × 2 (LED only); unit U1 of M is `IN_STOCK` | staff scans U1 | U1 `IN_TRANSIT` and linked; progress 1/2; order stays `PROCESSING`; stock count of M unchanged | Order becomes `PARTIALLY_FULFILLED` while 1/2 are linked | BR-FL1-02, stock model | ⚠️ Q3 | N |
| STAFF-02 | Mixed order (P-LED × 2 + P-CHAR), `PARTIALLY_FULFILLED` after payment | staff scans both units | progress 2/2; order stays `PARTIALLY_FULFILLED` (its character is already delivered) | Order becomes `PROCESSING` once 2/2 are linked | code | ⚠️ Q3 | N |
| STAFF-03 | All units already linked | staff scans one more | refused (conflict) | Same | code | ✅ | B |
| STAFF-04 | U1 is linked to another order, or isn't `IN_STOCK` | staff scans U1 | refused | Same | code | ✅ | A |
| STAFF-05 | Unit of a different model than the order needs | staff scans it | refused | Same | code | ✅ | A |
| STAFF-06 | Order is `PENDING_PAYMENT`, `SHIPPING`, or digital-only | staff scans a unit | refused | Same | code | ✅ | A |
| STAFF-07 | U1 linked to a `PROCESSING` order | staff unlinks U1 | link removed; U1 `IN_STOCK`; order status unchanged | Order becomes `PARTIALLY_FULFILLED` | code | ⚠️ Q3 | N |
| STAFF-08 | Order item that belongs to another order | staff scans a unit against it | refused "item does not belong to this order" | Same | code | ✅ | A |
| STAFF-09 | U1 is `IN_STOCK` | two staff scan U1 into two different orders at the same moment | one link succeeds; the other is refused "not in stock" | Same | code | ✅ | B |

**Status changes by staff**

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| STAFF-10 | `PENDING_PAYMENT` holding 2 of M | staff sets `CANCELED` | order `CANCELED`; stock +2 | Same | code | ✅ | N |
| STAFF-11 | Any status other than those allowed below | staff sets any status | refused; nothing changes. Allowed: `PENDING_PAYMENT→CANCELED`, `DELIVERY_FAILED→PROCESSING / REFUND`, `REFUND→REFUNDED` | Same | code | ✅ | A |
| STAFF-12 | `DELIVERY_FAILED`, return not inspected yet | staff sets `PROCESSING` (redeliver) | refused "inspect first" | Same | code | ✅ | A |
| STAFF-13 | `DELIVERY_FAILED`, inspected, both units intact | staff sets `PROCESSING` | order `PROCESSING`; units `IN_TRANSIT` again; stock unchanged | Same | code | ✅ | N |
| STAFF-14 | Inspected, 1 of 2 units damaged; stock of M ≥ 1 | staff sets `PROCESSING` | order `PARTIALLY_FULFILLED`; stock −1 for the replacement | Same | code | ✅ | N |
| STAFF-15 | Same, stock of M is 0 | staff sets `PROCESSING` | refused "insufficient stock"; nothing changes | Same | code | ✅ | A |
| STAFF-16 | Order already delivered 3 times (1 + 2 redeliveries) | staff sets `PROCESSING` | refused "max redelivery attempts" | Same | code | ✅ | B |
| STAFF-17 | `DELIVERY_FAILED`, inspected, 1 intact + 1 damaged | staff sets `REFUND` | order `REFUND`; stock +1 (intact only); intact unit `IN_STOCK`; granted characters and subscriptions revoked | Same | code | ✅ | N |
| STAFF-18 | `DELIVERY_FAILED`, not inspected | staff sets `REFUND` | order `REFUND`; stock restored in full; linked units `IN_STOCK` | Same | code | ✅ | N |
| STAFF-19 | `REFUND` | staff sets `REFUNDED` | order `REFUNDED`; payment `REFUNDED` | Same | D3 | ✅ | N |

**Return inspection and address**

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| STAFF-20 | `DELIVERY_FAILED` with U1, U2 linked | staff inspects, marks U2 damaged | U2 `DECOMMISSIONED` and unlinked; U1 `RETURNED`; delivery marked inspected | Same | code | ✅ | N |
| STAFF-21 | Same | staff marks a unit damaged that isn't on this order | refused; nothing changes | Same | code | ✅ | A |
| STAFF-22 | Order not `DELIVERY_FAILED` | staff inspects | refused | Same | code | ✅ | A |
| STAFF-23 | `PROCESSING`, not dispatched | staff changes the delivery address | order delivery shows the new address | Same | code | ✅ | N |
| STAFF-24 | `SHIPPING` | staff changes the delivery address | refused | Same | code | ✅ | A |
| STAFF-25 | `DELIVERY_FAILED` | staff changes the delivery address | accepted (so the redelivery goes to the corrected address) | Same | code | ✅ | N |
| STAFF-26 | Redelivery was dispatched (attempt 2) and failed again | staff sets `PROCESSING` without inspecting again | refused "inspect first" (dispatch clears the earlier inspection) | Same | code | ✅ | B |

**Races, access and options**

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| STAFF-27 | Order item needs 2 units, 1 linked | two staff scan two different units at the same moment | exactly 2 linked; the extra scan refused | The count check and the insert are separate, so 3 can be linked | code | ❌ | B |
| STAFF-28 | `PROCESSING` order needing 2 units | staff scans a unit at the same moment the customer cancels | one wins: the cancel is refused, or the order is `REFUND` with every unit back `IN_STOCK` | The scan saves the order status without checking it, so it can overwrite `REFUND` and leave the unit linked and `IN_TRANSIT` | code | ❌ | B |
| STAFF-29 | `REFUND` | two staff set `REFUNDED` at the same moment | one succeeds, the other is refused "status changed"; payment marked refunded once | Same | code | ✅ | B |
| STAFF-30 | Staff account deactivated, token still valid | any staff order action | refused | Same | code | ✅ | A |
| STAFF-31 | Order 42 and commission 42 are both paid (their payments share the `order_id` column) | staff moves order 42 `REFUND → REFUNDED` | only the order's payment becomes `REFUNDED`; commission 42's payment is unchanged | Every `SUCCESS` payment with `order_id` 42 is marked `REFUNDED`, commission 42's included | ERD note | ❌ | A |
| STAFF-32 | `PROCESSING` order needing 2 of model M | staff opens the fulfillment options | lists only `IN_STOCK` units of M, with the in-stock count | Same | code | ✅ | N |

## F1.11 Dispatch and AhaMove (UC with a fake AhaMove)

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| SHIP-01 | `PROCESSING`, all units linked | staff dispatches | AhaMove is called once; order `SHIPPING`; delivery `ASSIGNED` with tracking number | Same | BR-FL1-02 | ✅ | N |
| SHIP-02 | 1 of 2 units linked | staff dispatches | refused "1/2 linked"; AhaMove not called | Same | BR-FL1-02 | ✅ | A |
| SHIP-03 | Order already `SHIPPING` | staff dispatches again | refused; AhaMove not called | Same | code | ✅ | A |
| SHIP-04 | AhaMove call fails | staff dispatches | order stays `PROCESSING`; no tracking number | Same | code | ✅ | A |
| SHIP-05 | Order `PENDING_PAYMENT`, `DELIVERY_FAILED` (must go through redelivery first), or digital-only | staff dispatches | refused; AhaMove not called | Same | code | ✅ | A |
| SHIP-06 | `PROCESSING`, all units linked | two staff dispatch at the same moment | one dispatch succeeds; the other is refused before AhaMove is called; AhaMove booked once | AhaMove is booked twice and only one tracking number is saved; the other booking is left active | code | ⚠️ Q9 | B |
| SHIP-07 | Staff dispatch is waiting for AhaMove's reply | customer cancels in that window | one wins: the cancel is refused because the order is being dispatched, or the dispatch is refused and nothing stays booked with AhaMove | The cancel succeeds (no tracking number yet), the dispatch then fails, and the AhaMove booking is left active | BR-FL1-01 | ⚠️ Q9 | B |
| SHIP-10 | `SHIPPING` | AhaMove webhook "IN PROCESS" | order `SHIPPING`; delivery `SHIPPING` | Same | BR-FL1-10 | ✅ | N |
| SHIP-11 | `SHIPPING` | webhook "COMPLETED" | order `DELIVERED`; delivered time = AhaMove's complete time | Same | BR-FL1-10 | ✅ | N |
| SHIP-12 | `SHIPPING` | webhook "COMPLETED" | linked units become `DELIVERED` (new unit state) | Units stay `IN_TRANSIT` (there is no `DELIVERED` unit state) | D6 | ❌ | N |
| SHIP-13 | `SHIPPING` | webhook "CANCELLED" / "FAILED", or "COMPLETED" where the drop-off failed | order `DELIVERY_FAILED`; linked units `RETURNED`; failure reason saved | Same | code | ✅ | A |
| SHIP-14 | `SHIPPING` | webhook with sub-status "RETURNED" | same as SHIP-13; delivery `RETURNED` | Same | code | ✅ | A |
| SHIP-15 | Order `DELIVERED` | a late "IN PROCESS" webhook arrives | ignored; order stays `DELIVERED` | Same | code | ✅ | B |
| SHIP-16 | Order `CANCELED`, `COMPLETED`, `REFUND` or `REFUNDED` | any webhook | ignored | Same | code | ✅ | A |
| SHIP-17 | — | webhook with a wrong token, or an unknown tracking number | refused / "unmatched"; nothing changes | Same | code | ✅ | A |
| SHIP-18 | — | webhook with an unknown status | ignored | Same | code | ✅ | A |
| SHIP-19 | Order back in `PROCESSING` for redelivery; the delivery still holds the old tracking number | a late webhook for the previous shipment arrives ("IN PROCESS", "COMPLETED" or "FAILED") | ignored; order stays `PROCESSING`, units stay `IN_TRANSIT` | The order status changes even though the delivery status refuses the change, so the order can jump to `SHIPPING`, `DELIVERED` or `DELIVERY_FAILED` with no shipment | code | ❌ | B |
| SHIP-20 | `SHIPPING`, last AhaMove update 30+ min ago and no webhook since | polling job runs; fake AhaMove says "COMPLETED" | same result as SHIP-11 | No polling job: the order stays `SHIPPING` | BR-FL1-10, D6 | ❌ | B |
| SHIP-21 | `SHIPPING`, last update 10 min ago | polling job runs | AhaMove not asked | No polling job | BR-FL1-10, D6 | ❌ | B |
| SHIP-22 | `SHIPPING` | webhook "COMPLETED" with the complete time in seconds, in milliseconds, or missing | delivered time read correctly in both units; missing → the time the webhook was received. This starts the 7-day clock (DONE-03/04) | Same | code | ✅ | B |
| SHIP-23 | Dispatch got AhaMove's reply but has not saved it yet | AhaMove's "ASSIGNING" webhook arrives first | answered "unmatched"; once dispatch saves, order `SHIPPING`, delivery `ASSIGNED` | Same | code | ✅ | B |

## F1.12 Customer order history and closing the order (UC / Job)

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| ORD-01 | Customer has 3 orders; another customer has 1 | lists orders | 3, newest first | Same | code | ✅ | N |
| ORD-02 | Another customer's order | reads its detail | "order not found" | Same | code | ✅ | A |
| ORD-03 | `PENDING_PAYMENT` with a pending payment | reads detail | payment info (code, QR) included | Same | code | ✅ | N |
| ORD-04 | Customer A has order 42; customer B has commission 42 with a newer payment | A reads order 42 (detail or list) | shows the order's own payment, never commission 42's | The newest payment with `order_id` 42 is shown whatever it belongs to, so A sees B's payment code, QR and amount | ERD note | ❌ | A |
| CXL-01 | `PENDING_PAYMENT` holding 2 of M | customer cancels | order `CANCELED`; stock +2 | Same | BR-FL1-01 | ✅ | N |
| CXL-02 | `PROCESSING`, 1 unit linked, not dispatched | customer cancels | order `REFUND`; stock restored; linked unit `IN_STOCK` | Same | BR-FL1-01 | ✅ | N |
| CXL-03 | `PARTIALLY_FULFILLED` mixed order (LED + character + subscription) | customer cancels | order `REFUND`; stock restored; character and subscription revoked | Same | BR-FL1-01, D8 | ✅ | N |
| CXL-04 | `SHIPPING`, `DELIVERED` or `COMPLETED` | customer cancels | refused; nothing changes | Same | BR-FL1-01 | ✅ | A |
| CXL-05 | Digital-only order (`COMPLETED`) | customer cancels | refused | Same | BR-FL1-01 | ✅ | A |
| CXL-06 | `PROCESSING` but already has a tracking number | customer cancels | refused "already dispatched" | Same | BR-FL1-01 | ✅ | A |
| CXL-07 | Another customer's order | customer cancels | "order not found" | Same | code | ✅ | A |
| CXL-08 | `PARTIALLY_FULFILLED` order with B-LED+CHAR × 1 (holds 1 of M) | customer cancels | order `REFUND`; stock of M +1 (bundle's LED count × quantity); the bundle's character revoked; delivery marked `RETURNED` | Same | code | ✅ | N |
| CXL-09 | Customer account locked, token still valid | adds to cart, checks out or cancels | refused, as for address actions (ADDR-09) | Allowed: only the address actions check whether the account is active | code | ⚠️ Q10 | A |
| DONE-01 | `DELIVERED` | customer confirms receipt | order `COMPLETED` | Same | BR-FL1-05 | ✅ | N |
| DONE-02 | Not `DELIVERED` | customer confirms receipt | refused | Same | code | ✅ | A |
| DONE-03 | Delivered at day 0 | auto-complete job runs at day 6, 23:59 later | still `DELIVERED` | No auto-complete job (D2) | BR-FL1-05, D2 | ❌ | B |
| DONE-04 | Delivered at day 0 | job runs exactly 7 days later | order `COMPLETED` | No job: the order stays `DELIVERED` until the customer confirms | BR-FL1-05, D2 | ❌ | B |
| DONE-05 | Delivered at day 0 | job runs at day 5 (48 h before) | one reminder email sent to the customer; order still `DELIVERED` | No job, no reminder | BR-FL1-05 | ❌ Q4 | B |
| DONE-06 | Customer confirmed at day 3 | job runs at day 7 | nothing changes, no email | No job (D2) | BR-FL1-05 | ❌ | N |
| DONE-07 | Another customer's `DELIVERED` order | customer confirms receipt | "order not found" | Same | code | ✅ | A |
| DONE-08 | `DELIVERED`, day 7 | customer confirms at the same moment the auto-complete job runs | order `COMPLETED` once; no error shown to the customer | No job (D2); the customer's confirm alone works (DONE-01) | BR-FL1-05, D2 | ❌ | B |

## Stock bookkeeping across the whole flow (UC)

One end-to-end test that checks the rule from the D5 notes: **stock of a model = its `IN_STOCK` units − units promised to open orders that staff haven't scanned yet**.

| ID | Steps | Then (expected) | Today's code | Status | Type |
|---|---|---|---|---|---|
| STOCK-01 | Stock in 5 units of M → checkout 2 → pay → scan 1 → scan 1 → dispatch | after each step, the rule holds (stock 5 → 3 → 3 → 3 → 3 → 3; `IN_STOCK` units 5 → 5 → 5 → 4 → 3 → 3) | Same | ✅ | N |
| STOCK-02 | Stock in 5 → checkout 2 → pay → scan 1 → customer cancels | stock 5; 5 units `IN_STOCK` | Same | ✅ | N |
| STOCK-03 | Stock in 5 → checkout 2 → payment expires | stock 5; order `CANCELED` | Stock stays 3; order stays `PENDING_PAYMENT` | ❌ (D1) | N |
| STOCK-04 | Stock in 5 → checkout 2 → pay → scan 2 → dispatch → delivery fails → inspect (U2 damaged) → redeliver → scan a replacement | the rule holds after each step; ends with stock 2, 2 units `IN_STOCK`, U2 `DECOMMISSIONED` | Same | ✅ | N |

## Light checks: catalog and storefront (UC)

| ID | Given | When | Then (expected) | Today's code | Source | Status | Type |
|---|---|---|---|---|---|---|---|
| CAT-01 | Products: published, draft, archived | lists products | only the published one | Same | BR-FL1-07 | ✅ | N |
| CAT-02 | Archived product | opens its detail page directly | shown (so links from old orders work) | Same | code | ✅ | N |
| CAT-03 | Draft product | opens its detail page | "not found" | Same | BR-FL1-07 | ✅ | A |
| CAT-04 | P-LED with stock 0 | lists products | shown with stock 0 (the frontend shows "out of stock") | Same | BR-FL1-07 | ✅ | B |
| CAT-05 | Orders: one `PROCESSING`, one `COMPLETED`, one `CANCELED`, one `PENDING_PAYMENT`, one `REFUNDED` | best-sellers | only the `PROCESSING` and `COMPLETED` orders' products are counted | Same | code | ✅ | N |
| CAT-06 | An order in `REFUND` (money not yet returned) | best-sellers | not counted as sold | Counted as sold | code | ⚠️ Q5 | N |
| CAT-07 | — | best-sellers with limit 50 | at most 20 returned | Same | code | ✅ | B |

## HTTP matrix (one test class per controller)

Only who may call what, and that bad input gives 400. No business rules here.

| Controller | Anonymous | CUSTOMER | STAFF / MANAGER / ADMIN | 400 cases |
|---|---|---|---|---|
| Store catalog (`/api/store/**`) | 200 | 200 | 200 | — |
| Cart recommendations | 401 | 200 | 403 | — |
| Cart (`/api/cart/**`) | 401 | 200 | 403 | quantity < 1, missing product id |
| Addresses (`/api/users/me/addresses/**`) | 401 | 200 | 403 | missing name/phone/address/coordinates |
| Orders (`/api/orders/**`) incl. checkout | 401 | 200 | 403 | empty item list, missing payment gateway |
| Payment session (`/api/payments/{code}`) | 401 | 200 | 403 | — |
| SePay webhook, mock-success, AhaMove webhook | reachable without login | — | — | malformed body |
| Staff orders (`/api/management/staff/orders/**`) | 401 | 403 | 200 | bad target status, both/no device identifiers |

---

## Coverage check

The rules were checked against five kinds of behaviour by reading every Flow 1 use case, job, listener and webhook on `develop`. Rows added by this check: CART-24–26, CHK-20–25, PAY-13–19, EXP-07, SETTLE-11–13, STAFF-08–09, STAFF-25–32, SHIP-05–07, SHIP-19, SHIP-22–23, ORD-04, CXL-08–09, DONE-07–08, STOCK-04. The ❌ on new rows comes from reading the code. The tests will confirm it.

**1. State changes**

| Machine | Arrow | Rows |
|---|---|---|
| Order | `PENDING_PAYMENT →` `PROCESSING` / `PARTIALLY_FULFILLED` / `COMPLETED` (paid or free) | SETTLE-01–05, 11, 12; CHK-17 |
| | `PENDING_PAYMENT → CANCELED` (customer, staff, expiry) | CXL-01, STAFF-10, EXP-03 |
| | `PROCESSING ↔ PARTIALLY_FULFILLED` (scan, unlink) | STAFF-01, 02, 07 (Q3) |
| | `PROCESSING / PARTIALLY_FULFILLED → SHIPPING` (dispatch; webhook) | SHIP-01, 10, 19 |
| | `PROCESSING / PARTIALLY_FULFILLED → REFUND` (customer) | CXL-02, 03, 08 |
| | `SHIPPING → DELIVERED / DELIVERY_FAILED` | SHIP-11, 13, 14 |
| | `DELIVERED → COMPLETED` (customer; after 7 days) | DONE-01, 04 |
| | `DELIVERY_FAILED → PROCESSING / PARTIALLY_FULFILLED / REFUND`; `REFUND → REFUNDED` | STAFF-13, 14, 17, 18, 19 |
| | Refused arrows | STAFF-11, CXL-04–06, DONE-02, SHIP-03, 05, 15, 16 |
| Payment | `PENDING → SUCCEEDED / EXPIRED`; `SUCCEEDED → REFUNDED`; shown as `EXPIRED` / `CANCELLED` | PAY-01, EXP-02, STAFF-19, PAYQ-02, 03 |
| Delivery | `PENDING → ASSIGNED → SHIPPING → DELIVERED / FAILED / RETURNED`; `RETURNED` on refund and inspection; a new dispatch clears the inspection | SHIP-01, 10, 11, 13, 14; STAFF-20, 26; CXL-08 |
| LED unit | `IN_STOCK ↔ IN_TRANSIT`; `IN_TRANSIT → RETURNED → IN_STOCK / IN_TRANSIT / DECOMMISSIONED`; `→ DELIVERED` (new) | STAFF-01, 07, 13, 17, 20; SHIP-12, 13; CXL-02 |

Commission states are not part of Flow 1. They touch it only through SETTLE-08 and the shared payment column (ORD-04, STAFF-31).

**2. Time triggers**

| Trigger | Rows | Note |
|---|---|---|
| Payment expiry job (every 60 s; expires once the expiry time is in the past) | EXP-01–07, PAY-05, 15, 17 | Three clocks disagree: the status screen says `EXPIRED` at exactly the expiry time, the job waits for its next run, the webhook accepts anything still `PENDING`. See Q7 |
| 7-day auto-complete, 48 h reminder | DONE-03–06, 08 | Not built (D2) |
| AhaMove polling after 30 min | SHIP-20, 21 | Not built (D6) |
| Delivered time (starts the 7-day clock) | SHIP-11, 22 | |
| Subscription end (worked out when read) | OWN-03, CART-08 | |
| Bundle sale window | CART-13, CHK-23 | Can close between cart and checkout |

The bundle window and the payment status screen read the system clock directly, so their exact-second boundary can't be pinned in a test. The expiry job takes "now" as a parameter, so EXP-01/02 can.

**3. Money**

| Calculation | Rows |
|---|---|
| Order total = Σ unit price × quantity; shipping 0 | CHK-07, 20 |
| Price taken at checkout, not when added; cart shows today's price | CHK-10, 21, CART-24 |
| Complete-Your-Bundle price: formula, rounding, split by item count, owned through another version | CART-12, 25, 26 |
| Order keeps its price after a price change | CHK-11 |
| Transfer amount: exact, over, 1 VND short, part payments, paid twice | PAY-01–03, 13, 14 |
| Refund: the code has no partial amount, the whole payment is marked `REFUNDED`, once, and only the order's own payment | STAFF-19, 29, 31 |
| Stock counts | STOCK-01–04, CHK-22, CXL-08, STAFF-14, 17 |
| Subscription price = base price (no proration); benefits = best active plan | SETTLE-13, OWN-05 |

**4. Who is allowed**

| Check | Rows |
|---|---|
| Role per endpoint (every Flow 1 endpoint has one in `SecurityConfig` or `@PreAuthorize`) | HTTP matrix |
| A customer reads and changes only their own cart, addresses, orders, payments and items | CART-17, ADDR-06, CHK-08, 12, PAYQ-04, ORD-02, CXL-07, DONE-07, OWN-02 |
| Leak through the shared payment column | ORD-04 |
| Deactivated staff, locked customer | STAFF-30, ADDR-09, CXL-09 (Q10) |
| Webhook key / token | PAY-06, SHIP-17 |
| Staff scan against the right order | STAFF-08 |

**5. Races**

| Race | Rows | Today |
|---|---|---|
| Two customers buy the last unit | CHK-04 | safe |
| Same checkout sent twice | CHK-25 | ❌ |
| Two unpaid orders for the same character or plan | CHK-24 | ⚠️ Q6 |
| Transfer vs. expiry: same moment / after expiry, before the job | PAY-17 / PAY-15 | safe / ⚠️ Q7 |
| Transfer vs. customer cancel | PAY-18, PAY-12 | safe / ⚠️ Q2 |
| Webhook vs. mock-success; same webhook twice | PAY-16, PAY-04 | safe |
| Two staff scan one unit / fill the last slot | STAFF-09 / STAFF-27 | safe / ❌ |
| Staff scan vs. customer cancel | STAFF-28 | ❌ |
| Two staff change the same status | STAFF-29 | safe |
| Two dispatches; dispatch vs. cancel | SHIP-06, 07 | ⚠️ Q9 |
| Webhook before dispatch saves / late webhook after redelivery | SHIP-23 / SHIP-19 | safe / ❌ |
| Customer confirm vs. auto-complete | DONE-08 | not built (D2) |

**Left out on purpose:** if a manager edits a bundle's contents between checkout and payment or cancel, settlement and stock return both use the bundle as it is now, not as it was sold. That belongs with Flow 5, next to D10.

---

## Questions for you

- **Q1 (CART-16):** changing a character's quantity is refused even when the new value is 1. Harmless, since it can only be 1 anyway. Keep it as is (pass)?
- **Q2 (D11, PAY-12):** when a customer or staff cancels an unpaid order, its payment stays `PENDING` until the 15 minutes run out. A transfer in that window is accepted, but the order stays cancelled and the customer gets nothing. Should cancelling an order also cancel its payment (so the late transfer is ignored, as after expiry)? Recommended: yes → failing test.
- **Q3 (STAFF-01/02/07):** scanning units flips the order between `PARTIALLY_FULFILLED` (some units linked) and `PROCESSING` (all linked). But `PARTIALLY_FULFILLED` also means "digital part delivered, hardware not yet" (SETTLE-04). So a mixed order becomes `PROCESSING` once fully scanned, and an LED-only order becomes `PARTIALLY_FULFILLED` mid-scan. Is that intended, or should scanning not change the order status? Recommended: scan progress shows in the linked count (1/2, 2/2), so linking or unlinking a unit never changes the order status (→ failing tests). Redelivery with a replacement unit (STAFF-14) also sets `PARTIALLY_FULFILLED` to mean "units missing"; it stays pass for now and will follow your answer.
- **Q4 (DONE-05):** BR-FL1-05 also wants a reminder 48 h before auto-completion. Send it by email (matching D7)?
- **Q5 (CAT-06):** should an order waiting for refund still count as a sale in best-sellers? Recommended: no.
- **Q6 (CHK-24, CART-26):** what counts as "already owned" at checkout? Today only a paid, not revoked character or plan. (a) An unpaid order holding the same character or plan doesn't block a second checkout, so the customer can pay twice for one item. (b) A single character product matches only the exact version, while bundles match any version of the same character. Recommended: refuse checkout while another unpaid order holds the item (→ failing test), and match any version for single products too.
- **Q7 (PAY-15):** which clock decides whether a transfer is on time? Today the status screen says expired at exactly the expiry time, the job expires the payment at its next run (up to 60 s later), and the webhook accepts anything still `PENDING`. Recommended: on time if SePay's transaction time ≤ the order's expiry time, and the screen and the job use that same comparison.
- **Q8 (PAY-13, PAY-14):** part payments and a second payment are ignored. Only the log keeps a trace, though the money is in the bank. Keep ignoring them (pass) and refund by hand, or record them for staff? Recommended: keep as is (pass) and list it as a known limit.
- **Q9 (SHIP-06, SHIP-07):** dispatch books AhaMove before it claims the order. A double click, or a customer cancel in that second, leaves a live AhaMove booking for an order that isn't shipping. Recommended: claim the order first, then call AhaMove, and release the claim if AhaMove fails (→ failing tests).
- **Q10 (CXL-09):** a locked customer can keep using the cart, checkout and cancel until their token expires; only address actions refuse. Should locking block these too, or revoke the token? Recommended: yes (→ failing test).

## Count

By type: **N 77** · **A 69** · **B 48** (total 194; the coverage check added 42).

EXP-06 counts as fail (its order/stock half fails).

| Status | Rules |
|---|---|
| ✅ pass | 161 |
| ❌ fail (known bug) | 20 |
| ⚠️ waiting on Q1–Q10 | 13 |

With the recommended answers, 3 of the 13 become pass (CART-16, PAY-13, PAY-14, where today's code already matches) and 10 become fail.
