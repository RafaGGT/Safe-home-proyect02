package com.rafaggt.safehome

import org.eclipse.paho.client.mqttv3.*
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import kotlin.concurrent.thread

/**
 * Cliente MQTT de un usuario. Se suscribe al tópico propio (lectura y
 * escritura) y, opcionalmente, a los tópicos de cuentas que compartieron su
 * hogar contigo (uidsCompartidos): esos son solo de lectura, nunca se publica
 * ahí, por eso no es recíproco por defecto.
 *
 * onMensaje(uidOrigen, topico, mensaje, esSincronizacion):
 *   uidOrigen indica de qué hogar vino el mensaje (propio o compartido).
 *   esSincronizacion = true cuando el broker entrega el último estado guardado
 *   (mensaje retained) al conectarse; en ese caso NO se debe alertar.
 */
class MqttManager(
    private val uidPropio: String,
    private val uidsCompartidos: List<String>,
    private val onMensaje: (uidOrigen: String, topico: String, mensaje: String, esSincronizacion: Boolean) -> Unit,
    private val onEstadoConexion: (Boolean) -> Unit
) {
    private val serverUri = "ssl://broker.hivemq.com:8883"
    private val todosLosUids = (listOf(uidPropio) + uidsCompartidos).distinct()
    private val clientId = "SafeHomeApp-" + System.currentTimeMillis()

    private var client: MqttClient? = null

    @Volatile
    private var activo = true

    @Volatile
    private var esReconexion = false

    private fun topicoHeartbeat(uid: String) = "safehome/$uid/heartbeat"
    private fun topicoPuerta(uid: String) = "safehome/$uid/puerta"

    fun conectar() {
        thread {
            try {
                val mqttClient = MqttClient(serverUri, clientId, MemoryPersistence())
                client = mqttClient

                mqttClient.setCallback(object : MqttCallbackExtended {
                    override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                        esReconexion = reconnect
                        todosLosUids.forEach { uid ->
                            mqttClient.subscribe(topicoHeartbeat(uid), 0)
                            mqttClient.subscribe(topicoPuerta(uid), 0)
                        }
                        if (activo) onEstadoConexion(true)
                    }

                    override fun connectionLost(cause: Throwable?) {
                        if (activo) onEstadoConexion(false)
                    }

                    override fun messageArrived(topic: String?, message: MqttMessage?) {
                        if (!activo || topic == null || message == null) return
                        // Tópico: safehome/{uid}/heartbeat|puerta -> extraemos el uid.
                        val uidOrigen = topic.removePrefix("safehome/").substringBefore("/")
                        // Al reconectar sí se alerta si el estado cambió mientras estuvimos offline.
                        val sincronizacion = message.isRetained && !esReconexion
                        onMensaje(uidOrigen, topic, String(message.payload), sincronizacion)
                    }

                    override fun deliveryComplete(token: IMqttDeliveryToken?) {}
                })

                val options = MqttConnectOptions().apply {
                    isCleanSession = true
                    connectionTimeout = 10
                    keepAliveInterval = 15
                    isAutomaticReconnect = true
                }

                // La reconexión automática solo funciona después de la primera conexión,
                // por eso reintentamos aquí si arrancamos sin internet.
                while (activo && !mqttClient.isConnected) {
                    try {
                        mqttClient.connect(options)
                    } catch (e: Exception) {
                        if (activo) onEstadoConexion(false)
                        Thread.sleep(5000)
                    }
                }
            } catch (e: Exception) {
                if (activo) onEstadoConexion(false)
            }
        }
    }

    /**
     * Ambos mensajes son retained: un celular que se conecta después recibe el
     * último estado. Solo se publica en el tópico propio: nunca se puede
     * controlar el hogar de otra cuenta, solo verlo (lectura compartida).
     */
    private fun publicar(topic: String, payload: String) {
        thread {
            try {
                val mensaje = MqttMessage(payload.toByteArray()).apply { isRetained = true }
                client?.publish(topic, mensaje)
            } catch (e: Exception) { }
        }
    }

    fun publicarHeartbeat(estado: String) = publicar(topicoHeartbeat(uidPropio), estado)

    fun publicarPuerta(abierta: Boolean) =
        publicar(topicoPuerta(uidPropio), if (abierta) "ABIERTA" else "CERRADA")

    fun desconectar() {
        activo = false
        thread {
            try {
                client?.disconnect()
            } catch (e: Exception) { }
            try {
                client?.close()
            } catch (e: Exception) { }
        }
    }
}