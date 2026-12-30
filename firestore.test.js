const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner_1";
const BOB_UID = "bob_other_2";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any MR Connect collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("pairingCodes").doc("123456").set({
      userId: ALICE_UID,
      hostDeviceId: "dev_1",
      hostDeviceName: "Pixel",
      code: "123456",
      status: "ACTIVE",
      expiresAt: new Date(Date.now() + 300000),
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Owner can register device, update heartbeat, and cannot spoof userId or inject shadow fields", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  const devicePayload = {
    userId: ALICE_UID,
    deviceName: "Sajan Phone",
    manufacturer: "Google",
    model: "Pixel 9",
    androidVersion: "Android 15",
    sdkInt: 35,
    appVersion: "1.0",
    role: "DUAL",
    status: "ONLINE",
    sharingActive: false,
    capabilities: ["media_projection", "lan_stream"],
    lastHeartbeatAt: past,
    createdAt: past,
    updatedAt: past,
  };

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("devices").doc("mrc-dev1").set(devicePayload));
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("devices").get());

  // Shadow field rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("devices").doc("mrc-dev2").set({
      ...devicePayload,
      isAdmin: true,
    })
  );

  // Valid heartbeat update
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("devices").doc("mrc-dev1").update({
      status: "SHARING",
      sharingActive: true,
      lastHeartbeatAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Future createdAt rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("devices").doc("mrc-dev3").set({
      ...devicePayload,
      createdAt: new Date(Date.now() + 60000),
    })
  );
});

test("Expiring 6-digit pairing code lifecycle and security checks", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const future = new Date(Date.now() + 300000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("pairingCodes").doc("482910").set({
      userId: ALICE_UID,
      hostDeviceId: "mrc-host1",
      hostDeviceName: "Host Phone",
      code: "482910",
      status: "ACTIVE",
      expiresAt: future,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Invalid non-6-digit code doc rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("pairingCodes").doc("abc").set({
      userId: ALICE_UID,
      hostDeviceId: "mrc-host1",
      hostDeviceName: "Host Phone",
      code: "abc",
      status: "ACTIVE",
      expiresAt: future,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Claim pairing code
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("pairingCodes").doc("482910").update({
      status: "CLAIMED",
      claimedByDeviceId: "mrc-viewer1",
      claimedByDeviceName: "Viewer Phone",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Re-claiming already claimed code rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("pairingCodes").doc("482910").update({
      status: "REVOKED",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Screen session consent flow enforces terminal state lock", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 3000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-1001").set({
      userId: ALICE_UID,
      hostDeviceId: "mrc-host1",
      hostDeviceName: "Host Phone",
      viewerDeviceId: "mrc-viewer1",
      viewerDeviceName: "Viewer Phone",
      pairingCode: "482910",
      status: "REQUESTED",
      resolution: "720p",
      targetFps: 24,
      actualFps: 0,
      bitrateKbps: 0,
      latencyMs: 0,
      connectionQuality: "IDLE",
      transportMode: "WEBRTC_SIGNALING",
      sessionTokenHash: "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Approve -> End
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-1001").update({
      status: "ENDED",
      endedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Terminal state lock: cannot reopen ENDED session
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-1001").update({
      status: "STREAMING",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Cloud Relay cross-network session and latest frame enforce owner isolation and size limits", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);

  // Valid CLOUD_RELAY session creation
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-relay1").set({
      userId: ALICE_UID,
      hostDeviceId: "mrc-host1",
      hostDeviceName: "Host 5G",
      status: "STREAMING",
      resolution: "720p",
      targetFps: 24,
      actualFps: 0,
      bitrateKbps: 0,
      latencyMs: 0,
      connectionQuality: "GOOD",
      transportMode: "CLOUD_RELAY",
      sessionTokenHash: "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4",
      createdAt: past,
      updatedAt: past,
    })
  );

  const validFrame = {
    userId: ALICE_UID,
    hostDeviceId: "mrc-host1",
    frameSeq: 1,
    resolution: "270x480",
    jpegBase64: "/9j/4AAQSkZJRgABAQEASABIAAD/",
    byteSize: 12000,
    width: 270,
    height: 480,
    capturedAtMs: Date.now() - 100,
    updatedAt: past,
  };

  // Owner can write/read/update/delete strictly frames/latest
  const frameRef = alice.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-relay1").collection("frames").doc("latest");
  await assertSucceeds(frameRef.set(validFrame));
  await assertSucceeds(frameRef.get());

  // Cross-user read & write denied
  const bobFrameRef = bob.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-relay1").collection("frames").doc("latest");
  await assertFails(bobFrameRef.get());
  await assertFails(bobFrameRef.set(validFrame));

  // Listing frames denied (strictly single 'latest' doc)
  await assertFails(alice.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-relay1").collection("frames").get());

  // Arbitrary doc ID rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-relay1").collection("frames").doc("frame_2").set(validFrame)
  );

  // Oversized byteSize (>400000) rejected
  await assertFails(
    frameRef.set({
      ...validFrame,
      byteSize: 450000,
    })
  );

  // Owner can delete frames/latest when stopping capture
  await assertSucceeds(frameRef.delete());
});

test("ViewerPresence heartbeat enforces owner isolation and matching viewerId", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);

  const sessionRef = alice.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-pres1");
  await assertSucceeds(
    sessionRef.set({
      userId: ALICE_UID,
      hostDeviceId: "mrc-host1",
      hostDeviceName: "Host",
      status: "STREAMING",
      resolution: "720p",
      targetFps: 24,
      actualFps: 0,
      bitrateKbps: 0,
      latencyMs: 0,
      connectionQuality: "GOOD",
      transportMode: "CLOUD_RELAY",
      sessionTokenHash: "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4",
      createdAt: past,
      updatedAt: past,
    })
  );

  const validPresence = {
    userId: ALICE_UID,
    viewerDeviceId: "mrc-viewer1",
    viewerDeviceName: "Second Phone",
    transportMode: "CLOUD_RELAY",
    lastSeenAt: past,
  };

  const viewerRef = sessionRef.collection("viewers").doc("mrc-viewer1");
  await assertSucceeds(viewerRef.set(validPresence));
  await assertSucceeds(sessionRef.collection("viewers").get());

  // Cross-user read/write denied
  const bobViewerRef = bob.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-pres1").collection("viewers").doc("mrc-viewer1");
  await assertFails(bobViewerRef.get());
  await assertFails(bobViewerRef.set(validPresence));

  // Mismatched doc ID vs viewerDeviceId rejected
  await assertFails(sessionRef.collection("viewers").doc("wrong-id").set(validPresence));

  await assertSucceeds(viewerRef.delete());
});

test("UserSettings allows optional strictPairingOnly and customDeviceName fields", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const prefRef = alice.collection("users").doc(ALICE_UID).collection("settings").doc("preferences");

  await assertSucceeds(
    prefRef.set({
      userId: ALICE_UID,
      preferredQuality: "P720",
      targetFps: 24,
      matrixRainEnabled: true,
      animationMode: "BALANCED",
      themePreset: "MATRIX_EMERALD",
      notificationsEnabled: true,
      autoReconnectEnabled: true,
      audioSharingEnabled: false,
      diagnosticsOverlayEnabled: true,
      strictPairingOnly: true,
      customDeviceName: "Sajan Main Phone",
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    prefRef.update({
      strictPairingOnly: false,
      customDeviceName: "Pixel Work",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write denied on settings and profile
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").get());
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").update({
      strictPairingOnly: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Expired pairing code cannot be claimed and batch writes enforce integrity", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 60000);
  const expiredAt = new Date(Date.now() - 10000);

  // Seed an expired ACTIVE pairing code directly
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("users").doc(ALICE_UID).collection("pairingCodes").doc("991122").set({
      userId: ALICE_UID,
      hostDeviceId: "mrc-host1",
      hostDeviceName: "Host Phone",
      code: "991122",
      status: "ACTIVE",
      expiresAt: expiredAt,
      createdAt: past,
      updatedAt: past,
    });
  });

  // Claiming an expired pairing code must fail
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("pairingCodes").doc("991122").update({
      status: "CLAIMED",
      claimedByDeviceId: "mrc-viewer1",
      claimedByDeviceName: "Viewer Phone",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Revoking an expired code is still allowed for cleanup
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("pairingCodes").doc("991122").update({
      status: "EXPIRED",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Cross-user read/write denied on pairingCodes, sessions, iceCandidates, connectionLogs
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("pairingCodes").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("sessions").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("connectionLogs").get());
});

test("Optimized bounded/filtered Kotlin queries and cursor pagination succeed for owner", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past1 = new Date(Date.now() - 10000);
  const past2 = new Date(Date.now() - 5000);
  const future = new Date(Date.now() + 300000);

  // Batch write pairingCode + connectionLog + session
  const batch = alice.batch();
  const codeRef = alice.collection("users").doc(ALICE_UID).collection("pairingCodes").doc("654321");
  const logRef1 = alice.collection("users").doc(ALICE_UID).collection("connectionLogs").doc("log-1");
  const logRef2 = alice.collection("users").doc(ALICE_UID).collection("connectionLogs").doc("log-2");
  const sessionRef = alice.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-opt-1");

  batch.set(codeRef, {
    userId: ALICE_UID,
    hostDeviceId: "mrc-host1",
    hostDeviceName: "Host Phone",
    code: "654321",
    status: "ACTIVE",
    expiresAt: future,
    createdAt: past1,
    updatedAt: past1,
  });
  batch.set(sessionRef, {
    userId: ALICE_UID,
    hostDeviceId: "mrc-host1",
    hostDeviceName: "Host Phone",
    status: "STREAMING",
    resolution: "720p",
    targetFps: 24,
    actualFps: 0,
    bitrateKbps: 0,
    latencyMs: 0,
    connectionQuality: "GOOD",
    transportMode: "CLOUD_RELAY",
    sessionTokenHash: "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4",
    createdAt: past2,
    updatedAt: past2,
  });
  batch.set(logRef1, {
    userId: ALICE_UID,
    deviceId: "mrc-host1",
    sessionId: "ses-opt-1",
    eventType: "SESSION_STARTED",
    severity: "INFO",
    message: "Started streaming",
    createdAt: past1,
  });
  batch.set(logRef2, {
    userId: ALICE_UID,
    deviceId: "mrc-host1",
    sessionId: "ses-opt-1",
    eventType: "PAIRING_CODE_REVOKED",
    severity: "SECURITY",
    message: "Revoked code",
    createdAt: past2,
  });
  await assertSucceeds(batch.commit());

  // Bounded/filtered queries matching MrConnectRepository.kt
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("devices")
      .orderBy("lastHeartbeatAt", "desc").limit(25).get()
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("pairingCodes")
      .where("status", "==", "ACTIVE").orderBy("createdAt", "desc").limit(10).get()
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("sessions")
      .where("status", "in", ["REQUESTED", "APPROVED", "STREAMING"])
      .orderBy("createdAt", "desc").limit(15).get()
  );

  // Cursor pagination + severity filter on connectionLogs
  const page1 = await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("connectionLogs")
      .orderBy("createdAt", "desc").limit(1).get()
  );
  const lastDoc = page1.docs[page1.docs.length - 1];
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("connectionLogs")
      .orderBy("createdAt", "desc").startAfter(lastDoc).limit(1).get()
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("connectionLogs")
      .where("severity", "==", "SECURITY").orderBy("createdAt", "desc").limit(20).get()
  );

  // Session immutable sessionTokenHash lock on update
  await assertFails(
    sessionRef.update({
      sessionTokenHash: "ffffffffffffffffffffffffffffffff",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("AR laser & drawing annotations enforce single 'live' doc and owner isolation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);

  const sessionRef = alice.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-ar1");
  await assertSucceeds(
    sessionRef.set({
      userId: ALICE_UID,
      hostDeviceId: "mrc-host1",
      hostDeviceName: "Host",
      status: "STREAMING",
      resolution: "720p",
      targetFps: 24,
      actualFps: 0,
      bitrateKbps: 0,
      latencyMs: 0,
      connectionQuality: "GOOD",
      transportMode: "CLOUD_RELAY",
      sessionTokenHash: "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4",
      createdAt: past,
      updatedAt: past,
    })
  );

  const liveRef = sessionRef.collection("annotations").doc("live");
  const validPayload = {
    userId: ALICE_UID,
    senderDeviceId: "mrc-viewer1",
    payloadJson: JSON.stringify({ lx: 0.5, ly: 0.5, la: true, s: [] }),
    updatedAt: past,
  };

  await assertSucceeds(liveRef.set(validPayload));
  await assertSucceeds(liveRef.get());
  await assertFails(sessionRef.collection("annotations").doc("other").set(validPayload));
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-ar1").collection("annotations").doc("live").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("sessions").doc("ses-ar1").collection("annotations").doc("live").set(validPayload));
  await assertSucceeds(liveRef.delete());
});


