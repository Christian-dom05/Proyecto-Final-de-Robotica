package org.example;

import com.fazecast.jSerialComm.SerialPort;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.*;
import java.util.*;
import java.util.List;

public class LectorColor extends JFrame {

    private static final String PUERTO_PREFERIDO = "cu.usbmodem12301";
    private static final int BAUD_RATE = 9600;
    private static final String ARCHIVO_POR_DEFECTO = "datos_tapitas_nuevo.txt";

    private static final Color BG_PANEL = new Color(18, 18, 24);
    private static final Color BG_CARD = new Color(28, 28, 36);
    private static final Color FG_TEXTO = new Color(235, 235, 242);
    private static final Color FG_SUAVE = new Color(155, 155, 170);

    private final ClasificadorKNN knn = new ClasificadorKNN();
    private final PanelKNN panelKNN = new PanelKNN();

    private SerialPort puertoSerial;
    private ControladorClasificador controlador;
    private volatile boolean leyendo = false;

    // Última lectura para refrescar el dibujo cuando mueves los sliders
    private volatile int ultimoR = 0, ultimoG = 0, ultimoB = 0;
    private volatile boolean hayLectura = false;

    // Componentes del panel lateral
    private JLabel lblConexion;
    private JLabel lblArchivo;
    private JLabel lblRGB;
    private JLabel lblBrillo;
    private JProgressBar barraBrillo;
    private JPanel tarjetaDecision;
    private JLabel lblDecision;
    private JLabel lblVotos;
    private JLabel lblValBlanco;
    private JLabel lblValNegro;
    private JLabel lblValRadio;

    public LectorColor() {
        super("Clasificador de Tapitas — KNN Visual en Tiempo Real");
        construirInterfaz();

        File archivoInicial = new File(ARCHIVO_POR_DEFECTO);
        if (archivoInicial.exists()) {
            cargarArchivo(archivoInicial, false);
        }

        conectarArduinoAutomatico();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                leyendo = false;
                if (puertoSerial != null && puertoSerial.isOpen()) {
                    puertoSerial.closePort();
                }
            }
        });
    }

    private void construirInterfaz() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(980, 640);
        setMinimumSize(new Dimension(860, 560));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        add(panelKNN, BorderLayout.CENTER);

        // Panel lateral oscuro de estado, decisión y límites
        JPanel lateral = new JPanel();
        lateral.setBackground(BG_PANEL);
        lateral.setPreferredSize(new Dimension(295, 640));
        lateral.setLayout(new BoxLayout(lateral, BoxLayout.Y_AXIS));
        lateral.setBorder(new EmptyBorder(16, 16, 16, 16));

        // 1. Botón de archivo y estado serial
        JButton btnCargar = new JButton("Cargar archivo TXT");
        btnCargar.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnCargar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        btnCargar.setFont(new Font("SansSerif", Font.BOLD, 13));
        btnCargar.addActionListener(e -> seleccionarYCargarArchivo());

        lblConexion = crearEtiqueta("Conectando Arduino...", 12, FG_SUAVE);
        lblArchivo = crearEtiqueta("Sin archivo cargado", 12, FG_SUAVE);

        // 2. Tarjeta de decisión
        tarjetaDecision = new JPanel(new BorderLayout(4, 4));
        tarjetaDecision.setBackground(BG_CARD);
        tarjetaDecision.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(55, 55, 70)),
                new EmptyBorder(12, 10, 12, 10)
        ));
        tarjetaDecision.setAlignmentX(Component.LEFT_ALIGNMENT);
        tarjetaDecision.setMaximumSize(new Dimension(Integer.MAX_VALUE, 96));

        lblDecision = new JLabel("ESPERANDO...", SwingConstants.CENTER);
        lblDecision.setFont(new Font("SansSerif", Font.BOLD, 20));
        lblDecision.setForeground(FG_TEXTO);

        lblVotos = new JLabel("Votos K=5: —", SwingConstants.CENTER);
        lblVotos.setFont(new Font("Monospaced", Font.PLAIN, 12));
        lblVotos.setForeground(FG_SUAVE);

        tarjetaDecision.add(lblDecision, BorderLayout.CENTER);
        tarjetaDecision.add(lblVotos, BorderLayout.SOUTH);

        // 3. Lectura cruda RGB y barra de brillo (Blanco <-> Negro)
        lblRGB = crearEtiqueta("R: 0   G: 0   B: 0", 16, FG_TEXTO);
        lblRGB.setFont(new Font("Monospaced", Font.BOLD, 16));

        lblBrillo = crearEtiqueta("Pulso promedio (P): 0", 12, FG_SUAVE);

        barraBrillo = new JProgressBar(0, 320);
        barraBrillo.setStringPainted(true);
        barraBrillo.setString("Blanco ←  0  → Negro");
        barraBrillo.setAlignmentX(Component.LEFT_ALIGNMENT);
        barraBrillo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));

        // 4. Controles de límites (Blanco, Negro y Radio máximo de discriminación)
        JLabel lblTituloLimites = crearEtiqueta("LÍMITES Y SEPARACIÓNES`", 11, new Color(243, 232, 178));
        lblTituloLimites.setFont(new Font("SansSerif", Font.BOLD, 11));

        lblValBlanco = crearEtiqueta("Límite Blanco (mín P): 55", 12, FG_TEXTO);
        JSlider sliderBlanco = crearSlider(10, 120, (int) knn.getLimiteBlanco());
        sliderBlanco.addChangeListener(e -> {
            knn.setLimiteBlanco(sliderBlanco.getValue());
            lblValBlanco.setText("Límite Blanco (mín P): " + sliderBlanco.getValue());
            recalcularVista();
        });

        lblValNegro = crearEtiqueta("Límite Negro (máx P): 220", 12, FG_TEXTO);
        JSlider sliderNegro = crearSlider(100, 350, (int) knn.getLimiteNegro());
        sliderNegro.addChangeListener(e -> {
            knn.setLimiteNegro(sliderNegro.getValue());
            lblValNegro.setText("Límite Negro (máx P): " + sliderNegro.getValue());
            recalcularVista();
        });

        lblValRadio = crearEtiqueta("Radio máx. KNN: 12.0", 12, FG_TEXTO);
        JSlider sliderRadio = crearSlider(3, 35, (int) knn.getRadioMaximo());
        sliderRadio.addChangeListener(e -> {
            knn.setRadioMaximo(sliderRadio.getValue());
            lblValRadio.setText(String.format("Radio máx. KNN: %.1f", knn.getRadioMaximo()));
            recalcularVista();
        });

        lateral.add(btnCargar);
        lateral.add(Box.createVerticalStrut(8));
        lateral.add(lblConexion);
        lateral.add(Box.createVerticalStrut(3));
        lateral.add(lblArchivo);
        lateral.add(Box.createVerticalStrut(16));
        lateral.add(tarjetaDecision);
        lateral.add(Box.createVerticalStrut(16));
        lateral.add(lblRGB);
        lateral.add(Box.createVerticalStrut(6));
        lateral.add(lblBrillo);
        lateral.add(Box.createVerticalStrut(4));
        lateral.add(barraBrillo);
        lateral.add(Box.createVerticalStrut(22));
        lateral.add(lblTituloLimites);
        lateral.add(Box.createVerticalStrut(10));
        lateral.add(lblValBlanco);
        lateral.add(sliderBlanco);
        lateral.add(Box.createVerticalStrut(8));
        lateral.add(lblValNegro);
        lateral.add(sliderNegro);
        lateral.add(Box.createVerticalStrut(8));
        lateral.add(lblValRadio);
        lateral.add(sliderRadio);
        lateral.add(Box.createVerticalGlue());

        add(lateral, BorderLayout.EAST);
    }

    private JLabel crearEtiqueta(String texto, int tamano, Color color) {
        JLabel l = new JLabel(texto);
        l.setFont(new Font("SansSerif", Font.PLAIN, tamano));
        l.setForeground(color);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private JSlider crearSlider(int min, int max, int val) {
        JSlider s = new JSlider(min, max, val);
        s.setBackground(BG_PANEL);
        s.setAlignmentX(Component.LEFT_ALIGNMENT);
        s.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
        return s;
    }

    // --- CONEXIÓN SERIAL AUTOMÁTICA ---

    private void conectarArduinoAutomatico() {
        puertoSerial = buscarPuertoArduino();
        if (puertoSerial == null) {
            SwingUtilities.invokeLater(() -> {
                lblConexion.setText("Arduino no detectado");
                lblConexion.setForeground(new Color(248, 113, 113));
            });
            return;
        }

        puertoSerial.setBaudRate(BAUD_RATE);
        puertoSerial.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 0, 0);

        if (puertoSerial.openPort()) {
            controlador = new ControladorClasificador(puertoSerial.getOutputStream());
            leyendo = true;

            String nombre = puertoSerial.getSystemPortName();
            SwingUtilities.invokeLater(() -> {
                lblConexion.setText("Arduino conectado: " + nombre);
                lblConexion.setForeground(new Color(74, 222, 128));
            });

            Thread hilo = new Thread(this::bucleLecturaSerial, "HiloSerialArduino");
            hilo.setDaemon(true);
            hilo.start();
        } else {
            SwingUtilities.invokeLater(() -> {
                lblConexion.setText("Error al abrir puerto");
                lblConexion.setForeground(new Color(248, 113, 113));
            });
        }
    }

    private SerialPort buscarPuertoArduino() {
        SerialPort[] puertos = SerialPort.getCommPorts();
        for (SerialPort p : puertos) {
            if (p.getSystemPortName().equals(PUERTO_PREFERIDO)) {
                return p;
            }
        }
        for (SerialPort p : puertos) {
            String n = p.getSystemPortName().toLowerCase();
            if (n.contains("usbmodem") || n.contains("usbserial") || n.contains("com")) {
                return p;
            }
        }
        return puertos.length > 0 ? puertos[0] : null;
    }

    private void bucleLecturaSerial() {
        try (BufferedReader lector = new BufferedReader(
                new InputStreamReader(puertoSerial.getInputStream()))) {

            String linea;
            while (leyendo && (linea = lector.readLine()) != null) {
                linea = linea.trim();
                if (linea.isEmpty()) continue;

                if (linea.equals("LISTO")) {
                    if (controlador != null) {
                        controlador.notificarListo();
                    }
                    continue;
                }

                String[] partes = linea.split(",");
                if (partes.length != 3) continue;

                try {
                    int r = Integer.parseInt(partes[0].trim());
                    int g = Integer.parseInt(partes[1].trim());
                    int b = Integer.parseInt(partes[2].trim());

                    ultimoR = r;
                    ultimoG = g;
                    ultimoB = b;
                    hayLectura = true;

                    ClasificadorKNN.ResultadoKNN res = knn.clasificar(r, g, b);

                    // Solo envía color al circuito si pasó límites Blanco/Negro y radio máximo
                    if (controlador != null) {
                        String colorValido = (res.estado() == ClasificadorKNN.EstadoDecision.VALIDO)
                                ? res.colorGanador()
                                : null;
                        controlador.procesarColor(colorValido);
                    }

                    List<ClasificadorKNN.Muestra> snapshot = knn.getDatasetSnapshot();
                    SwingUtilities.invokeLater(() -> actualizarInterfaz(snapshot, res));

                } catch (NumberFormatException ignored) {
                }
            }
        } catch (Exception e) {
            if (leyendo) {
                SwingUtilities.invokeLater(() -> {
                    lblConexion.setText("Conexión perdida");
                    lblConexion.setForeground(new Color(248, 113, 113));
                });
            }
        }
    }

    private void recalcularVista() {
        List<ClasificadorKNN.Muestra> snapshot = knn.getDatasetSnapshot();
        if (hayLectura) {
            ClasificadorKNN.ResultadoKNN res = knn.clasificar(ultimoR, ultimoG, ultimoB);
            actualizarInterfaz(snapshot, res);
        } else {
            panelKNN.actualizarEscena(snapshot, null, knn.getKVecinos(), knn.getRadioMaximo());
        }
    }

    private void actualizarInterfaz(List<ClasificadorKNN.Muestra> snapshot, ClasificadorKNN.ResultadoKNN res) {
        panelKNN.actualizarEscena(snapshot, res, knn.getKVecinos(), knn.getRadioMaximo());

        lblRGB.setText(String.format("R: %-3d  G: %-3d  B: %-3d", res.r(), res.g(), res.b()));
        int pInt = (int) Math.round(res.promedioPulso());
        lblBrillo.setText(String.format("Pulso promedio (P): %d", pInt));
        barraBrillo.setValue(Math.min(320, Math.max(0, pInt)));
        barraBrillo.setString("Blanco ←  " + pInt + "  → Negro");

        switch (res.estado()) {
            case VALIDO -> {
                Color c = PanelKNN.colorVisual(res.colorGanador());
                tarjetaDecision.setBackground(c);
                lblDecision.setText(res.colorGanador().toUpperCase());
                Color texto = res.colorGanador().equalsIgnoreCase("Amarillo") ? Color.BLACK : Color.WHITE;
                lblDecision.setForeground(texto);
                lblVotos.setForeground(texto);
                lblVotos.setText(formatearVotos(res.conteoVotos()));
            }
            case LIMITE_BLANCO -> {
                tarjetaDecision.setBackground(BG_CARD);
                lblDecision.setText("IGNORADO: BLANCO");
                lblDecision.setForeground(Color.WHITE);
                lblVotos.setForeground(FG_SUAVE);
                lblVotos.setText("P <= " + (int) knn.getLimiteBlanco() + " (demasiado claro)");
            }
            case LIMITE_NEGRO -> {
                tarjetaDecision.setBackground(BG_CARD);
                lblDecision.setText("IGNORADO: NEGRO");
                lblDecision.setForeground(FG_SUAVE);
                lblVotos.setForeground(FG_SUAVE);
                lblVotos.setText("P >= " + (int) knn.getLimiteNegro() + " (aire / oscuro)");
            }
            case MUY_ALEJADO -> {
                tarjetaDecision.setBackground(new Color(65, 24, 28));
                lblDecision.setText("MUY ALEJADO");
                lblDecision.setForeground(new Color(252, 165, 165));
                lblVotos.setForeground(new Color(252, 165, 165));
                double dMin = res.kVecinos().isEmpty() ? 0.0 : res.kVecinos().get(0).distancia();
                lblVotos.setText(String.format("Vecino más cercano: %.1f > %.1f", dMin, knn.getRadioMaximo()));
            }
            case SIN_DATOS -> {
                tarjetaDecision.setBackground(BG_CARD);
                lblDecision.setText("SIN DATOS");
                lblDecision.setForeground(FG_SUAVE);
                lblVotos.setForeground(FG_SUAVE);
                lblVotos.setText("Carga un TXT entrenado");
            }
        }
    }

    private String formatearVotos(Map<String, Integer> votos) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : votos.entrySet()) {
            if (!sb.isEmpty()) sb.append(" | ");
            sb.append(e.getKey()).append(": ").append(e.getValue());
        }
        return sb.toString();
    }

    // --- CARGA DE ARCHIVO TXT ---

    private void seleccionarYCargarArchivo() {
        JFileChooser chooser = new JFileChooser(new File("."));
        chooser.setFileFilter(new FileNameExtensionFilter("Archivos de texto (*.txt)", "txt"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            cargarArchivo(chooser.getSelectedFile(), true);
        }
    }

    private void cargarArchivo(File archivo, boolean mostrarAviso) {
        List<ClasificadorKNN.Muestra> cargadas = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(archivo))) {
            String linea;
            while ((linea = br.readLine()) != null) {
                linea = linea.trim();
                if (linea.isEmpty() || linea.toUpperCase().startsWith("R,G,B")) continue;

                String[] p = linea.split(",");
                if (p.length != 4) continue;

                try {
                    int r = Integer.parseInt(p[0].trim());
                    int g = Integer.parseInt(p[1].trim());
                    int b = Integer.parseInt(p[2].trim());
                    String color = traducirColorValido(p[3].trim());
                    if (color != null) {
                        cargadas.add(ClasificadorKNN.crearMuestra(r, g, b, color));
                    }
                } catch (NumberFormatException ignored) {
                }
            }

            knn.setDataset(cargadas);
            SwingUtilities.invokeLater(() -> {
                lblArchivo.setText(archivo.getName() + " (" + cargadas.size() + " muestras)");
                recalcularVista();
                if (mostrarAviso) {
                    JOptionPane.showMessageDialog(this,
                            "Se cargaron " + cargadas.size() + " muestras de " + archivo.getName());
                }
            });
        } catch (IOException e) {
            if (mostrarAviso) {
                JOptionPane.showMessageDialog(this, "Error al leer archivo: " + e.getMessage());
            }
        }
    }

    // Solo acepta los 4 colores de las tapas (Blanco y Negro se filtran con los límites)
    private String traducirColorValido(String valor) {
        return switch (valor.trim().toLowerCase()) {
            case "1", "rojo"     -> "Rojo";
            case "2", "amarillo" -> "Amarillo";
            case "4", "verde"    -> "Verde";
            case "5", "azul"     -> "Azul";
            default              -> null;
        };
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new LectorColor().setVisible(true));
    }
}