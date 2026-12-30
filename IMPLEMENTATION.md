# ShizuCallRecorder API - Implementation Guide

This guide covers integrating the **ShizuCallRecorder API** library as either a client (third-party dialer / automation app) or a server (ShizuCallRecorder and compatible forks).

The API is designed to only have one server on the whole device, while multiple clients can bind to it.

## Client Integration (Third-Party Dialers/Others)

### 1. Request the bind permission

```xml
<uses-permission android:name="com.kitsumed.shizucallrecorder.api.permission.BIND_SERVICE" />
```

Because the host declares this permission with `android:protectionLevel="dangerous"`, request it at runtime before calling `client.bind()`.

> [!IMPORTANT]
> Before binding, **you must show to your user which server you will be bound to**. You can use `RecorderApiClient.resolveService(context)` to get the target app name and packageName for display.
> This is important because a bad actor could register as a server (meaning they also control the text shown in the runtime permission popup). As such, it is your client responsibility to tell the user who will really receive the
> sensible call information and to tell them what you will share.


### 2. Bind to the service and listen for updates

Create a `RecorderApiClient` with a `RecordingListener` and call `bind()` to connect and initialize the session:

This mockup may become outdated in the future. Refer to the library KDoc once imported.
The library dynamically resolves the service at runtime to support any compatible fork of ShizuCallRecorder or even others apps that just implemented the API.

```kotlin
val client = RecorderApiClient(
    context = context,
    listener = object : RecordingListener {
        override fun onConnected() {
            // Messenger is connected and initialized. Safe to call reportCallStarted() now.
        }

        override fun onRecordingStateChanged(state: RecordingState) {
            when (state) {
                RecordingState.UNAVAILABLE -> { /* Not ready or disconnected */ }
                RecordingState.READY -> { /* Ready to start */ }
                RecordingState.ACTIVE -> { /* Currently recording */ }
                RecordingState.PAUSED -> { /* Paused */ }
            }
        }

        override fun onError(error: RecordingError) {
            // Handle error.code and optional error.message
        }

        override fun onDisconnected() {
            // Remote service disconnected or unbound
        }
    },
)

when (val result = client.bind()) {
    BindResult.Bound -> { /* Connection completes via onConnected() */ }
    BindResult.NotFound -> { /* No valid recorder app installed (no "server" found) */ }
    is BindResult.PermissionDenied -> { /* Missing runtime permission, or the "server" app used banned parameters in their permission declaration */ }
    is BindResult.Failed -> { /* Other failures */ }
}
```

### 3. Report call events and request recording actions

> Note: When you are unsure of the information, leave the field to `null`. The server will handle it however it wants.

```kotlin
val callInfo = CallInfo(
    callerName = "Kitsumed",
    phoneNumber = "+15551234567",
    direction = CallDirection.INCOMING,
    isVoip = false,
    callApplicationPackage = "com.android.phone",
    simSlotIndex = 0,
)

client.reportCallStarted(callInfo) { result ->
    if (result is ApiResult.Failure) {
        // Handle result.error
    }
}

client.requestStartRecording { result -> /* starts or resumes if paused */ }
client.requestPauseRecording { result -> /* pauses active recording */ }
client.reportCallEnded()
client.unbind() // when you known you are done and no other call will start soon
```

## Server Integration (ShizuCallRecorder & Forks)

### 1. Declare the permission and exported service

The recording app defines the custom permission and guards its exported service with it:

```xml
<permission
    android:name="com.kitsumed.shizucallrecorder.api.permission.BIND_SERVICE"
    android:protectionLevel="dangerous" />

<service
    android:name=".api.RecorderApiService"
    android:exported="true"
    android:permission="com.kitsumed.shizucallrecorder.api.permission.BIND_SERVICE">
    <intent-filter>
        <action android:name="com.kitsumed.shizucallrecorder.api.ACTION_BIND" />
    </intent-filter>
</service>
```

> Do **not** assign a `android:permissionGroup` (clients is coded to reject grouped permissions to prevent silent auto-grants, and also require `protectionLevel="dangerous"`). Clients bind strictly to the single `ACTION_BIND` service owned by the package that declares `PERMISSION_BIND_SERVICE`.

### 2. Extend `RecorderApiService`

```kotlin
class MyRecorderApiService : RecorderApiService(RecordingState.UNAVAILABLE) {

    override fun isClientAuthorized(client: ClientHandle): Boolean {
        // Enforce your own policy. This is independent of the runtime permission check and checked at every request.
        // By default this always return true.
        return true
    }

    // etc...
}
```

Push state changes and recording failures:

```kotlin
updateRecordingState(RecordingState.READY)
updateRecordingState(RecordingState.ACTIVE)
updateRecordingState(RecordingState.PAUSED)
notifyRecordingError(RecordingError(RecordingErrorCode.STORAGE_ERROR, "Recording folder missing"))
```