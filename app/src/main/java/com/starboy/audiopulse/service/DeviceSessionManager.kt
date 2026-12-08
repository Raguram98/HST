package com.starboy.audiopulse.service

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import com.starboy.audiopulse.data.AppDatabase
import com.starboy.audiopulse.data.ConnectionType
import com.starboy.audiopulse.data.HeadphoneSession
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

/**
 * Serializes connection events from all receiver sources and matches sessions
 * by stable device identity rather than by whichever session happens to be first.
 */
object DeviceSessionManager {
    private const val TAG = "DeviceSessionManager"
    private val eventMutex = Mutex()

    private fun getConnectedWiredOutput(context: Context): AudioDeviceInfo? = try {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        }
    } catch (_: Exception) {
        null
    }

    private fun hasConnectedWiredOutput(context: Context): Boolean =
        getConnectedWiredOutput(context) != null

    private fun normalizeAddress(address: String): String = address.trim().uppercase(Locale.US)

    private fun storedAddress(connectionType: ConnectionType, address: String): String =
        if (connectionType == ConnectionType.WIRED) WiredDeviceIdentity.WIRED_DEVICE_ADDRESS
        else address.trim()

    /**
     * Reads connected audio outputs and closes only addressed sessions whose
     * device is no longer present. If a Bluetooth output cannot expose its
     * address, reconciliation is skipped rather than risking a false close.
     */
    suspend fun reconcileFromAudioManager(context: Context, source: String) {
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val addresses = mutableSetOf<String>()

            outputs.forEach { device ->
                when (device.type) {
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> {
                        addresses.add(normalizeAddress(WiredDeviceIdentity.WIRED_DEVICE_ADDRESS))
                    }
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_BLE_SPEAKER -> {
                        val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            device.address
                        } else {
                            ""
                        }
                        if (address.isNullOrBlank()) {
                            DiagnosticLogger.log(
                                context, source, "SESSION_RECONCILE_SKIPPED",
                                device.productName?.toString() ?: "Bluetooth Audio Device",
                                "BLUETOOTH", "reason=connected_output_missing_device_address"
                            )
                            return
                        }
                        addresses.add(normalizeAddress(address))
                    }
                }
            }

            reconcileConnectedDevices(context, addresses, source)
        } catch (e: SecurityException) {
            DiagnosticLogger.log(
                context, source, "SESSION_RECONCILE_SKIPPED", "N/A", "AUDIO",
                "reason=audio_device_query_permission_denied; error=${e.message}"
            )
            Log.w(TAG, "Audio device reconciliation skipped due to permission", e)
        } catch (e: Exception) {
            DiagnosticLogger.log(
                context, source, "SESSION_RECONCILE_SKIPPED", "N/A", "AUDIO",
                "reason=audio_device_query_failed; error=${e.javaClass.simpleName}:${e.message}"
            )
            Log.e(TAG, "Audio device reconciliation failed", e)
        }
    }

    suspend fun connected(
        context: Context,
        deviceAddress: String,
        deviceName: String,
        connectionType: ConnectionType,
        source: String,
        reason: String,
        rawProductName: String? = null
    ) {
        if (deviceAddress.isBlank()) {
            DiagnosticLogger.log(
                context, source, "SESSION_CREATE_SKIPPED", deviceName, connectionType.name,
                "reason=missing_device_address; trigger=$reason"
            )
            return
        }

        val stableAddress = storedAddress(connectionType, deviceAddress)
        val displayName = if (connectionType == ConnectionType.WIRED) {
            WiredDeviceName.resolve(rawProductName ?: deviceName, Build.MODEL.orEmpty(), Build.MANUFACTURER.orEmpty())
        } else deviceName
        eventMutex.withLock {
            val dao = AppDatabase.getDatabase(context).sessionDao()
            if (connectionType == ConnectionType.WIRED && reason == "audio_device_added") {
                val activeSessions = dao.getActiveSessions()
                if (WiredHandoffPolicy.shouldSkipWiredAudioAdded(
                        activeSessions.map { OpenSessionSnapshot(it.id, it.connectionType, it.deviceAddress) }
                    )
                ) {
                    DiagnosticLogger.log(
                        context, source, "SESSION_CREATE_SKIPPED", displayName, connectionType.name,
                        "reason=bluetooth_session_active; trigger=audio_device_added; deviceAddress=$stableAddress"
                    )
                    return@withLock
                }
            }
            val existing = dao.getActiveSessionsForDevice(stableAddress)
            if (existing.isNotEmpty()) {
                val confirmedAt = System.currentTimeMillis()
                existing.forEach { session ->
                    SessionLastSeenStore.update(context, session.id, confirmedAt)
                }
                DiagnosticLogger.log(
                    context, source, "SESSION_CREATE_SKIPPED", displayName, connectionType.name,
                    "reason=duplicate_open_session; deviceAddress=$stableAddress; trigger=$reason" +
                        if (connectionType == ConnectionType.WIRED) "; rawProductName=${rawProductName.orEmpty()}; displayName=$displayName" else ""
                )
                Log.d(TAG, "Skipping duplicate connection for $deviceAddress")
                return
            }

            val sessionId = dao.insertSession(
                HeadphoneSession(
                    deviceName = displayName,
                    connectionType = connectionType,
                    deviceAddress = stableAddress,
                    connectedTime = System.currentTimeMillis(),
                    disconnectedTime = null,
                    isActive = true
                )
            )
            SessionLastSeenStore.update(context, sessionId, System.currentTimeMillis())
            DiagnosticLogger.log(
                context, source, "SESSION_CREATE", displayName, connectionType.name,
                "sessionId=$sessionId; deviceAddress=$stableAddress; reason=$reason" +
                    if (connectionType == ConnectionType.WIRED) "; rawProductName=${rawProductName.orEmpty()}; displayName=$displayName" else ""
            )
            Log.d(TAG, "Session started: $deviceName ($deviceAddress)")
        }
    }

    /**
     * Keeps an existing Bluetooth listening period intact when wired output
     * is plugged in. A wired session is created only when no Bluetooth session
     * is currently open.
     */
    suspend fun wiredPlugged(
        context: Context,
        deviceAddress: String,
        deviceName: String,
        rawProductName: String,
        source: String,
        eventTimestamp: Long
    ) {
        if (deviceAddress.isBlank()) {
            DiagnosticLogger.log(
                context, source, "SESSION_CREATE_SKIPPED", deviceName, ConnectionType.WIRED.name,
                "reason=missing_device_address; trigger=wired_plug_event; eventTimestamp=$eventTimestamp"
            )
            return
        }

        val stableAddress = WiredDeviceIdentity.WIRED_DEVICE_ADDRESS
        val displayName = WiredDeviceName.resolve(
            rawProductName, Build.MODEL.orEmpty(), Build.MANUFACTURER.orEmpty()
        )
        eventMutex.withLock {
            val dao = AppDatabase.getDatabase(context).sessionDao()
            val activeSessions = dao.getActiveSessions()
            val decision = WiredHandoffPolicy.onWiredPlug(
                activeSessions.map { OpenSessionSnapshot(it.id, it.connectionType, it.deviceAddress) },
                stableAddress
            )

            if (decision.skipReason != null) {
                DiagnosticLogger.log(
                    context, source, "SESSION_CREATE_SKIPPED", displayName, ConnectionType.WIRED.name,
                    "reason=${decision.skipReason}; trigger=wired_plug_event; deviceAddress=$stableAddress; " +
                        "eventTimestamp=$eventTimestamp; rawProductName=$rawProductName; displayName=$displayName"
                )
                return@withLock
            }

            if (decision.existingWiredSessionId != null) {
                SessionLastSeenStore.update(context, decision.existingWiredSessionId, eventTimestamp)
                DiagnosticLogger.log(
                    context, source, "SESSION_CREATE_SKIPPED", displayName, ConnectionType.WIRED.name,
                    "reason=duplicate_open_session; deviceAddress=$stableAddress; trigger=wired_plug_event; " +
                        "eventTimestamp=$eventTimestamp; rawProductName=$rawProductName; displayName=$displayName"
                )
                return@withLock
            }

            if (decision.shouldCreateWiredSession) {
                val sessionId = dao.insertSession(
                    HeadphoneSession(
                        deviceName = displayName,
                        connectionType = ConnectionType.WIRED,
                        deviceAddress = stableAddress,
                        connectedTime = eventTimestamp,
                        disconnectedTime = null,
                        isActive = true
                    )
                )
                SessionLastSeenStore.update(context, sessionId, eventTimestamp)
                DiagnosticLogger.log(
                    context, source, "SESSION_CREATE", displayName, ConnectionType.WIRED.name,
                    "sessionId=$sessionId; deviceAddress=$stableAddress; reason=wired_plug_event; " +
                        "eventTimestamp=$eventTimestamp; rawProductName=$rawProductName; displayName=$displayName"
                )
            }
        }
    }

    suspend fun disconnected(
        context: Context,
        deviceAddress: String,
        deviceName: String,
        connectionType: ConnectionType,
        source: String,
        reason: String
    ) {
        if (deviceAddress.isBlank()) {
            DiagnosticLogger.log(
                context, source, "SESSION_CLOSE_SKIPPED", deviceName, connectionType.name,
                "reason=missing_device_address; trigger=$reason"
            )
            return
        }

        val stableAddress = storedAddress(connectionType, deviceAddress)
        eventMutex.withLock {
            val dao = AppDatabase.getDatabase(context).sessionDao()
            if (connectionType == ConnectionType.WIRED) {
                val activeSessions = dao.getActiveSessions()
                val wiredSessionIds = WiredHandoffPolicy.wiredSessionIdsToCloseOnUnplug(
                    activeSessions.map { OpenSessionSnapshot(it.id, it.connectionType, it.deviceAddress) },
                    stableAddress
                )
                val wiredSessions = activeSessions.filter { it.id in wiredSessionIds }
                if (wiredSessions.isEmpty()) {
                    DiagnosticLogger.log(
                        context, source, "SESSION_CLOSE_SKIPPED", deviceName, connectionType.name,
                        "reason=no_matching_active_session; deviceAddress=$stableAddress; trigger=$reason"
                    )
                    return@withLock
                }

                val now = System.currentTimeMillis()
                wiredSessions.forEach { session ->
                    dao.updateSession(session.copy(disconnectedTime = now, isActive = false))
                    SessionLastSeenStore.clear(context, session.id)
                    DiagnosticLogger.log(
                        context, source, "SESSION_CLOSE", session.deviceName, session.connectionType.name,
                        "sessionId=${session.id}; deviceAddress=$stableAddress; reason=$reason"
                    )
                }
                Log.d(TAG, "Closed wired session(s) for $deviceAddress")
                return@withLock
            }

            val handoff = if (reason == "audio_device_removed" && connectionType == ConnectionType.BLUETOOTH) {
                WiredHandoffStore.consumeRecent(context, stableAddress, System.currentTimeMillis())
            } else {
                null
            }
            val dao = AppDatabase.getDatabase(context).sessionDao()
            val matchingSessions = dao.getActiveSessionsForDevice(stableAddress)
            val isGenuineBluetoothDisconnect = connectionType == ConnectionType.BLUETOOTH &&
                (reason == "bluetooth_a2dp_disconnected" || reason == "bluetooth_headset_disconnected")
            val bluetoothDisconnectDecision = if (isGenuineBluetoothDisconnect) {
                WiredHandoffPolicy.onBluetoothDisconnect(
                    dao.getActiveSessions().map {
                        OpenSessionSnapshot(it.id, it.connectionType, it.deviceAddress)
                    },
                    stableAddress,
                    WiredDeviceIdentity.WIRED_DEVICE_ADDRESS,
                    wiredOutputConnected = getConnectedWiredOutput(context) != null
                )
            } else {
                null
            }
            if (handoff == null &&
                connectionType == ConnectionType.BLUETOOTH &&
                reason == "audio_device_removed" &&
                matchingSessions.isNotEmpty() &&
                hasConnectedWiredOutput(context)
            ) {
                // The audio callback can race the wired broadcast. Leave the
                // Bluetooth row open for wiredPlugged() to close with the handoff reason.
                DiagnosticLogger.log(
                    context, source, "SESSION_CLOSE_SKIPPED", deviceName, connectionType.name,
                    "sessionId=${matchingSessions.first().id}; deviceAddress=$stableAddress; " +
                        "reason=wired_handoff_pending; trigger=$reason"
                )
                return@withLock
            }
            if (WiredHandoffPolicy.shouldSkipAudioRemoval(
                    connectionType,
                    reason,
                    handoffAlreadyClosed = handoff != null && matchingSessions.isEmpty()
                )
            ) {
                DiagnosticLogger.log(
                    context, source, "SESSION_CLOSE_SKIPPED", deviceName, connectionType.name,
                    "sessionId=${handoff?.closedSessionId ?: "unknown"}; deviceAddress=$stableAddress; " +
                        "reason=already_closed_by_handoff; handoffTo=${handoff?.wiredSessionId ?: "unknown"}; trigger=$reason"
                )
                return@withLock
            }
            if (matchingSessions.isEmpty()) {
                DiagnosticLogger.log(
                    context, source, "SESSION_CLOSE_SKIPPED", deviceName, connectionType.name,
                    "reason=no_matching_active_session; deviceAddress=$stableAddress; trigger=$reason"
                )
                return
            }

            val now = System.currentTimeMillis()
            val sessionsToClose = if (bluetoothDisconnectDecision != null) {
                matchingSessions.filter { it.id in bluetoothDisconnectDecision.bluetoothSessionIdsToClose }
            } else {
                matchingSessions
            }
            sessionsToClose.forEach { session ->
                dao.updateSession(session.copy(disconnectedTime = now, isActive = false))
                SessionLastSeenStore.clear(context, session.id)
                DiagnosticLogger.log(
                    context, source, "SESSION_CLOSE", session.deviceName, session.connectionType.name,
                    "sessionId=${session.id}; deviceAddress=$stableAddress; reason=$reason"
                )
            }

            if (bluetoothDisconnectDecision?.shouldCreateWiredSession == true) {
                // Re-query the live output list after closing Bluetooth. Do not
                // infer physical wired connectivity from a persisted session row.
                val wiredOutput = getConnectedWiredOutput(context)
                if (wiredOutput != null) {
                    val wiredAddress = WiredDeviceIdentity.WIRED_DEVICE_ADDRESS
                    val rawProductName = wiredOutput.productName?.toString().orEmpty()
                    val displayName = WiredDeviceName.resolve(
                        rawProductName, Build.MODEL.orEmpty(), Build.MANUFACTURER.orEmpty()
                    )
                    val wiredSessionId = dao.insertSession(
                        HeadphoneSession(
                            deviceName = displayName,
                            connectionType = ConnectionType.WIRED,
                            deviceAddress = wiredAddress,
                            connectedTime = now,
                            disconnectedTime = null,
                            isActive = true
                        )
                    )
                    SessionLastSeenStore.update(context, wiredSessionId, now)
                    DiagnosticLogger.log(
                        context, source, "SESSION_CREATE", displayName, ConnectionType.WIRED.name,
                        "sessionId=$wiredSessionId; deviceAddress=$wiredAddress; " +
                            "reason=wired_active_after_bluetooth_disconnect; rawProductName=$rawProductName; " +
                            "displayName=$displayName"
                    )
                }
            }
            Log.d(TAG, "Closed matching session(s) for $deviceAddress")
        }
    }

    /**
     * Refreshes timestamps only for open sessions whose device is currently
     * visible as a connected audio output. This avoids extending a session
     * after a disconnect that happened while the service was unable to observe it.
     */
    suspend fun refreshLastSeenForConnectedDevices(context: Context, source: String) {
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val connectedAddresses = mutableSetOf<String>()

            outputs.forEach { device ->
                val isTracked = device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
                if (!isTracked) return@forEach

                val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    device.address
                } else {
                    ""
                }
                val wired = device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                val stableAddress = if (wired) {
                    WiredDeviceIdentity.WIRED_DEVICE_ADDRESS
                } else {
                    address.takeIf { it.isNotBlank() }.orEmpty()
                }
                if (stableAddress.isNotBlank()) connectedAddresses.add(normalizeAddress(stableAddress))
            }

            eventMutex.withLock {
                val dao = AppDatabase.getDatabase(context).sessionDao()
                val now = System.currentTimeMillis()
                dao.getActiveSessions().forEach { session ->
                    if (session.deviceAddress.isNotBlank() &&
                        normalizeAddress(session.deviceAddress) in connectedAddresses
                    ) {
                        SessionLastSeenStore.update(context, session.id, now)
                    }
                }
            }
        } catch (e: SecurityException) {
            DiagnosticLogger.log(
                context, source, "SESSION_LAST_SEEN_SKIPPED", "N/A", "AUDIO",
                "reason=audio_device_query_permission_denied; error=${e.message}"
            )
        } catch (e: Exception) {
            DiagnosticLogger.log(
                context, source, "SESSION_LAST_SEEN_SKIPPED", "N/A", "AUDIO",
                "reason=audio_device_query_failed; error=${e.javaClass.simpleName}:${e.message}"
            )
            Log.e(TAG, "Unable to refresh last-seen timestamps", e)
        }
    }

    suspend fun reconcileConnectedDevices(
        context: Context,
        connectedDeviceAddresses: Set<String>,
        source: String = "reconciliation"
    ) {
        val stableAddresses = connectedDeviceAddresses.map { normalizeAddress(it) }.toSet()
        eventMutex.withLock {
            val dao = AppDatabase.getDatabase(context).sessionDao()
            val activeSessions = dao.getActiveSessions()
            val now = System.currentTimeMillis()

            if (activeSessions.isEmpty()) {
                DiagnosticLogger.log(
                    context, source, "SESSION_RECOVERY_DECISION", "N/A", "AUDIO",
                    "sessionId=none; lastSeenAt=missing; deviceState=NO_OPEN_SESSION; reason=no_open_session"
                )
                return@withLock
            }

            activeSessions.forEach { session ->
                if (session.deviceAddress.isBlank()) {
                    val lastSeenAt = SessionLastSeenStore.get(context, session.id)
                    DiagnosticLogger.log(
                        context, source, "SESSION_RECOVERY_DECISION", session.deviceName,
                        session.connectionType.name,
                        "sessionId=${session.id}; lastSeenAt=${lastSeenAt ?: "missing"}; " +
                            "deviceState=UNKNOWN; reason=legacy_session_without_device_address"
                    )
                    return@forEach
                }

                val connectedNow = normalizeAddress(session.deviceAddress) in stableAddresses
                val lastSeenAt = SessionLastSeenStore.get(context, session.id)
                val decision = SessionRecoveryPolicy.decide(
                    hasOpenSession = true,
                    deviceConnected = connectedNow,
                    lastSeenAt = lastSeenAt,
                    sessionStart = session.connectedTime,
                    now = now
                )
                val deviceState = if (connectedNow) "CONNECTED" else "ABSENT"

                DiagnosticLogger.log(
                    context, source, "SESSION_RECOVERY_DECISION", session.deviceName,
                    session.connectionType.name,
                    "sessionId=${session.id}; lastSeenAt=${lastSeenAt ?: "missing"}; " +
                        "deviceState=$deviceState; reason=${decision.reason}" +
                        (decision.closeAt?.let { "; closeTime=$it" } ?: "")
                )

                when (decision.action) {
                    SessionRecoveryAction.NO_OPEN_SESSION,
                    SessionRecoveryAction.KEEP_OPEN -> {
                        if (connectedNow) {
                            SessionLastSeenStore.update(context, session.id, now)
                        }
                    }
                    SessionRecoveryAction.CLOSE_ABSENT,
                    SessionRecoveryAction.CLOSE_GAP,
                    SessionRecoveryAction.CLOSE_LEGACY -> {
                        val closeTime = decision.closeAt ?: session.connectedTime
                        dao.updateSession(
                            session.copy(disconnectedTime = closeTime, isActive = false)
                        )
                        SessionLastSeenStore.clear(context, session.id)
                        DiagnosticLogger.log(
                            context, source, "SESSION_CLOSE", session.deviceName,
                            session.connectionType.name,
                            "sessionId=${session.id}; deviceAddress=${session.deviceAddress}; " +
                                "reason=${decision.reason}; closeTime=$closeTime"
                        )

                        if (decision.createReplacement) {
                            val newSessionId = dao.insertSession(
                                HeadphoneSession(
                                    deviceName = if (session.connectionType == ConnectionType.WIRED) {
                                        WiredDeviceName.resolve(session.deviceName, Build.MODEL.orEmpty(), Build.MANUFACTURER.orEmpty())
                                    } else session.deviceName,
                                    connectionType = session.connectionType,
                                    deviceAddress = storedAddress(session.connectionType, session.deviceAddress),
                                    connectedTime = now,
                                    disconnectedTime = null,
                                    isActive = true
                                )
                            )
                            SessionLastSeenStore.update(context, newSessionId, now)
                            val replacementDisplayName = if (session.connectionType == ConnectionType.WIRED) {
                                WiredDeviceName.resolve(session.deviceName, Build.MODEL.orEmpty(), Build.MANUFACTURER.orEmpty())
                            } else session.deviceName
                            DiagnosticLogger.log(
                                context, source, "SESSION_CREATE", replacementDisplayName,
                                session.connectionType.name,
                                "sessionId=$newSessionId; deviceAddress=${storedAddress(session.connectionType, session.deviceAddress)}; " +
                                    "reason=reconnected_after_gap" +
                                    if (session.connectionType == ConnectionType.WIRED) {
                                        "; rawProductName=${session.deviceName}; displayName=${WiredDeviceName.resolve(session.deviceName, Build.MODEL.orEmpty(), Build.MANUFACTURER.orEmpty())}"
                                    } else ""
                            )
                        }
                    }
                }
            }
        }
    }
}
