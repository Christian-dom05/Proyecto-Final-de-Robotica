package org.example;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.util.List;

public class PanelKNN extends JPanel {

    private static final Color FONDO = new Color(8, 8, 12);
    private static final Color CREMA = new Color(243, 232, 178);
    private static final Color GRILLA = new Color(34, 34, 44);
    private static final Color TEXTO_SUAVE = new Color(115, 115, 130);

    private List<ClasificadorKNN.Muestra> muestras = List.of();
    private ClasificadorKNN.ResultadoKNN resultado;
    private int kActual = 5;
    private double radioMaximo = 12.0;

    public PanelKNN() {
        setBackground(FONDO);
        setPreferredSize(new Dimension(640, 600));
    }

    public void actualizarEscena(
            List<ClasificadorKNN.Muestra> muestras,
            ClasificadorKNN.ResultadoKNN resultado,
            int kActual,
            double radioMaximo
    ) {
        this.muestras = muestras;
        this.resultado = resultado;
        this.kActual = kActual;
        this.radioMaximo = radioMaximo;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int w = getWidth();
        int h = getHeight();

        // Fondo negro puro
        g2.setColor(FONDO);
        g2.fillRect(0, 0, w, h);

        // Encabezado "K = 5" estilo pizarra
        g2.setColor(CREMA);
        g2.setFont(new Font("Serif", Font.PLAIN, 32));
        String titulo = "K = " + kActual;
        FontMetrics fmTitulo = g2.getFontMetrics();
        g2.drawString(titulo, (w - fmTitulo.stringWidth(titulo)) / 2, 44);

        // Área cuadrada centrada para garantizar que los círculos nunca se deformen en elipses
        int margenTop = 64;
        int margenBottom = 46;
        int margenLados = 32;
        int lado = Math.max(120, Math.min(w - margenLados * 2, h - margenTop - margenBottom));
        double cx = w / 2.0;
        double cy = margenTop + (h - margenTop - margenBottom) / 2.0;

        // Rango dinámico anclado a las muestras (para que los grupos no salten al moverse "?")
        double maxCoord = 22.0;
        for (ClasificadorKNN.Muestra m : muestras) {
            maxCoord = Math.max(maxCoord, Math.hypot(m.x(), m.y()) * 1.35);
        }
        double pxPorUnidad = (lado / 2.0) / maxCoord;

        dibujarEjesYReferencias(g2, cx, cy, lado, pxPorUnidad, maxCoord);

        // Si no hay dataset cargado
        if (muestras.isEmpty()) {
            g2.setColor(TEXTO_SUAVE);
            g2.setFont(new Font("SansSerif", Font.PLAIN, 15));
            String msg = "Carga un archivo TXT para ver los colores en el plano";
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(msg, (w - fm.stringWidth(msg)) / 2, (int) cy);
            g2.dispose();
            return;
        }

        // 1. Dibujar todas las muestras entrenadas esparcidas en el plano
        for (ClasificadorKNN.Muestra m : muestras) {
            double sx = cx + m.x() * pxPorUnidad;
            double sy = cy - m.y() * pxPorUnidad;
            Color c = colorVisual(m.color());

            // Halo sutil
            g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 45));
            g2.fill(new Ellipse2D.Double(sx - 10, sy - 10, 20, 20));

            // Punto de muestra
            g2.setColor(c);
            g2.fill(new Ellipse2D.Double(sx - 6.5, sy - 6.5, 13, 13));
        }

        // 2. Dibujar lectura actual del sensor ("?") + distancias + círculo de vecinos
        if (resultado != null) {
            dibujarLecturaActiva(g2, cx, cy, lado, pxPorUnidad);
        }

        // Leyenda inferior discreta
        dibujarLeyendaInferior(g2, w, h);

        g2.dispose();
    }

    private void dibujarEjesYReferencias(Graphics2D g2, double cx, double cy, int lado, double pxPorUnidad, double maxCoord) {
        int half = lado / 2;

        // Ejes centrales tenues
        g2.setColor(GRILLA);
        g2.setStroke(new BasicStroke(1.0f));
        g2.draw(new Line2D.Double(cx - half, cy, cx + half, cy));
        g2.draw(new Line2D.Double(cx, cy - half, cx, cy + half));

        // Círculos guía concéntricos
        Stroke punteado = new BasicStroke(1.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0, new float[]{4, 6}, 0);
        g2.setStroke(punteado);
        for (double frac : new double[]{0.35, 0.70, 1.0}) {
            double rPx = half * frac;
            g2.draw(new Ellipse2D.Double(cx - rPx, cy - rPx, rPx * 2, rPx * 2));
        }

        // Etiquetas cardinales discretas de orientación cromática
        g2.setFont(new Font("SansSerif", Font.BOLD, 11));
        g2.setColor(new Color(255, 205, 45, 110));
        centrarTexto(g2, "AMARILLO", cx, cy - half - 8);

        g2.setColor(new Color(75, 165, 255, 110));
        centrarTexto(g2, "AZUL", cx, cy + half + 16);

        g2.setColor(new Color(255, 100, 85, 110));
        g2.drawString("ROJO", (float) (cx + half - 32), (float) (cy - 6));

        g2.setColor(new Color(65, 210, 125, 110));
        g2.drawString("VERDE", (float) (cx - half + 4), (float) (cy - 6));
    }

    private void dibujarLecturaActiva(Graphics2D g2, double cx, double cy, int lado, double pxPorUnidad) {
        double rawX = cx + resultado.x() * pxPorUnidad;
        double rawY = cy - resultado.y() * pxPorUnidad;

        // Mantener "?" visible dentro del cuadro si es un valor extremo
        double half = lado / 2.0 - 14;
        double qx = Math.max(cx - half, Math.min(cx + half, rawX));
        double qy = Math.max(cy - half, Math.min(cy + half, rawY));
        boolean recortado = (qx != rawX || qy != rawY);

        ClasificadorKNN.EstadoDecision estado = resultado.estado();

        // A. Radio máximo permitido (frontera de discriminación)
        if (estado == ClasificadorKNN.EstadoDecision.VALIDO || estado == ClasificadorKNN.EstadoDecision.MUY_ALEJADO) {
            double rMaxPx = radioMaximo * pxPorUnidad;
            Stroke dashed = new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 0, new float[]{6, 6}, 0);
            g2.setStroke(dashed);
            if (estado == ClasificadorKNN.EstadoDecision.MUY_ALEJADO) {
                g2.setColor(new Color(239, 68, 68, 175)); // Rojo punteado cuando se descarta por lejanía
            } else {
                g2.setColor(new Color(148, 163, 184, 70)); // Gris sutil cuando está dentro del rango
            }
            g2.draw(new Ellipse2D.Double(qx - rMaxPx, qy - rMaxPx, rMaxPx * 2, rMaxPx * 2));
        }

        // B. Líneas de distancia a los K vecinos + anillo crema principal (como la imagen de referencia)
        if (!resultado.kVecinos().isEmpty() && !recortado) {
            if (estado == ClasificadorKNN.EstadoDecision.VALIDO) {
                // Círculo crema encerrando exactamente los K vecinos más cercanos
                double rKPx = Math.max(22.0, resultado.radioAnilloK() * pxPorUnidad + 6.0);
                g2.setStroke(new BasicStroke(2.2f));
                g2.setColor(CREMA);
                g2.draw(new Ellipse2D.Double(qx - rKPx, qy - rKPx, rKPx * 2, rKPx * 2));
            }

            // Líneas de distancia hacia cada vecino evaluado
            g2.setFont(new Font("Monospaced", Font.PLAIN, 10));
            for (ClasificadorKNN.Vecino v : resultado.kVecinos()) {
                double vx = cx + v.muestra().x() * pxPorUnidad;
                double vy = cy - v.muestra().y() * pxPorUnidad;

                if (v.dentroDeRadio()) {
                    g2.setStroke(new BasicStroke(1.2f));
                    g2.setColor(new Color(243, 232, 178, 150));
                } else {
                    g2.setStroke(new BasicStroke(1.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0, new float[]{3, 4}, 0));
                    g2.setColor(new Color(239, 68, 68, 110));
                }
                g2.draw(new Line2D.Double(qx, qy, vx, vy));

                // Resaltar borde del vecino participante
                if (v.dentroDeRadio()) {
                    g2.setStroke(new BasicStroke(1.6f));
                    g2.setColor(Color.WHITE);
                    g2.draw(new Ellipse2D.Double(vx - 8, vy - 8, 16, 16));
                }

                // Etiqueta de distancia a mitad de la línea
                double mx = (qx + vx) / 2.0;
                double my = (qy + vy) / 2.0;
                g2.setColor(v.dentroDeRadio() ? new Color(255, 250, 220, 210) : new Color(248, 113, 113, 180));
                g2.drawString(String.format("%.1f", v.distancia()), (float) (mx + 3), (float) (my - 2));
            }
        }

        // C. Círculo central con "?" representando la lectura viva del sensor
        Color colorRelleno;
        Color colorBorde;
        Color colorSigno;

        switch (estado) {
            case VALIDO:
                colorRelleno = colorVisual(resultado.colorGanador());
                colorBorde = Color.WHITE;
                colorSigno = resultado.colorGanador().equalsIgnoreCase("Amarillo") ? Color.BLACK : Color.WHITE;
                break;
            case LIMITE_BLANCO:
                colorRelleno = new Color(245, 245, 245);
                colorBorde = new Color(250, 204, 21);
                colorSigno = Color.BLACK;
                break;
            case LIMITE_NEGRO:
                colorRelleno = new Color(30, 30, 38);
                colorBorde = new Color(110, 110, 125);
                colorSigno = new Color(190, 190, 205);
                break;
            default: // MUY_ALEJADO o SIN_DATOS
                colorRelleno = new Color(75, 75, 88);
                colorBorde = new Color(239, 68, 68);
                colorSigno = Color.WHITE;
                break;
        }

        double rQ = 13.0;
        g2.setColor(colorRelleno);
        g2.fill(new Ellipse2D.Double(qx - rQ, qy - rQ, rQ * 2, rQ * 2));
        g2.setStroke(new BasicStroke(2.2f));
        g2.setColor(colorBorde);
        g2.draw(new Ellipse2D.Double(qx - rQ, qy - rQ, rQ * 2, rQ * 2));

        g2.setColor(colorSigno);
        g2.setFont(new Font("Serif", Font.BOLD, 17));
        FontMetrics fmQ = g2.getFontMetrics();
        g2.drawString("?", (float) (qx - fmQ.stringWidth("?") / 2.0), (float) (qy + fmQ.getAscent() / 2.0 - 2));

        // Etiqueta flotante si fue descartado
        if (estado != ClasificadorKNN.EstadoDecision.VALIDO) {
            String aviso = switch (estado) {
                case LIMITE_BLANCO -> "DESCARTADO (LÍMITE BLANCO)";
                case LIMITE_NEGRO  -> "DESCARTADO (LÍMITE NEGRO / AIRE)";
                case MUY_ALEJADO   -> "DESCARTADO (MUY ALEJADO)";
                default            -> "SIN ENTRENAMIENTO";
            };
            g2.setFont(new Font("SansSerif", Font.BOLD, 11));
            g2.setColor(estado == ClasificadorKNN.EstadoDecision.LIMITE_BLANCO ? Color.WHITE : new Color(248, 113, 113));
            centrarTexto(g2, aviso, qx, qy - rQ - 8);
        }
    }

    private void dibujarLeyendaInferior(Graphics2D g2, int w, int h) {
        g2.setFont(new Font("SansSerif", Font.PLAIN, 11));
        g2.setColor(TEXTO_SUAVE);
        String leyenda = "Anillo crema: K vecinos más cercanos   |   Anillo punteado: radio máximo permitido   |   (?): lectura actual";
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(leyenda, Math.max(12, (w - fm.stringWidth(leyenda)) / 2), h - 14);
    }

    private void centrarTexto(Graphics2D g2, String texto, double x, double y) {
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(texto, (float) (x - fm.stringWidth(texto) / 2.0), (float) y);
    }

    public static Color colorVisual(String nombre) {
        if (nombre == null) return new Color(120, 120, 130);
        return switch (nombre.toLowerCase()) {
            case "rojo"     -> new Color(255, 102, 76);   // Coral/rojo brillante sobre fondo negro
            case "azul"     -> new Color(86, 196, 245);   // Celeste/azul brillante (estilo referencia)
            case "amarillo" -> new Color(255, 212, 59);   // Amarillo vivo
            case "verde"    -> new Color(64, 217, 122);   // Verde brillante
            default         -> new Color(160, 160, 175);
        };
    }
}