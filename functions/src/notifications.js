const { FieldValue } = require("firebase-admin/firestore");

const {
    admin,
    db,
    HttpsError,
    onAppCheckCall,
    normalizeOrderPath,
    assertRestaurantRole
} = require("./helpers");

async function getNotificationTokens(restaurantId, spec) {
    if (spec.targetStaffId) {
        const snapshot = await db.collection("restaurants").doc(restaurantId)
            .collection("staff").doc(spec.targetStaffId).get();
        return snapshot.exists && snapshot.get("status") === "Active"
            ? [snapshot.get("fcmToken")].filter((token) => typeof token === "string" && token)
            : [];
    }

    if (spec.targetRole === "manager") {
        const [restaurantSnapshot, staffSnapshot] = await Promise.all([
            db.collection("restaurants").doc(restaurantId).get(),
            db.collection("restaurants").doc(restaurantId).collection("staff")
                .where("role", "in", ["manager", "Manager"])
                .get()
        ]);
        const ownerUid = restaurantSnapshot.get("ownerUid");
        const ownerSnapshot = ownerUid
            ? await db.collection("users").doc(ownerUid).get()
            : null;
        return [
            restaurantSnapshot.get("fcmToken"),
            ownerSnapshot?.get("fcmToken"),
            ...staffSnapshot.docs
                .filter((staff) => staff.get("status") === "Active")
                .map((staff) => staff.get("fcmToken"))
        ].filter((token) => typeof token === "string" && token);
    }

    const rolesByTarget = {
        kitchen: ["chef", "Chef", "master chef", "Master Chef", "kitchen", "Kitchen", "chef_staff"],
        billing: ["cashier", "Cashier", "billing", "Billing"],
        waiter: ["waiter", "Waiter", "head waiter", "Head Waiter", "waiter_staff"]
    };
    const roles = rolesByTarget[spec.targetRole];
    if (!roles) {
        throw new HttpsError("internal", "Notification target role is invalid.");
    }
    const snapshot = await db.collection("restaurants").doc(restaurantId).collection("staff")
        .where("role", "in", roles)
        .get();
    return snapshot.docs
        .filter((staff) => staff.get("status") === "Active")
        .map((staff) => staff.get("fcmToken"))
        .filter((token) => typeof token === "string" && token);
}

async function resolveWaiterStaffDocId(restaurantId, rawWaiterId) {
    if (!rawWaiterId || typeof rawWaiterId !== "string" || rawWaiterId.toLowerCase() === "qr_guest") {
        return "";
    }
    const cleanId = rawWaiterId.trim();

    // 1. Direct lookup in restaurants/{restaurantId}/staff/{cleanId}
    const directStaffDoc = await db.collection("restaurants").doc(restaurantId)
        .collection("staff").doc(cleanId).get().catch(() => null);
    if (directStaffDoc?.exists && directStaffDoc.get("status") === "Active") {
        return directStaffDoc.id;
    }

    // 2. Lookup in users/{cleanId}
    const userDoc = await db.collection("users").doc(cleanId).get().catch(() => null);
    if (userDoc?.exists) {
        const staffDocId = userDoc.get("staffDocId");
        if (typeof staffDocId === "string" && staffDocId) {
            const staffDoc = await db.collection("restaurants").doc(restaurantId)
                .collection("staff").doc(staffDocId).get().catch(() => null);
            if (staffDoc?.exists && staffDoc.get("status") === "Active") {
                return staffDoc.id;
            }
        }
        const staffId = userDoc.get("staffId");
        if (typeof staffId === "string" && staffId) {
            const staffQuery = await db.collection("restaurants").doc(restaurantId)
                .collection("staff").where("staffId", "==", staffId).get().catch(() => ({ docs: [] }));
            const activeMatch = staffQuery.docs.find((d) => d.get("status") === "Active");
            if (activeMatch) return activeMatch.id;
        }
    }

    // 3. Query staff collection where staffId == cleanId
    const byStaffId = await db.collection("restaurants").doc(restaurantId)
        .collection("staff").where("staffId", "==", cleanId).get().catch(() => ({ docs: [] }));
    const activeStaffIdMatch = byStaffId.docs.find((d) => d.get("status") === "Active");
    if (activeStaffIdMatch) {
        return activeStaffIdMatch.id;
    }

    // 4. Query staff collection where authUid == cleanId or uid == cleanId
    const [byAuthUid, byUid] = await Promise.all([
        db.collection("restaurants").doc(restaurantId)
            .collection("staff").where("authUid", "==", cleanId).get().catch(() => ({ docs: [] })),
        db.collection("restaurants").doc(restaurantId)
            .collection("staff").where("uid", "==", cleanId).get().catch(() => ({ docs: [] }))
    ]);
    const match = [...byAuthUid.docs, ...byUid.docs].find((d) => d.get("status") === "Active");
    if (match) {
        return match.id;
    }

    return "";
}

exports.createStaffNotification = onAppCheckCall(async (request) => {
    const { restaurantId, event, orderDocPath, inventoryId } = request.data || {};
    if (typeof restaurantId !== "string" || !restaurantId) {
        throw new HttpsError("invalid-argument", "Restaurant ID is required.");
    }

    console.log(`🔔 [createStaffNotification] Initiated: event=${event}, restaurantId=${restaurantId}, orderDocPath=${orderDocPath || "N/A"}`);

    const allStaffRoles = [
        "waiter", "Waiter", "head waiter", "Head Waiter", "waiter_staff",
        "chef", "Chef", "master chef", "Master Chef", "kitchen", "Kitchen", "chef_staff",
        "cashier", "Cashier", "billing", "Billing",
        "manager", "Manager", "owner", "Owner", "owner_single", "owner_multi"
    ];

    const rolesByEvent = {
        KITCHEN_NEW_ORDER: allStaffRoles,
        BILL_REQUEST: allStaffRoles,
        ORDER_READY: allStaffRoles,
        ORDER_REJECTED: allStaffRoles,
        INVENTORY_UPDATE: allStaffRoles,
        PAYMENT_SUCCESS: allStaffRoles
    };
    const allowedRoles = rolesByEvent[event];
    if (!allowedRoles) {
        throw new HttpsError("invalid-argument", "Notification event is invalid.");
    }
    const actor = await assertRestaurantRole(request, restaurantId, allowedRoles);
    console.log(`👤 [createStaffNotification] Actor verified: role=${actor.role}, staffDocId=${actor.staffDocId || "N/A"}`);

    const notificationsRef = db.collection("restaurants").doc(restaurantId)
        .collection("notifications");
    let notificationSpecs = [];

    if (event === "INVENTORY_UPDATE") {
        if (typeof inventoryId !== "string" || !inventoryId || inventoryId.includes("/")) {
            throw new HttpsError("invalid-argument", "Inventory item ID is required.");
        }
        const itemSnapshot = await db.collection("restaurants").doc(restaurantId)
            .collection("inventory").doc(inventoryId).get();
        if (!itemSnapshot.exists) {
            throw new HttpsError("not-found", "Inventory item not found.");
        }
        const item = itemSnapshot.data();
        const quantity = Number(item.itemQuantity);
        if (!Number.isFinite(quantity)) {
            throw new HttpsError("failed-precondition", "Inventory quantity is invalid.");
        }
        const status = item.manualStatus && item.manualStatus !== "AUTO"
            ? String(item.manualStatus)
            : quantity <= 0
                ? "Out of Stock"
                : quantity <= Number(item.minThreshold || 0)
                    ? "Low Stock"
                    : "In Stock";
        const updatedAt = String(item.lastUpdated || "");
        const notificationId = `inventory_${Buffer.from(`${inventoryId}:${updatedAt}`).toString("base64url")}`;

        notificationSpecs = [{
            id: notificationId,
            title: `Inventory ${status}: ${String(item.itemName || "Item")}`,
            message: `${String(actor.user.fullName || "Staff")} updated ${String(item.itemName || "an item")}: ${quantity} ${String(item.itemUnit || "")}.`,
            type: "INFORMATIONAL",
            targetRole: "manager",
            targetStaffId: "",
            tableName: "",
            orderId: "",
            orderDocPath: ""
        }];
    } else {
        if (typeof orderDocPath !== "string") {
            throw new HttpsError("invalid-argument", "Order path is required.");
        }
        const isPaymentEvent = event === "PAYMENT_SUCCESS";
        const orderRef = isPaymentEvent
            ? db.doc(orderDocPath)
            : normalizeOrderPath(orderDocPath, restaurantId);

        const orderSnapshot = await orderRef.get();
        if (!orderSnapshot.exists || orderSnapshot.get("restaurantId") !== restaurantId) {
            throw new HttpsError("not-found", "Restaurant order not found.");
        }
        const order = orderSnapshot.data();
        const orderId = String(order.orderId || orderRef.id);
        const valLastDigits = orderId.slice(-4);
        const displayOrderId = orderId.startsWith("#") ? orderId : `#${valLastDigits}`;
        const tableName = String(order.tableName || "Order");
        const baseNotifId = `order_${Date.now()}_${orderId.slice(-6)}`;

        // Resolve assigned Waiter's staffDocId using multi-tier lookup
        const waiterStaffDocId = await resolveWaiterStaffDocId(restaurantId, order.waiterId);

        const actorIsAssignedWaiter = Boolean(
            waiterStaffDocId && (
                actor.staffDocId === waiterStaffDocId ||
                actor.user?.uid === waiterStaffDocId ||
                actor.user?.uid === order.waiterId
            )
        );

        if (event === "KITCHEN_NEW_ORDER") {
            notificationSpecs = [
                {
                    id: `${baseNotifId}_kitchen`,
                    title: `New Order Received (${displayOrderId})`,
                    message: `New KOT order for ${tableName} (${displayOrderId}).`,
                    type: "ACTIONABLE_REQUEST",
                    targetRole: "kitchen",
                    targetStaffId: "",
                    tableName,
                    orderId,
                    orderDocPath: orderRef.path
                },
                {
                    id: `${baseNotifId}_manager`,
                    title: `New Order Placed (${displayOrderId})`,
                    message: `Order for ${tableName} (${displayOrderId}) received.`,
                    type: "INFORMATIONAL",
                    targetRole: "manager",
                    targetStaffId: "",
                    tableName,
                    orderId,
                    orderDocPath: orderRef.path
                }
            ];
        } else if (event === "BILL_REQUEST") {
            notificationSpecs = [
                {
                    id: `${baseNotifId}_billing`,
                    title: `Bill Requested: ${tableName} (${displayOrderId})`,
                    message: `Customer/Table ${tableName} (${displayOrderId}) requested the bill.`,
                    type: "ACTIONABLE_REQUEST",
                    targetRole: "billing",
                    targetStaffId: "",
                    tableName,
                    orderId,
                    orderDocPath: orderRef.path
                },
                {
                    id: `${baseNotifId}_manager`,
                    title: `Bill Requested: ${tableName} (${displayOrderId})`,
                    message: `Bill requested for ${tableName} (${displayOrderId}).`,
                    type: "INFORMATIONAL",
                    targetRole: "manager",
                    targetStaffId: "",
                    tableName,
                    orderId,
                    orderDocPath: orderRef.path
                }
            ];

            // Only notify the assigned waiter if the bill request was NOT initiated by the assigned waiter themselves
            if (!actorIsAssignedWaiter) {
                notificationSpecs.push({
                    id: `${baseNotifId}_waiter`,
                    title: `Bill Requested: ${tableName} (${displayOrderId})`,
                    message: `Customer at ${tableName} requested the bill.`,
                    type: "INFORMATIONAL",
                    targetRole: "waiter",
                    targetStaffId: waiterStaffDocId || "",
                    tableName,
                    orderId,
                    orderDocPath: orderRef.path
                });
            }
        } else if (event === "ORDER_READY") {
            notificationSpecs = [
                {
                    id: `${baseNotifId}_manager`,
                    title: `Order Ready! (${displayOrderId})`,
                    message: `Order for ${tableName} (${displayOrderId}) is prepared.`,
                    type: "INFORMATIONAL",
                    targetRole: "manager",
                    targetStaffId: "",
                    tableName,
                    orderId,
                    orderDocPath: orderRef.path
                }
            ];
            if (waiterStaffDocId) {
                notificationSpecs.push({
                    id: `${baseNotifId}_waiter`,
                    title: `Order Ready! (${displayOrderId})`,
                    message: `Order for ${tableName} (${displayOrderId}) is ready for pickup.`,
                    type: "INFORMATIONAL",
                    targetRole: "waiter",
                    targetStaffId: waiterStaffDocId,
                    tableName,
                    orderId,
                    orderDocPath: orderRef.path
                });
            }
        } else if (event === "ORDER_REJECTED") {
            const reason = String(order.rejectionReason || "Items unavailable");
            notificationSpecs = [
                {
                    id: `${baseNotifId}_manager`,
                    title: `Order Rejected by Chef! (${displayOrderId})`,
                    message: `Order for ${tableName} (${displayOrderId}) was rejected by Chef. Reason: ${reason}`,
                    type: "INFORMATIONAL",
                    targetRole: "manager",
                    targetStaffId: "",
                    tableName,
                    orderId,
                    orderDocPath: orderRef.path
                }
            ];
            if (waiterStaffDocId) {
                notificationSpecs.push({
                    id: `${baseNotifId}_waiter`,
                    title: `Order Rejected by Chef! (${displayOrderId})`,
                    message: `Chef rejected order for ${tableName} (${displayOrderId}). Reason: ${reason}`,
                    type: "INFORMATIONAL",
                    targetRole: "waiter",
                    targetStaffId: waiterStaffDocId,
                    tableName,
                    orderId,
                    orderDocPath: orderRef.path
                });
            }
        } else if (event === "PAYMENT_SUCCESS") {
            const cleanOrderType = String(order.orderType || "").toUpperCase();
            const cleanTable = String(order.tableName || "").trim();
            const isTakeawayOrDelivery = cleanOrderType === "TAKE_AWAY"
                || cleanOrderType === "DELIVERY"
                || cleanTable.toLowerCase().includes("takeaway")
                || cleanTable.toLowerCase().includes("delivery")
                || cleanTable.toLowerCase().includes("counter")
                || cleanTable === "Order";

            const notifTitle = `Payment Received: ${tableName} (${displayOrderId})`;
            const notifMessage = isTakeawayOrDelivery
                ? `Bill of ₹${String(order.grandTotal || 0)} for ${tableName} (${displayOrderId}) has been paid.`
                : `Bill of ₹${String(order.grandTotal || 0)} for ${tableName} (${displayOrderId}) has been paid. ${tableName} is now free.`;

            notificationSpecs = [
                {
                    id: `${baseNotifId}_manager`,
                    title: notifTitle,
                    message: notifMessage,
                    type: "INFORMATIONAL",
                    targetRole: "manager",
                    targetStaffId: "",
                    tableName,
                    orderId,
                    orderDocPath: orderRef.path
                }
            ];

            if (waiterStaffDocId) {
                notificationSpecs.push({
                    id: `${baseNotifId}_waiter`,
                    title: notifTitle,
                    message: notifMessage,
                    type: "INFORMATIONAL",
                    targetRole: "waiter",
                    targetStaffId: waiterStaffDocId,
                    tableName,
                    orderId,
                    orderDocPath: orderRef.path
                });
            }
        }
    }

    let createdSpecs = [];
    await db.runTransaction(async (transaction) => {
        const refs = notificationSpecs.map((spec) => notificationsRef.doc(spec.id));
        const snapshots = await Promise.all(refs.map((ref) => transaction.get(ref)));
        createdSpecs = [];
        notificationSpecs.forEach((spec, index) => {
            if (!snapshots[index].exists) {
                transaction.create(refs[index], {
                    ...spec,
                    timestamp: FieldValue.serverTimestamp(),
                    isRead: false,
                    status: "PENDING"
                });
                createdSpecs.push(spec);
            }
        });
    });

    console.log(`📄 [createStaffNotification] Created ${createdSpecs.length} notification record(s) in Firestore for event=${event}`);

    const pushTypeMap = {
        KITCHEN_NEW_ORDER: "NEW_ORDER",
        BILL_REQUEST: "BILL_REQUESTED",
        ORDER_READY: "ORDER_READY",
        ORDER_REJECTED: "ORDER_REJECTED",
        INVENTORY_UPDATE: "INVENTORY_UPDATE",
        PAYMENT_SUCCESS: "PAYMENT_SUCCESS"
    };
    const pushType = pushTypeMap[event] || "INFORMATIONAL";

    await Promise.all(createdSpecs.map(async (spec) => {
        const tokens = [...new Set(await getNotificationTokens(restaurantId, spec))].slice(0, 500);
        console.log(`📱 [createStaffNotification] Sending FCM push for event=${event} (targetRole=${spec.targetRole}) to ${tokens.length} device token(s)`);
        if (tokens.length === 0) {
            return;
        }
        await admin.messaging().sendEachForMulticast({
            tokens,
            notification: { title: spec.title, body: spec.message },
            data: { type: pushType }
        });
    }));

    return { success: true };
});

exports.updateStaffNotificationStatus = onAppCheckCall(async (request) => {
    const { restaurantId, notificationId, status } = request.data || {};
    if (typeof notificationId !== "string" || !notificationId || notificationId.includes("/")
        || !["ACCEPTED", "DONE"].includes(status)) {
        throw new HttpsError("invalid-argument", "Notification ID and valid status are required.");
    }
    const actor = await assertRestaurantRole(request, restaurantId, [
        "manager", "waiter", "head waiter", "waiter_staff",
        "chef", "master chef", "kitchen", "chef_staff", "cashier", "billing"
    ]);
    const notificationRef = db.collection("notifications").doc(notificationId);
    await db.runTransaction(async (transaction) => {
        const snapshot = await transaction.get(notificationRef);
        if (!snapshot.exists || snapshot.get("type") !== "ACTIONABLE_REQUEST") {
            throw new HttpsError("not-found", "Actionable notification not found.");
        }
        const notification = snapshot.data();
        const rolesByTarget = {
            kitchen: ["chef", "master chef", "kitchen", "chef_staff"],
            billing: ["cashier", "billing"],
            waiter: ["waiter", "head waiter", "waiter_staff"]
        };
        const actorCanRespond = actor.role === "owner"
            || actor.role === "manager"
            || (rolesByTarget[notification.targetRole] || []).includes(actor.role)
                && (!notification.targetStaffId
                    || notification.targetStaffId === actor.staffDocId);
        const validTransition = notification.status === "PENDING"
            || notification.status === "ACCEPTED" && status === "DONE";
        if (!actorCanRespond || !validTransition) {
            throw new HttpsError("permission-denied", "This notification cannot be updated by this account.");
        }
        transaction.update(notificationRef, { status, isRead: true });
    });
    return { success: true };
});
