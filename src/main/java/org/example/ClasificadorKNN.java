package org.example;

import java.util.*;

public class ClasificadorKNN {

    public enum EstadoDecision {
        VALIDO,
        LIMITE_BLANCO,
        LIMITE_NEGRO,
        MUY_ALEJADO,
        SIN_DATOS
    }

    public record Muestra(int r, int g, int b, double x, double y, String color) {}

    public record Vecino(Muestra muestra, double distancia, boolean dentroDeRadio) {}

    public record ResultadoKNN(
            int r, int g, int b,
            double promedioPulso,
            double x, double y,
            EstadoDecision estado,
            String colorGanador,
            List<Vecino> kVecinos,
            Map<String, Integer> conteoVotos,
            double radioAnilloK
    ) {}

    private int kVecinos = 5;
    private double limiteBlanco = 55.0;  // Periodo menor o igual a esto = demasiado claro (Blanco)
    private double limiteNegro = 220.0;  // Periodo mayor o igual a esto = demasiado oscuro (Negro / aire)
    private double radioMaximo = 12.0;   // Radio máximo permitido en el plano 2D

    private final List<Muestra> dataset = new ArrayList<>();

    public synchronized void setDataset(List<Muestra> nuevasMuestras) {
        dataset.clear();
        dataset.addAll(nuevasMuestras);
    }

    public synchronized List<Muestra> getDatasetSnapshot() {
        return new ArrayList<>(dataset);
    }

    public synchronized int getTotalMuestras() {
        return dataset.size();
    }

    public int getKVecinos() { return kVecinos; }
    public void setKVecinos(int k) { this.kVecinos = Math.max(1, k); }

    public double getLimiteBlanco() { return limiteBlanco; }
    public void setLimiteBlanco(double limiteBlanco) { this.limiteBlanco = limiteBlanco; }

    public double getLimiteNegro() { return limiteNegro; }
    public void setLimiteNegro(double limiteNegro) { this.limiteNegro = limiteNegro; }

    public double getRadioMaximo() { return radioMaximo; }
    public void setRadioMaximo(double radioMaximo) { this.radioMaximo = radioMaximo; }

    /**
     * Proyecta una lectura cruda (R, G, B) del TCS3200 al plano cromático 2D ortonormal.
     * Eje X: Verde (-) <-> Rojo (+)
     * Eje Y: Azul (-)  <-> Amarillo (+)
     */
    public static double[] proyectar2D(int r, int g, int b) {
        if (r <= 0 || g <= 0 || b <= 0) {
            return new double[]{0.0, 0.0};
        }
        double ir = 1.0 / r;
        double ig = 1.0 / g;
        double ib = 1.0 / b;
        double suma = ir + ig + ib;

        double nr = ir / suma;
        double ng = ig / suma;
        double nb = ib / suma;

        double x = ((nr - ng) / Math.sqrt(2.0)) * 100.0;
        double y = ((nr + ng - 2.0 * nb) / Math.sqrt(6.0)) * 100.0;
        return new double[]{x, y};
    }

    public static Muestra crearMuestra(int r, int g, int b, String color) {
        double[] xy = proyectar2D(r, g, b);
        return new Muestra(r, g, b, xy[0], xy[1], color);
    }

    public synchronized ResultadoKNN clasificar(int r, int g, int b) {
        double promedio = (r + g + b) / 3.0;
        double[] xy = proyectar2D(r, g, b);
        double x = xy[0];
        double y = xy[1];

        // 1. Verificar límite mínimo (Blanco) y máximo (Negro / sin señal)
        if (r <= 0 || g <= 0 || b <= 0 || promedio >= limiteNegro) {
            return new ResultadoKNN(r, g, b, promedio, x, y,
                    EstadoDecision.LIMITE_NEGRO, null, List.of(), Map.of(), 0.0);
        }
        if (promedio <= limiteBlanco) {
            return new ResultadoKNN(r, g, b, promedio, x, y,
                    EstadoDecision.LIMITE_BLANCO, null, List.of(), Map.of(), 0.0);
        }

        if (dataset.isEmpty()) {
            return new ResultadoKNN(r, g, b, promedio, x, y,
                    EstadoDecision.SIN_DATOS, null, List.of(), Map.of(), 0.0);
        }

        // 2. Calcular distancia euclidiana 2D a todas las muestras entrenadas
        List<Vecino> todos = new ArrayList<>(dataset.size());
        for (Muestra m : dataset) {
            double d = Math.hypot(x - m.x(), y - m.y());
            todos.add(new Vecino(m, d, d <= radioMaximo));
        }
        todos.sort(Comparator.comparingDouble(Vecino::distancia));

        int k = Math.min(kVecinos, todos.size());
        List<Vecino> kMasCercanos = new ArrayList<>(todos.subList(0, k));
        double radioAnilloK = kMasCercanos.get(k - 1).distancia();

        // 3. Contar votos únicamente entre los vecinos que caen dentro del radio máximo permitido
        Map<String, Integer> votos = new LinkedHashMap<>();
        int dentro = 0;
        for (Vecino v : kMasCercanos) {
            if (v.dentroDeRadio()) {
                dentro++;
                String c = v.muestra().color();
                votos.put(c, votos.getOrDefault(c, 0) + 1);
            }
        }

        // Exigir al menos mayoría simple (ej. 3 de 5) dentro del radio permitido para no aceptar ruido
        int minimoRequerido = Math.max(1, (k / 2) + 1);
        if (dentro < minimoRequerido) {
            return new ResultadoKNN(r, g, b, promedio, x, y,
                    EstadoDecision.MUY_ALEJADO, null, kMasCercanos, votos, radioAnilloK);
        }

        String ganador = null;
        int maxVotos = -1;
        for (Map.Entry<String, Integer> entry : votos.entrySet()) {
            if (entry.getValue() > maxVotos) {
                maxVotos = entry.getValue();
                ganador = entry.getKey();
            }
        }

        return new ResultadoKNN(r, g, b, promedio, x, y,
                EstadoDecision.VALIDO, ganador, kMasCercanos, votos, radioAnilloK);
    }
}