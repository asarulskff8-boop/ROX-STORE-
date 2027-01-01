const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const ADMIN_UID = "admin_uid_0";
const ADMIN_EMAIL = "asarulsk8695@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 5000) {
  return new Date(Date.now() - msOffset);
}

function futureDate() {
  return new Date(Date.now() + 120000);
}

function validAppPayload(developerId, status = "PENDING") {
  const ts = pastDate(10000);
  return {
    packageName: "com.example.sweetgame",
    name: "Sweet Racer",
    shortDesc: "3D arcade racer",
    fullDesc: "Full 3D racing experience",
    whatsNew: "Initial release on Sweet App",
    developerId,
    developerName: "Alice Dev",
    isGame: true,
    categoryId: "cat_racing",
    versionName: "1.0.0",
    versionCode: 1,
    sizeBytes: 1024000,
    minSdk: 26,
    sha256: "abcdef1234567890abcdef1234567890",
    signatureHash: "AA:BB:CC:DD:EE:FF",
    permissions: ["android.permission.INTERNET"],
    iconPath: "/data/icon.png",
    screenshotPaths: ["/data/s1.png", "/data/s2.png"],
    apkPath: "/data/app.apk",
    status,
    scanResult: "CLEAN",
    scanDetails: "AI Safety & SHA-256 verified",
    isFeatured: false,
    ratingAvg: 0,
    ratingCount: 0,
    downloadsCount: 0,
    createdAt: ts,
    updatedAt: ts,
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

test("Unauthenticated reads and writes are rejected", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("apps").where("status", "==", "PUBLISHED").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("apps").doc("app_1").set(validAppPayload(ALICE_UID)));
});

test("User PII & Developer KYC isolation + spoofed admin email rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();
  const spoofedAdminDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false, // Unverified email must NOT grant admin!
  }).firestore();
  const realAdminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  const ts = pastDate();
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      emailVerified: true,
      isBlocked: false,
      createdAt: ts,
      lastLoginAt: ts,
    })
  );

  // Ghost field rejected
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      email: "bob@example.com",
      displayName: "Bob",
      emailVerified: true,
      isBlocked: false,
      isAdmin: true,
      createdAt: ts,
      lastLoginAt: ts,
    })
  );

  // Bob cannot read Alice's PII or unfiltered users list
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());

  // Spoofed admin (email_verified == false) cannot list users
  await assertFails(spoofedAdminDb.collection("users").get());
  // Real verified admin CAN list users
  await assertSucceeds(realAdminDb.collection("users").get());

  // Admin-only AI settings isolation
  await assertFails(aliceDb.collection("admin_settings").doc("ai_config").get());
  await assertFails(bobDb.collection("admin_settings").doc("ai_config").set({ modelName: "sweet-fast-2.5" }));
  await assertSucceeds(realAdminDb.collection("admin_settings").doc("ai_config").set({ modelName: "sweet-fast-2.5", useCustomApi: true }));
  await assertSucceeds(realAdminDb.collection("admin_settings").doc("ai_config").get());

  // Developer KYC onboarding
  await assertSucceeds(
    aliceDb.collection("developers").doc(ALICE_UID).set({
      userId: ALICE_UID,
      mobileNumber: "+8801711111111",
      fullName: "Alice Developer",
      dateOfBirth: "1999-01-15",
      address: "123 Crescent Road, Dhaka",
      privacyAccepted: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("developers").doc(ALICE_UID).get());
  await assertSucceeds(realAdminDb.collection("developers").doc(ALICE_UID).get());

  // User custom cropped avatar update up to 260KB succeeds, oversized >260KB rejected
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      photoUrl: "data:image/jpeg;base64," + "P".repeat(120000),
      lastLoginAt: pastDate(100),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      photoUrl: "data:image/jpeg;base64," + "P".repeat(265000),
      lastLoginAt: pastDate(50),
    })
  );
});

test("App lifecycle: regular upload must be PENDING, only verified admin approves, published queries succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  // Regular user cannot self-publish if not CLEAN-verified
  const unverifiedPayload = validAppPayload(ALICE_UID, "PUBLISHED");
  unverifiedPayload.scanResult = "SCANNING";
  await assertFails(aliceDb.collection("apps").doc("app_unverified").set(unverifiedPayload));

  // Regular user CAN submit as PENDING (e.g. when AI guard requires manual review)
  await assertSucceeds(aliceDb.collection("apps").doc("app_1").set(validAppPayload(ALICE_UID, "PENDING")));

  // Regular user CAN auto-publish when AI Security Guard verified CLEAN
  await assertSucceeds(aliceDb.collection("apps").doc("app_ai_auto").set(validAppPayload(ALICE_UID, "PUBLISHED")));

  // Unfiltered apps query fails for non-admin; filtered PUBLISHED query succeeds
  await assertFails(bobDb.collection("apps").get());
  await assertFails(bobDb.collection("apps").doc("app_1").get());
  await assertSucceeds(bobDb.collection("apps").where("status", "==", "PUBLISHED").get());
  await assertSucceeds(aliceDb.collection("apps").where("developerId", "==", ALICE_UID).get());

  // Non-admin cannot bypass PENDING -> PUBLISHED without CLEAN scan
  await assertFails(
    aliceDb.collection("apps").doc("app_1").update({
      status: "PUBLISHED",
      scanResult: "SCANNING",
      updatedAt: pastDate(100),
    })
  );

  // Verified Admin approves PENDING -> PUBLISHED
  await assertSucceeds(
    adminDb.collection("apps").doc("app_1").update({
      status: "PUBLISHED",
      updatedAt: pastDate(100),
    })
  );

  // Now Bob can read published app and increment download count by 1 & post review
  await assertSucceeds(bobDb.collection("apps").doc("app_1").get());
  await assertSucceeds(
    bobDb.collection("apps").doc("app_1").update({
      downloadsCount: 1,
      updatedAt: pastDate(50),
    })
  );
  await assertSucceeds(
    bobDb.collection("apps").doc("app_1").collection("reviews").doc("rev_1").set({
      appId: "app_1",
      userId: BOB_UID,
      userName: "Bob",
      rating: 5,
      comment: "Runs smoothly!",
      createdAt: pastDate(50),
    })
  );
});

test("Future timestamps and oversized IDs are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  const badApp = validAppPayload(ALICE_UID, "PENDING");
  badApp.createdAt = futureDate();
  await assertFails(aliceDb.collection("apps").doc("app_future").set(badApp));

  const longId = "a".repeat(200);
  await assertFails(aliceDb.collection("apps").doc(longId).set(validAppPayload(ALICE_UID, "PENDING")));
});

test("User-scoped wishlist, downloads, and notifications enforce owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wishlist").doc("app_1").set({
      appId: "app_1",
      addedAt: pastDate(),
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("wishlist").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("wishlist").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("downloads").doc("app_1").set({
    appId: "app_1",
    downloadedVersionCode: 1,
    downloadedAt: pastDate(),
  }));

  // Admin can broadcast feature/update notification to any user's inbox; regular user cannot write to others
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("notifications").doc("n_spoof").set({
      userId: ALICE_UID,
      title: "Fake Alert",
      body: "Should fail",
      type: "INFO",
      isRead: false,
      createdAt: pastDate(),
    })
  );
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).collection("notifications").doc("bcast_1").set({
      userId: ALICE_UID,
      title: "New App Update Available",
      body: "Tap to open the latest Sweet App release.",
      type: "ANNOUNCEMENT",
      targetAppId: "app_1",
      isRead: false,
      createdAt: pastDate(),
    })
  );
});

test("Admin-only home banner create/edit supports custom image paths & textless bright banners, and store_config branding restricts writes to admin", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  const customBanner = {
    titleEn: "Weekend Spotlight",
    titleBn: "Weekend Spotlight",
    subtitleEn: "Check out the newest 3D tools and fast games on Sweet App.",
    subtitleBn: "Check out the newest 3D tools and fast games on Sweet App.",
    badgeEn: "FEATURED",
    badgeBn: "FEATURED",
    drawableKey: "https://cdn.sweetapp.store/media/banners/custom_spotlight_wide_hero_banner_asset_v2_2026_12_13_highres.png",
    targetAppId: "app_1",
    active: true,
  };

  await assertFails(aliceDb.collection("banners").doc("b_custom").set(customBanner));
  await assertSucceeds(adminDb.collection("banners").doc("b_custom").set(customBanner));
  await assertSucceeds(aliceDb.collection("banners").get());
  await assertFails(aliceDb.collection("banners").doc("b_custom").update({ active: false }));
  await assertSucceeds(adminDb.collection("banners").doc("b_custom").update({ active: false }));

  // Pure bright photo banner with empty text + compact base64 payload (> 600 chars)
  const textlessBanner = {
    titleEn: "",
    titleBn: "",
    subtitleEn: "",
    subtitleBn: "",
    badgeEn: "",
    badgeBn: "",
    drawableKey: "data:image/jpeg;base64," + "A".repeat(2000),
    active: true,
  };
  await assertSucceeds(adminDb.collection("banners").doc("b_pure_photo").set(textlessBanner));

  // Admin-only store_config/branding logo, worker URL, & customization flags
  const logoPayload = {
    customLogoPath: "data:image/jpeg;base64," + "B".repeat(2000),
    workerBaseUrl: "https://sweetapp-r2.example.workers.dev",
    bannersCustomized: true,
    categoriesCustomized: true,
  };
  await assertFails(aliceDb.collection("store_config").doc("branding").set(logoPayload));
  await assertSucceeds(adminDb.collection("store_config").doc("branding").set(logoPayload));
  await assertSucceeds(aliceDb.collection("store_config").doc("branding").get());
});

test("Cloud chunked APK/Video blobs & expanded Base64 media sizes enforce owner write and PUBLISHED read", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  // App with large Base64 icon/screenshot (200,000 chars) succeeds; > 260,000 fails
  const largeMediaApp = validAppPayload(ALICE_UID, "PENDING");
  largeMediaApp.iconPath = "data:image/jpeg;base64," + "I".repeat(190000);
  largeMediaApp.screenshotPaths = [
    "data:image/jpeg;base64," + "S".repeat(190000),
    "data:image/jpeg;base64," + "T".repeat(100000),
  ];
  largeMediaApp.videoPath = "firestore://blob/video";
  largeMediaApp.apkPath = "firestore://blob/apk";
  await assertSucceeds(aliceDb.collection("apps").doc("app_cloud").set(largeMediaApp));

  const oversizedApp = validAppPayload(ALICE_UID, "PENDING");
  oversizedApp.iconPath = "data:image/jpeg;base64," + "X".repeat(265000);
  await assertFails(aliceDb.collection("apps").doc("app_oversized").set(oversizedApp));

  const blobPayload = {
    appId: "app_cloud",
    developerId: ALICE_UID,
    blobType: "apk",
    chunkIndex: 0,
    totalChunks: 2,
    data: "Q".repeat(690000),
    sha256: "abcdef1234567890abcdef1234567890",
    updatedAt: pastDate(500),
  };

  // Non-owner cannot write blobs; unauthenticated cannot read blobs
  await assertFails(bobDb.collection("apps").doc("app_cloud").collection("blobs").doc("apk_0").set(blobPayload));
  await assertFails(unauthDb.collection("apps").doc("app_cloud").collection("blobs").doc("apk_0").get());

  // Owner can upload APK and promo video chunks
  await assertSucceeds(aliceDb.collection("apps").doc("app_cloud").collection("blobs").doc("apk_0").set(blobPayload));
  await assertSucceeds(
    aliceDb.collection("apps").doc("app_cloud").collection("blobs").doc("video_0").set({
      ...blobPayload,
      blobType: "video",
      totalChunks: 1,
    })
  );

  // While app is PENDING, Bob cannot read/list Alice's blobs; Alice can
  await assertFails(bobDb.collection("apps").doc("app_cloud").collection("blobs").doc("apk_0").get());
  await assertFails(bobDb.collection("apps").doc("app_cloud").collection("blobs").get());
  await assertSucceeds(aliceDb.collection("apps").doc("app_cloud").collection("blobs").doc("apk_0").get());

  // Admin publishes app_cloud -> Bob can read/list blobs; Bob still cannot update/delete them
  await assertSucceeds(
    adminDb.collection("apps").doc("app_cloud").update({
      status: "PUBLISHED",
      updatedAt: pastDate(100),
    })
  );
  await assertSucceeds(bobDb.collection("apps").doc("app_cloud").collection("blobs").doc("apk_0").get());
  await assertSucceeds(
    bobDb.collection("apps").doc("app_cloud").collection("blobs").where("blobType", "==", "video").get()
  );
  await assertFails(
    bobDb.collection("apps").doc("app_cloud").collection("blobs").doc("apk_0").update({ data: "tampered" })
  );
  await assertFails(bobDb.collection("apps").doc("app_cloud").collection("blobs").doc("apk_0").delete());

  // Owner or admin can update/delete stale blob chunks
  await assertSucceeds(
    aliceDb.collection("apps").doc("app_cloud").collection("blobs").doc("apk_0").update({
      data: "R".repeat(1000),
      updatedAt: pastDate(50),
    })
  );
  await assertSucceeds(
    adminDb.collection("apps").doc("app_cloud").collection("blobs").doc("apk_0").update({
      developerId: ADMIN_UID,
      data: "M".repeat(1000),
      updatedAt: pastDate(40),
    })
  );
  await assertSucceeds(aliceDb.collection("apps").doc("app_cloud").collection("blobs").doc("video_0").delete());
});


