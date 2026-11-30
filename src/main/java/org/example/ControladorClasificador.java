package org.example;

import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

public class ControladorClasificador {

    private enum Estado {
        ESPERANDO_TAPA,
        CONFIRMANDO_COLOR,
        CLASIFICANDO
    }

    private Estado estadoActual = Estado.ESPERANDO_TAPA;
    private long tiempoInicioConfirmacion = 0;
    private long tiempoInicioClasificacion = 0;
    private final Map<String, Integer> votos = new HashMap<>();
    private int lecturasTomadas = 0;

    private static final int LECTURAS_PARA_CONFIRMAR = 5;
    private static final long PAUSA_ESTABILIZACION_MS = 300;
    private static final long TIMEOUT_CLASIFICACION_MS = 6000;

    private final OutputStream salidaSerial;

    public ControladorClasificador(OutputStream salidaSerial) {
        this.salidaSerial = salidaSerial;
    }

    public void notificarListo() {
        estadoActual = Estado.ESPERANDO_TAPA;
    }

    public void procesarColor(String colorDetectado) {
        // Respaldo: si se perdiera el "LISTO" del Arduino, desbloquea tras 6 segundos
        if (estadoActual == Estado.CLASIFICANDO) {
            if (System.currentTimeMillis() - tiempoInicioClasificacion > TIMEOUT_CLASIFICACION_MS) {
                estadoActual = Estado.ESPERANDO_TAPA;
            }
            return;
        }

        switch (estadoActual) {
            case ESPERANDO_TAPA:
                // Solo dispara la secuencia si detecta uno de los 4 colores de la botella
                if (colorDetectado != null && mapearColorAComando(colorDetectado) != 0) {
                    enviarComando('T'); // Cierra el cartón para frenar la siguiente tapa
                    votos.clear();
                    lecturasTomadas = 0;
                    tiempoInicioConfirmacion = System.currentTimeMillis();
                    estadoActual = Estado.CONFIRMANDO_COLOR;
                }
                break;

            case CONFIRMANDO_COLOR:
                if (System.currentTimeMillis() - tiempoInicioConfirmacion < PAUSA_ESTABILIZACION_MS) {
                    return;
                }

                String etiqueta = (colorDetectado == null) ? "Desconocido" : colorDetectado;
                votos.put(etiqueta, votos.getOrDefault(etiqueta, 0) + 1);
                lecturasTomadas++;

                if (lecturasTomadas >= LECTURAS_PARA_CONFIRMAR) {
                    String colorGanador = obtenerColorMasVotado();
                    char comando = mapearColorAComando(colorGanador);

                    if (comando != 0) {
                        estadoActual = Estado.CLASIFICANDO;
                        tiempoInicioClasificacion = System.currentTimeMillis();
                        enviarComando(comando); // Gira botella + golpea tapa + reabre compuerta
                    } else {
                        enviarComando('O'); // Falsa lectura: vuelve a abrir la compuerta
                        estadoActual = Estado.ESPERANDO_TAPA;
                    }
                }
                break;
        }
    }

    private String obtenerColorMasVotado() {
        String ganador = "Desconocido";
        int maxVotos = -1;
        for (Map.Entry<String, Integer> entry : votos.entrySet()) {
            if (entry.getValue() > maxVotos) {
                maxVotos = entry.getValue();
                ganador = entry.getKey();
            }
        }
        return ganador;
    }

    private char mapearColorAComando(String color) {
        switch (color.toLowerCase()) {
            case "azul":     return '1';
            case "amarillo": return '2';
            case "rojo":     return '3';
            case "verde":    return '4';
            default:         return 0;
        }
    }

    private void enviarComando(char cmd) {
        try {
            salidaSerial.write(cmd);
            salidaSerial.flush();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}