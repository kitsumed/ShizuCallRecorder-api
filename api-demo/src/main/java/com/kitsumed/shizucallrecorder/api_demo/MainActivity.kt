package com.kitsumed.shizucallrecorder.api_demo

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.kitsumed.shizucallrecorder.api.data.ApiResult
import com.kitsumed.shizucallrecorder.api.data.call.CallDirection
import com.kitsumed.shizucallrecorder.api.data.call.CallInfo
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingError
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingErrorCode
import com.kitsumed.shizucallrecorder.api.client.RecordingListener
import com.kitsumed.shizucallrecorder.api.data.recording.RecordingState
import com.kitsumed.shizucallrecorder.api.client.RecorderApiClient
import com.kitsumed.shizucallrecorder.api.ShizuCallRecorderContract

class MainActivity : ComponentActivity() {

    private lateinit var client: RecorderApiClient
    private var clientConnected by mutableStateOf(false)
    private var clientState by mutableStateOf(RecordingState.UNAVAILABLE)

    private val requestBindPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) bindClient()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        client = RecorderApiClient(
            context = this,
            listener = object : RecordingListener {
                override fun onConnected() {
                    clientConnected = true
                    DemoState.log("CLIENT", "onConnected()")
                }

                override fun onDisconnected() {
                    clientConnected = false
                    DemoState.log("CLIENT", "onDisconnected()")
                }

                override fun onRecordingStateChanged(state: RecordingState) {
                    clientState = state
                    DemoState.log("CLIENT", "onRecordingStateChanged($state)")
                }

                override fun onError(error: RecordingError) {
                    DemoState.log("CLIENT", "onError(${error.code}: ${error.message})")
                }
            },
        )

        setContent {
            MaterialTheme {
                DemoScreen(
                    isConnected = clientConnected,
                    clientState = clientState,
                    onBind = { bindWithPermissionCheck() },
                    onUnbind = { unbindClient() },
                    onCallStarted = { sendCallStarted() },
                    onCallEnded = { sendCallEnded() },
                    onStartRecording = { sendStartRecording() },
                    onPauseRecording = { sendPauseRecording() },
                )
            }
        }
    }

    override fun onDestroy() {
        client.unbind()
        super.onDestroy()
    }

    private fun bindWithPermissionCheck() {
        val permission = ShizuCallRecorderContract.PERMISSION_BIND_SERVICE
        if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
            requestBindPermission.launch(permission)
            return
        }
        bindClient()
    }

    private fun bindClient() {
        DemoState.log("CLIENT", "bind() -> ${client.bind()}")
    }

    private fun unbindClient() {
        client.unbind()
        DemoState.log("CLIENT", "unbind()")
    }

    private fun sendCallStarted() {
        val info = CallInfo(
            callerName = "Alice Demo",
            phoneNumber = "+15551234567",
            direction = CallDirection.INCOMING,
            isVoip = false,
            callApplicationPackage = packageName,
            simSlotIndex = 0,
        )
        client.reportCallStarted(info) { logResult("reportCallStarted", it) }
    }

    private fun sendCallEnded() {
        client.reportCallEnded { logResult("reportCallEnded", it) }
    }

    private fun sendStartRecording() {
        client.requestStartRecording { logResult("requestStartRecording", it) }
    }

    private fun sendPauseRecording() {
        client.requestPauseRecording { logResult("requestPauseRecording", it) }
    }

    private fun logResult(action: String, result: ApiResult) {
        DemoState.log("CLIENT", "$action -> $result")
    }
}

@Composable
private fun DemoScreen(
    isConnected: Boolean,
    clientState: RecordingState,
    onBind: () -> Unit,
    onUnbind: () -> Unit,
    onCallStarted: () -> Unit,
    onCallEnded: () -> Unit,
    onStartRecording: () -> Unit,
    onPauseRecording: () -> Unit,
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Client (connected=$isConnected, state=$clientState)", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onBind) { Text("Bind") }
                OutlinedButton(onClick = onUnbind) { Text("Unbind") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onCallStarted) { Text("Call Started") }
                OutlinedButton(onClick = onCallEnded) { Text("Call Ended") }
                Button(onClick = onStartRecording) { Text("Start / Resume") }
                OutlinedButton(onClick = onPauseRecording) { Text("Pause") }
            }

            Text("Server (running=${DemoState.hostRunning}, state=${DemoState.serverState})", style = MaterialTheme.typography.titleMedium)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Allow clients")
                Switch(
                    checked = DemoState.allowClients,
                    onCheckedChange = { DemoState.allowClients = it },
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecordingState.entries.forEach { state ->
                    OutlinedButton(onClick = { DemoState.updateServerState(state) }) {
                        Text(state.name)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecordingErrorCode.entries.forEach { code ->
                    OutlinedButton(
                        onClick = { DemoState.sendServerError(RecordingError(code, "Demo $code")) },
                    ) {
                        Text(code.name)
                    }
                }
            }
        }
    }
}