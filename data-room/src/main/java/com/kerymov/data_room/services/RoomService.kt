package com.kerymov.data_room.services

import com.kerymov.data_common_speedcubing.models.ResultDto
import com.kerymov.data_common_speedcubing.models.SolveDto
import com.kerymov.data_room.models.NewSolveResultDto
import com.kerymov.domain_core.auth.AuthTokenProvider
import com.microsoft.signalr.HubConnectionBuilder
import com.microsoft.signalr.HubConnectionState
import io.reactivex.rxjava3.core.Single
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking

class RoomService(tokenProvider: AuthTokenProvider) {

    private enum class Method(val raw: String) {
        FETCH_AND_SEND_NEW_RESULT("NewResult"),
        FETCH_FINISHED_SOLVE("SolveFinished"),
        FETCH_USER_LEFT("UserLeft"),
        FETCH_NEW_USER("NewUser"),
        SEND_ASK_NEW_SOLVE("AskForNewSolve"),
        SEND_FORCE_NEW_SOLVE("ForceNewSolve"),
        SEND_JOIN_ROOM("JoinGroup"),
        SEND_LEAVE_ROOM("LeaveGroup"),
        SEND_CHANGE_PUZZLE("ChangePuzzle"),
        FETCH_ROOM_REMOVED("Removed"),
        FETCH_RESULT_REMOVED("ResultRemove"),
    }

    val newUsers: Flow<String> = callbackFlow {
        val subscription = connection.on(
            Method.FETCH_NEW_USER.raw,
            { username ->
                trySend(username)
            },
            String::class.java,
        )
        awaitClose {
            subscription.unsubscribe()
        }
    }

    val leftUsers: Flow<String> = callbackFlow {
        val subscription = connection.on(
            Method.FETCH_USER_LEFT.raw,
            { username -> trySend(username) },
            String::class.java,
        )
        awaitClose {
            subscription.unsubscribe()
        }
    }

    val results: Flow<ResultDto> = callbackFlow {
        val subscription = connection.on(
            Method.FETCH_AND_SEND_NEW_RESULT.raw,
            { result -> trySend(result) },
            ResultDto::class.java,
        )
        awaitClose {
            subscription.unsubscribe()
        }
    }

    val finishedSolves: Flow<SolveDto> = callbackFlow {
        val subscription = connection.on(
            Method.FETCH_FINISHED_SOLVE.raw,
            { solve ->
                trySend(solve)
            },
            SolveDto::class.java
        )
        awaitClose {
            subscription.unsubscribe()
        }
    }

    fun joinRoom(roomName: String, onComplete: () -> Unit) {
        try {
            if (connection.connectionState == HubConnectionState.DISCONNECTED) {
                connection.start().blockingAwait()
            }
            connection.invoke(Method.SEND_JOIN_ROOM.raw, roomName).blockingAwait()
            onComplete()
        } catch (_: Exception) {
            // Avoid crashing caller thread on connection/invocation errors
        }
    }

    fun leaveRoom(roomName: String) {
        try {
            if (connection.connectionState == HubConnectionState.CONNECTED) {
                connection.invoke(Method.SEND_LEAVE_ROOM.raw, roomName).blockingAwait()
            }
        } catch (_: Exception) {
            // Ignore leave invocation errors
        } finally {
            try {
                if (connection.connectionState != HubConnectionState.DISCONNECTED) {
                    connection.stop().blockingAwait()
                }
            } catch (_: Exception) {
                // Ignore stop errors
            }
        }
    }

    fun askForNewSolve(roomId: String) {
        connection.invoke(Method.SEND_ASK_NEW_SOLVE.raw, roomId)
    }

    fun forceNewSolve(roomId: String) {
        connection.invoke(Method.SEND_FORCE_NEW_SOLVE.raw, roomId)
    }

    fun changePuzzle(roomId: String) {
        TODO()
    }

    fun sendSolveResult(result: NewSolveResultDto) {
        connection
            .invoke(
                Method.FETCH_AND_SEND_NEW_RESULT.raw,
                result
            )
    }

    private val connection = HubConnectionBuilder
        .create("https://team-cubing.azurewebsites.net/api/hubs/room")
        .withHeaders(mapOf("Content-Type" to "application/json"))
        .withAccessTokenProvider(
            Single.defer { Single.just(
                runBlocking { tokenProvider.authToken.firstOrNull() } ?: "")
            }
        )
        .build()
}