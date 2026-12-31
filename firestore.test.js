const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validDealPayload(uid = ALICE_UID, id = "deal_001") {
  return {
    id,
    title: "Q4 Retail Distribution Agreement",
    clientName: "Acme Retail Chain",
    currencyCode: "USD",
    dealValue: 180000.0,
    interestRatePct: 14.5,
    tenureMonths: 24,
    frequency: "MONTHLY",
    periodicPayment: 8684.2,
    ltv: 240000.0,
    ltvCacRatio: 4.8,
    marginPct: 38.5,
    markupPct: 62.6,
    roiPct: 145.0,
    paybackMonths: 7.4,
    updatedAt: Date.now(),
    createdBy: uid,
    hasPlanFactData: true,
    planFactPlanPrice: 100.0,
    planFactPlanVolume: 1000,
    planFactPlanCost: 60.0,
    planFactPlanDays: 30,
    planFactActualPrice: 96.0,
    planFactActualVolume: 1050,
    planFactActualCost: 63.0,
    planFactActualDays: 48,
    planFactActualPenalties: 500.0,
    planFactCapitalRate: 18.0,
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

test("Unauthenticated user cannot read or write user deals", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("deals").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("deals")
      .doc("deal_001")
      .set(validDealPayload(ALICE_UID, "deal_001"))
  );
});

test("Authenticated owner can create, read, list, update, and delete a valid deal", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const dealRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("deals")
    .doc("deal_001");

  await assertSucceeds(dealRef.set(validDealPayload(ALICE_UID, "deal_001")));
  await assertSucceeds(dealRef.get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("deals").get()
  );

  // Full overwrite update matching DealRepository.saveDeal
  await assertSucceeds(
    dealRef.set({
      ...validDealPayload(ALICE_UID, "deal_001"),
      title: "Updated Q4 Retail Agreement",
    })
  );

  await assertSucceeds(dealRef.delete());
});

test("Cross-user isolation: Bob cannot read, list, write, or delete Alice deals", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(ALICE_UID)
      .collection("deals")
      .doc("deal_001")
      .set(validDealPayload(ALICE_UID, "deal_001"));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceDealRef = bobDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("deals")
    .doc("deal_001");

  await assertFails(aliceDealRef.get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("deals").get()
  );
  await assertFails(aliceDealRef.set(validDealPayload(BOB_UID, "deal_001")));
  await assertFails(aliceDealRef.delete());
});

test("Rejects identity spoofing, ghost fields, invalid types, oversized strings, and invalid doc IDs", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const dealsCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("deals");

  // Spoofed createdBy
  await assertFails(
    dealsCol.doc("deal_spoof").set(validDealPayload(BOB_UID, "deal_spoof"))
  );

  // Ghost field (shadow write)
  await assertFails(
    dealsCol.doc("deal_ghost").set({
      ...validDealPayload(ALICE_UID, "deal_ghost"),
      isAdmin: true,
    })
  );

  // Invalid numeric type / negative dealValue
  await assertFails(
    dealsCol.doc("deal_bad_num").set({
      ...validDealPayload(ALICE_UID, "deal_bad_num"),
      dealValue: -500,
    })
  );
  await assertFails(
    dealsCol.doc("deal_str_num").set({
      ...validDealPayload(ALICE_UID, "deal_str_num"),
      dealValue: "180000",
    })
  );

  // Oversized title (> 150 chars)
  await assertFails(
    dealsCol.doc("deal_big_title").set({
      ...validDealPayload(ALICE_UID, "deal_big_title"),
      title: "X".repeat(151),
    })
  );

  // Invalid frequency enum
  await assertFails(
    dealsCol.doc("deal_bad_freq").set({
      ...validDealPayload(ALICE_UID, "deal_bad_freq"),
      frequency: "DAILY",
    })
  );

  // Mismatched document ID vs payload id
  await assertFails(
    dealsCol.doc("deal_actual").set(validDealPayload(ALICE_UID, "deal_other"))
  );
});

test("Denies access to legacy/unlisted collections", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb
      .collection("shared_deals")
      .doc("deal_001")
      .set(validDealPayload(ALICE_UID, "deal_001"))
  );
});

test("Accepts full Deal Desk snapshot payload and rejects invalid snapshot bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const dealsCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("deals");

  await assertSucceeds(
    dealsCol.doc("deal_snapshot_ok").set({
      ...validDealPayload(ALICE_UID, "deal_snapshot_ok"),
      hasDealTermsSnapshot: true,
      approvalStatus: "APPROVED",
      dealSellingPrice: 100.0,
      dealNominalSellingPriceBeforeNpv: 100.0,
      dealIsNpvAdjusted: false,
      dealCostPrice: 60.0,
      dealVolumeUnits: 1000,
      dealOnInvoiceDiscountPct: 10.0,
      dealOffInvoiceBonusPct: 5.0,
      dealLogisticsCostPerUnit: 2.0,
      dealPaymentTermsDays: 60,
      dealFinancingAnnualRatePct: 18.0,
      hasFinancingSnapshot: true,
      financingPrincipal: 200000.0,
      financingDownPayment: 20000.0,
      financingScheme: "DIFFERENTIATED",
      financingIsGraceEnabled: true,
      financingGraceTenureMonths: 3,
      financingGraceInterestRatePct: 6.0,
      financingPostGraceInterestRatePct: 0.0,
      financingHasPostGraceRate: true,
      planFactActualFields: 2,
      planFactPlanIsNpvAdjusted: true,
      financingCustomPayment: 300.0,
      financingCustomGracePayment: 0.0,
      hasPnlSnapshot: true,
      pnlRevenue: -200.0,
      pnlCogs: 600.0,
      pnlOpex: 100.0,
      pnlInvestment: 500.0,
      pnlDurationMonths: 12.0,
      pnlFixedCosts: 50.0,
      pnlUnitPrice: -20.0,
      pnlUnitCost: 60.0,
      planFactPlanPrice: -20.0,
    })
  );

  await assertFails(
    dealsCol.doc("deal_bad_fin_grace_payment").set({
      ...validDealPayload(ALICE_UID, "deal_bad_fin_grace_payment"),
      financingCustomGracePayment: -1.0,
    })
  );

  await assertFails(
    dealsCol.doc("deal_bad_fin_principal").set({
      ...validDealPayload(ALICE_UID, "deal_bad_fin_principal"),
      hasFinancingSnapshot: true,
      financingPrincipal: -10.0,
    })
  );

  await assertFails(
    dealsCol.doc("deal_bad_fin_scheme").set({
      ...validDealPayload(ALICE_UID, "deal_bad_fin_scheme"),
      hasFinancingSnapshot: true,
      financingScheme: "INVALID",
    })
  );

  await assertFails(
    dealsCol.doc("deal_bad_fin_down").set({
      ...validDealPayload(ALICE_UID, "deal_bad_fin_down"),
      hasFinancingSnapshot: true,
      financingDownPayment: -1.0,
    })
  );

  await assertFails(
    dealsCol.doc("deal_bad_pnl_cogs").set({
      ...validDealPayload(ALICE_UID, "deal_bad_pnl_cogs"),
      hasPnlSnapshot: true,
      pnlCogs: -1.0,
    })
  );

  await assertFails(
    dealsCol.doc("deal_bad_status").set({
      ...validDealPayload(ALICE_UID, "deal_bad_status"),
      approvalStatus: "HACKED",
    })
  );

  await assertFails(
    dealsCol.doc("deal_bad_price").set({
      ...validDealPayload(ALICE_UID, "deal_bad_price"),
      dealSellingPrice: -1.0,
    })
  );

  await assertFails(
    dealsCol.doc("deal_bad_discount").set({
      ...validDealPayload(ALICE_UID, "deal_bad_discount"),
      dealOnInvoiceDiscountPct: 120.0,
    })
  );
});

function validClientPayload(uid = ALICE_UID, id = "client_001") {
  return {
    id,
    createdBy: uid,
    name: "OmniTech Solutions Inc.",
    industry: "Enterprise IT",
    creditLimit: 350000.0,
    agreedPaymentTermsDays: 30,
    standardCurrency: "USD",
    standardOnInvoiceDiscountPct: 5.0,
    maxAllowedDiscountPct: 10.0,
    standardOffInvoiceBonusPct: 6.0,
    annualVolumeRebatePct: 2.5,
    notes: "Key enterprise account",
    updatedAt: Date.now(),
    pastDeals: [],
    negotiationHistory: [
      {
        id: "round_1",
        roundNumber: 1,
        dateTimestamp: Date.now(),
        discountDemandedPct: 6.0,
        bonusDemandedPct: 5.0,
        paymentTermsDemandedDays: 30,
        buyerDemands: "Requested 6% discount",
        kamCounterOffer: "Locked 5% with 30 days",
        outcomeStatus: "TERMS_LOCKED",
      },
    ],
  };
}

test("Authenticated owner can create, read, list, update, and delete a client profile; cross-user & invalid payloads denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const clientRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("clients")
    .doc("client_001");

  await assertSucceeds(clientRef.set(validClientPayload(ALICE_UID, "client_001")));
  await assertSucceeds(clientRef.get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("clients").get()
  );

  // Update
  await assertSucceeds(
    clientRef.set({
      ...validClientPayload(ALICE_UID, "client_001"),
      creditLimit: 500000.0,
    })
  );

  // Cross-user denied
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("clients")
      .doc("client_001")
      .get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("clients").get()
  );

  // Spoofed createdBy & ghost field denied
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("clients")
      .doc("client_spoof")
      .set(validClientPayload(BOB_UID, "client_spoof"))
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("clients")
      .doc("client_ghost")
      .set({ ...validClientPayload(ALICE_UID, "client_ghost"), isAdmin: true })
  );

  await assertSucceeds(clientRef.delete());
});


test("Versioned deal inputs, missing metrics and large markups round-trip only for the owner", async () => {
  const id = "deal_modules";
  const path = `users/${ALICE_UID}/deals/${id}`;
  const ref = testEnv.authenticatedContext(ALICE_UID).firestore().doc(path);
  const payload = {
    ...validDealPayload(ALICE_UID, id),
    moduleInputs: "v1\ncg.rev=1000\nltv.churn=0\n",
    markupPct: 999900,
    ltvAvailable: false,
    ratioAvailable: false,
  };
  await assertSucceeds(ref.set(payload));
  const saved = await assertSucceeds(ref.get());
  require("node:assert/strict").deepEqual(saved.data(), payload);
  const other = testEnv.authenticatedContext(BOB_UID).firestore().doc(path);
  await assertFails(other.get());
  await assertFails(other.set(payload));
  for (const invalid of [
    { moduleInputs: 42 }, { moduleInputs: "x".repeat(131073) },
    { ltvAvailable: 1 }, { ratioAvailable: "false" },
  ]) {
    await assertFails(ref.set({ ...payload, ...invalid }));
  }
});
