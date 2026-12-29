const admin = require("firebase-admin");
const { FieldValue } = require("firebase-admin/firestore");
const bcrypt = require("bcryptjs");

const {
    db,
    HttpsError,
    onAppCheckCall,
    normalizeMobile,
    checkRateLimit,
    recordFailedAttempt,
    clearRateLimit
} = require("./helpers");

/**
 * 1. Register User (Owner or Staff)
 * Obtains UID strictly from Firebase Phone-OTP session context (request.auth.uid).
 */
exports.registerUser = onAppCheckCall(async (request) => {
    console.log("📝 [Register] Request received for UID:", request.auth?.uid);
    if (!request.auth || !request.auth.uid) {
        console.error("❌ [Register] Unauthenticated call to registerUser.");
        throw new HttpsError("unauthenticated", "Phone OTP authentication required before registration.");
    }

    const uid = request.auth.uid;
    const { mobile, password, referralCode } = request.data || {};

    if (!mobile || !password) {
        console.error("❌ [Register] Missing mobile or password.");
        throw new HttpsError("invalid-argument", "Mobile and password are required.");
    }

    const cleanMobile = normalizeMobile(mobile);
    const verifiedMobile = normalizeMobile(request.auth.token.phone_number);
    if (!verifiedMobile || verifiedMobile !== cleanMobile) {
        console.error("❌ [Register] Mobile mismatch | Verified:", verifiedMobile, "| Requested:", cleanMobile);
        throw new HttpsError(
            "permission-denied",
            "The requested mobile number does not match the verified phone."
        );
    }

    const mappingRef = db.collection("mobileMappings").doc(cleanMobile);
    const mappingDoc = await mappingRef.get();
    if (mappingDoc.exists) {
        console.warn("⚠️ [Register] Mobile number already registered:", cleanMobile);
        throw new HttpsError("already-exists", "This mobile number is already registered.");
    }

    const salt = await bcrypt.genSalt(10);
    const passwordHash = await bcrypt.hash(password, salt);

    const credData = {
        uid: uid,
        mobile: cleanMobile,
        passwordHash: passwordHash,
        createdAt: Date.now()
    };
    if (referralCode && typeof referralCode === "string" && referralCode.trim()) {
        credData.referredByCode = referralCode.trim().toUpperCase();
        credData.referralStatus = "PENDING_SETUP";
    }

    const role = String(request.data?.role || "owner_single").toLowerCase();
    const portalType = String(request.data?.portalType || (role === "owner_multi" ? "multi_restaurant" : "restaurant_portal"));
    const fullName = String(request.data?.fullName || request.data?.name || "").trim();
    const email = String(request.data?.email || "").trim().toLowerCase();

    await db.collection("authCredentials").doc(uid).set(credData);
    await db.collection("users").doc(uid).set({
        uid: uid,
        mobile: cleanMobile,
        role: role,
        portalType: portalType,
        fullName: fullName,
        email: email,
        isSetupComplete: false,
        restaurantId: "",
        status: "Active",
        isVerified: true,
        referredByCode: credData.referredByCode || null,
        referralStatus: credData.referralStatus || null,
        createdAt: Date.now()
    }, { merge: true });

    await mappingRef.set({
        uid: uid,
        createdAt: Date.now()
    });

    console.log("🟢 [Register] Account successfully registered and mapped for UID:", uid);
    return { success: true, uid: uid };
});

exports.isMobileRegistered = onAppCheckCall(async (request) => {
    const rawMobile = request.data?.mobile || "";
    const cleanDigits = String(rawMobile).replace(/[^\d]/g, "");
    if (cleanDigits.length < 10) {
        throw new HttpsError("invalid-argument", "A valid Indian mobile number is required.");
    }
    const tenDigits = cleanDigits.slice(-10);
    const formattedMobile = `+91${tenDigits}`;
    const variations = [formattedMobile, tenDigits, `+91 ${tenDigits}`];

    // 1. Check mobileMappings document first
    for (const varMobile of variations) {
        try {
            const mappingDoc = await db.collection("mobileMappings").doc(varMobile).get();
            if (mappingDoc.exists && typeof mappingDoc.get("uid") === "string" && mappingDoc.get("uid")) {
                console.log(`🟢 [isMobileRegistered] Found registered mobile in mobileMappings: ${varMobile}`);
                return { registered: true, uid: mappingDoc.get("uid") };
            }
        } catch (e) {
            console.warn(`⚠️ [isMobileRegistered] Error checking mobileMappings for ${varMobile}:`, e.message);
        }
    }

    // 2. Query users collection by mobile or phone
    for (const varMobile of variations) {
        try {
            let userQuery = await db.collection("users").where("mobile", "==", varMobile).limit(1).get();
            if (userQuery.empty) {
                userQuery = await db.collection("users").where("phone", "==", varMobile).limit(1).get();
            }
            if (!userQuery.empty) {
                const foundUid = userQuery.docs[0].id;
                console.log(`🟢 [isMobileRegistered] Found user in users collection: ${varMobile}, UID: ${foundUid}`);
                // Auto-heal mobileMappings
                await db.collection("mobileMappings").doc(formattedMobile).set({
                    uid: foundUid,
                    createdAt: Date.now()
                }, { merge: true });
                return { registered: true, uid: foundUid };
            }
        } catch (e) {
            console.warn(`⚠️ [isMobileRegistered] Error querying users collection for ${varMobile}:`, e.message);
        }
    }

    console.log(`🔴 [isMobileRegistered] Mobile ${formattedMobile} is NOT registered.`);
    return { registered: false };
});

/**
 * 2. Unified Authentication Function (Owner & Staff)
 * Receives mobile + password -> verifies bcrypt -> returns custom token.
 */
exports.authenticateUser = onAppCheckCall(async (request) => {
    try {
        const { mobile, password } = request.data || {};
        console.log("🔐 [Auth] Request received for mobile:", mobile);

        if (typeof mobile !== "string" || !mobile.trim()
            || typeof password !== "string" || !password) {
            console.error("❌ [Auth] Invalid argument structure submitted.");
            throw new HttpsError("invalid-argument", "Mobile number and password are required.");
        }

        const cleanMobile = normalizeMobile(mobile);

        let mappingDoc;
        try {
            [, mappingDoc] = await Promise.all([
                checkRateLimit(cleanMobile),
                db.collection("mobileMappings").doc(cleanMobile).get()
            ]);
        } catch (error) {
            if (error instanceof HttpsError && error.code === "resource-exhausted") {
                console.error("⚠️ [Auth] Rate limit exceeded for mobile:", cleanMobile);
                throw new HttpsError("resource-exhausted", error.message);
            }
            throw error;
        }

        let mappedUid = mappingDoc.exists && typeof mappingDoc.get("uid") === "string"
            ? mappingDoc.get("uid")
            : "";

        if (!mappedUid) {
            console.log("🔍 [Auth] Mobile mapping missing for:", cleanMobile, ". Searching users collection...");
            let userQuery = await db.collection("users").where("mobile", "==", cleanMobile).get();
            if (userQuery.empty) {
                userQuery = await db.collection("users").where("phone", "==", cleanMobile).get();
            }
            if (!userQuery.empty) {
                mappedUid = userQuery.docs[0].id;
                console.log("🟢 [Auth] Found user in users collection! UID:", mappedUid, ". Auto-healing mobileMappings...");
                await db.collection("mobileMappings").doc(cleanMobile).set({
                    uid: mappedUid,
                    createdAt: Date.now()
                }, { merge: true });
            }
        }

        if (!mappedUid) {
            console.warn("❌ [Auth] Unregistered mobile number:", cleanMobile);
            throw new HttpsError("not-found", "Mobile number is not registered. Please sign up first.");
        }

        const [credentialSnapshot, userSnapshot] = await Promise.all([
            db.collection("authCredentials").doc(mappedUid).get(),
            db.collection("users").doc(mappedUid).get()
        ]);

        const user = userSnapshot.data() || {};
        const roleStr = String(user.role || "").toLowerCase();

        if (["manager", "waiter", "chef", "cashier", "billing", "kitchen"].includes(roleStr)) {
            console.warn("❌ [Auth] Staff/Manager attempting Owner Portal login for UID:", mappedUid);
            throw new HttpsError("permission-denied", "Manager and Staff accounts must log in via the Staff Login Portal using their Staff ID & PIN.");
        }

        const rawStatus = typeof user.status === "string" ? user.status.trim() : "";
        const effectiveStatus = rawStatus ? rawStatus : "Active";
        const isInactive = ["inactive", "suspended", "disabled"].includes(effectiveStatus.toLowerCase());

        if (isInactive) {
            console.warn("❌ [Auth] Inactive user account for UID:", mappedUid, "Status:", user.status);
            throw new HttpsError("permission-denied", "Your account is currently inactive or suspended. Please contact support.");
        }

        const effectiveIsVerified = user.isVerified !== undefined && user.isVerified !== null
            ? user.isVerified === true
            : true;

        if (!effectiveIsVerified) {
            console.warn("❌ [Auth] Unverified user account for UID:", mappedUid);
            throw new HttpsError("permission-denied", "Account is not verified. Please complete verification.");
        }

        // Auto-heal status / isVerified in Firestore user document if missing
        if (!userSnapshot.exists) {
            console.log("🟢 [Auth] User profile missing for UID:", mappedUid, ". Auto-healing user profile document...");
            await db.collection("users").doc(mappedUid).set({
                uid: mappedUid,
                mobile: cleanMobile,
                role: "owner_single",
                portalType: "restaurant_portal",
                status: "Active",
                isVerified: true,
                isSetupComplete: false,
                createdAt: Date.now()
            }, { merge: true }).catch((healErr) => {
                console.warn("⚠️ [Auth] Failed to auto-create user profile:", healErr.message);
            });
        } else if (user.status === undefined || user.isVerified === undefined) {
            console.log("🟢 [Auth] Auto-healing status and isVerified for UID:", mappedUid);
            await userSnapshot.ref.set({
                status: effectiveStatus,
                isVerified: effectiveIsVerified
            }, { merge: true }).catch((healErr) => {
                console.warn("⚠️ [Auth] Failed to auto-heal user status/isVerified:", healErr.message);
            });
        }

        const storedHash = credentialSnapshot?.exists
            ? credentialSnapshot.get("passwordHash")
            : null;
        const legacyPassword = user.password || "";

        const passwordMatches = storedHash
            ? await bcrypt.compare(password, storedHash)
            : legacyPassword ? legacyPassword === password : false;

        if (!passwordMatches) {
            console.warn("❌ [Auth] Password mismatch for mobile:", cleanMobile, "| UID:", mappedUid);
            await recordFailedAttempt(cleanMobile);
            throw new HttpsError("unauthenticated", "Incorrect password. Please check your password and try again.");
        }

        if (!credentialSnapshot.exists || legacyPassword) {
            console.log("🟢 [Auth] Auto-healing authCredentials for UID:", mappedUid);
            const migratedHash = storedHash || await bcrypt.hash(password, await bcrypt.genSalt(10));
            const batch = db.batch();
            batch.set(db.collection("authCredentials").doc(mappedUid), {
                uid: mappedUid,
                mobile: cleanMobile,
                passwordHash: migratedHash,
                createdAt: Date.now()
            }, { merge: true });
            if (userSnapshot.get("password")) {
                batch.update(userSnapshot.ref, { password: FieldValue.delete() });
            }
            await batch.commit();
        }

        let isSetupComplete = Boolean(user.isSetupComplete);
        let restaurantId = typeof user.restaurantId === "string" ? user.restaurantId : "";
        const shouldCheckRestaurant = isSetupComplete || restaurantId.length > 0;
        const targetResId = restaurantId || mappedUid;

        const [, customToken, resDoc] = await Promise.all([
            clearRateLimit(cleanMobile),
            admin.auth().createCustomToken(mappedUid),
            shouldCheckRestaurant
                ? db.collection("restaurants").doc(targetResId).get()
                : Promise.resolve(null)
        ]);

        if (shouldCheckRestaurant && resDoc && !resDoc.exists) {
            console.warn("⚠️ [Auth] Restaurant document missing for UID:", mappedUid, "ResID:", targetResId, ". Auto-healing setup status.");
            isSetupComplete = false;
            restaurantId = "";
            await userSnapshot.ref.update({ isSetupComplete: false, restaurantId: "" }).catch((healErr) => {
                console.warn("⚠️ [Auth] Failed to auto-heal user setup status:", healErr.message);
            });
        }

        const userProfile = {
            uid: typeof user.uid === "string" && user.uid ? user.uid : mappedUid,
            fullName: typeof user.fullName === "string" ? user.fullName : "",
            mobile: typeof user.mobile === "string" && user.mobile ? user.mobile : cleanMobile,
            phone: typeof user.phone === "string" ? user.phone : "",
            role: typeof user.role === "string" ? user.role : "",
            portalType: typeof user.portalType === "string" ? user.portalType : "",
            isSetupComplete,
            restaurantId,
            isVerified: effectiveIsVerified,
            status: effectiveStatus
        };

        console.log("🟢 [Auth] Authentication successful! Custom token generated for UID:", mappedUid);
        return { token: customToken, uid: mappedUid, user: userProfile };
    } catch (error) {
        console.error("❌ [authenticateUser] Unexpected server exception:", error);
        if (error instanceof HttpsError) {
            throw error;
        }
        throw new HttpsError("internal", error.message || "Authentication service error.");
    }
});

/**
 * 3. Update Password
 */
exports.updatePassword = onAppCheckCall(async (request) => {
    if (!request.auth || !request.auth.uid) {
        throw new HttpsError("unauthenticated", "Authentication required to update password.");
    }

    const uid = request.auth.uid;
    const { newPassword } = request.data || {};
    const authTime = Number(request.auth.token.auth_time || 0);
    const nowSeconds = Math.floor(Date.now() / 1000);
    const profileSnapshot = await db.collection("users").doc(uid).get();
    const callerPhone = normalizeMobile(request.auth.token.phone_number);
    const profilePhone = profileSnapshot.exists
        ? normalizeMobile(profileSnapshot.get("mobile") || profileSnapshot.get("phone"))
        : "";
    const isPhoneVerified = callerPhone && callerPhone === profilePhone;

    if (!Number.isFinite(authTime)
        || nowSeconds - authTime > 300
        || authTime > nowSeconds + 30
        || !profileSnapshot.exists
        || profileSnapshot.get("uid") !== uid
        || profileSnapshot.get("status") !== "Active") {
        throw new HttpsError(
            "failed-precondition",
            "Unable to update password. Verify your account and try again."
        );
    }

    if (typeof newPassword !== "string" || newPassword.length < 6 || newPassword.length > 128) {
        throw new HttpsError("invalid-argument", "Password must be between 6 and 128 characters.");
    }

    const verificationRef = db.collection("passwordChangeVerifications").doc(uid);
    const credentialRef = db.collection("authCredentials").doc(uid);
    await db.runTransaction(async (transaction) => {
        const verification = await transaction.get(verificationRef);
        const verifiedAt = verification.exists ? Number(verification.data().verifiedAt) : 0;
        if (!isPhoneVerified
            && (!verifiedAt || Date.now() - verifiedAt > 5 * 60 * 1000)) {
            throw new HttpsError(
                "failed-precondition",
                "Unable to update password. Verify your account and try again."
            );
        }

        const passwordHash = await bcrypt.hash(newPassword, await bcrypt.genSalt(10));
        transaction.set(credentialRef, {
            passwordHash: passwordHash,
            updatedAt: Date.now()
        }, { merge: true });
        transaction.delete(verificationRef);
    });

    return { success: true };
});

exports.resetPassword = onAppCheckCall(async (request) => {
    if (!request.auth || !request.auth.uid) {
        throw new HttpsError("unauthenticated", "Authentication required to reset password.");
    }

    const uid = request.auth.uid;
    const newPassword = request.data?.newPassword;

    if (typeof newPassword !== "string" || newPassword.length < 6 || newPassword.length > 128) {
        throw new HttpsError("invalid-argument", "Password must be between 6 and 128 characters.");
    }

    const userSnapshot = await db.collection("users").doc(uid).get();
    if (userSnapshot.exists) {
        const user = userSnapshot.data();
        const mobile = normalizeMobile(user.mobile || user.phone);
        if (mobile && /^\+\d{7,15}$/.test(mobile)) {
            console.log("🟢 [ResetPassword] Auto-healing mobileMappings for:", mobile, "UID:", uid);
            await db.collection("mobileMappings").doc(mobile).set({
                uid: uid,
                createdAt: Date.now()
            }, { merge: true });
        }
    }

    const passwordHash = await bcrypt.hash(newPassword, await bcrypt.genSalt(10));
    await db.collection("authCredentials").doc(uid).set({
        uid: uid,
        passwordHash: passwordHash,
        updatedAt: Date.now()
    }, { merge: true });

    console.log("🟢 [ResetPassword] Password & Credentials successfully updated for UID:", uid);
    return { success: true };
});

exports.verifyCurrentPassword = onAppCheckCall(async (request) => {
    if (!request.auth || !request.auth.uid) {
        throw new HttpsError("unauthenticated", "Authentication required.");
    }

    const { currentPassword } = request.data;
    if (!currentPassword) {
        throw new HttpsError("invalid-argument", "Current password is required.");
    }

    const rateLimitId = `password-change:${request.auth.uid}`;
    await checkRateLimit(rateLimitId);

    const credential = await db.collection("authCredentials")
        .doc(request.auth.uid)
        .get();
    if (!credential.exists || !credential.data().passwordHash) {
        await recordFailedAttempt(rateLimitId);
        throw new HttpsError("not-found", "Authentication credentials not found.");
    }

    const matches = await bcrypt.compare(currentPassword, credential.data().passwordHash);
    if (!matches) {
        await recordFailedAttempt(rateLimitId);
        throw new HttpsError("permission-denied", "Current password is incorrect.");
    }

    await clearRateLimit(rateLimitId);
    await db.collection("passwordChangeVerifications")
        .doc(request.auth.uid)
        .set({ verifiedAt: Date.now() });

    return { verified: true };
});

exports.findUserForReset = onAppCheckCall(async (request) => {
    return {
        message: "If an account exists, continue with the verification process."
    };
});
