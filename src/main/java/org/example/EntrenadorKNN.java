package org.example;

import com.fazecast.jSerialComm.SerialPort;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class EntrenadorKNN extends JFrame {

    private static final String PUERTO_PREFERIDO = "cu.usbmodem12301";
    private static final int BAUD_RATE = 9600;
    private static final int MUESTRAS_POR_RAFAGA = 10;

    private record Categoria(int id, String nombre) {
        @Override
        public String toString() {
            return nombre;
        }
    }

    // Mantiene los mismos IDs que lee LectorColor.java
    private static final Categoria[] CATEGORIAS = {
            new Categoria(1, "Rojo"),
            new Categoria(5, "Azul"),
            new Categoria(2, "Amarillo"),
            new Categoria(4, "Verde")
    };

    private SerialPort puertoSerial;
    private volatile boolean leyendo = false;

    private volatile int ultimoR = 0;
    private volatile int ultimoG = 0;
    private volatile int ultimoB = 0;

    private volatile int rafagaPendiente = 0;
    private volatile int idRafagaActual = 1;

    private final List<Registro> muestras = new ArrayList<>();

    private JLabel lblEstado;
    private JLabel lblRGB;
    private JComboBox<Categoria> comboColor;
    private JButton btnCapturar1;
    private JButton btnCapturarRafaga;
    private JTextArea txtResumen;

    private record Registro(int r, int g, int b, int id) {}

    public EntrenadorKNN() {
        super("Entrenador KNN - 4 Colores");
        construirInterfaz();
        actualizarResumen();
        conectarArduino();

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
        setSize(470, 380);
        setLocationRelativeTo(null);

        JPanel principal = new JPanel(new BorderLayout(10, 10));
        principal.setBorder(new EmptyBorder(14, 14, 14, 14));

        // 1. Estado de conexión y lectura en vivo
        JPanel panelSuperior = new JPanel(new GridLayout(2, 1, 4, 6));
        lblEstado = new JLabel("Conectando con Arduino...", SwingConstants.CENTER);
        lblEstado.setFont(new Font("SansSerif", Font.PLAIN, 13));

        lblRGB = new JLabel("R: 0   G: 0   B: 0", SwingConstants.CENTER);
        lblRGB.setFont(new Font("Monospaced", Font.BOLD, 24));
        lblRGB.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Color.GRAY),
                new EmptyBorder(8, 8, 8, 8)
        ));

        panelSuperior.add(lblEstado);
        panelSuperior.add(lblRGB);

        // 2. Selector de color, captura y resumen
        JPanel panelCentro = new JPanel(new BorderLayout(8, 10));
        JPanel panelControles = new JPanel(new GridLayout(2, 1, 6, 8));

        JPanel filaSelector = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        filaSelector.add(new JLabel("Color de tapa:"));
        comboColor = new JComboBox<>(CATEGORIAS);
        comboColor.setFont(new Font("SansSerif", Font.BOLD, 14));
        filaSelector.add(comboColor);

        JPanel filaCaptura = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        btnCapturar1 = new JButton("Capturar 1 muestra");
        btnCapturarRafaga = new JButton("Capturar " + MUESTRAS_POR_RAFAGA + " (ráfaga)");
        btnCapturarRafaga.setFont(new Font("SansSerif", Font.BOLD, 13));

        btnCapturar1.addActionListener(e -> capturarUnaMuestra());
        btnCapturarRafaga.addActionListener(e -> iniciarRafaga());

        filaCaptura.add(btnCapturar1);
        filaCaptura.add(btnCapturarRafaga);

        panelControles.add(filaSelector);
        panelControles.add(filaCaptura);

        txtResumen = new JTextArea(6, 30);
        txtResumen.setEditable(false);
        txtResumen.setFont(new Font("Monospaced", Font.PLAIN, 13));
        txtResumen.setBorder(new EmptyBorder(6, 8, 6, 8));
        JScrollPane scrollResumen = new JScrollPane(txtResumen);
        scrollResumen.setBorder(BorderFactory.createTitledBorder("Muestras capturadas"));

        panelCentro.add(panelControles, BorderLayout.NORTH);
        panelCentro.add(scrollResumen, BorderLayout.CENTER);

        // 3. Acciones de archivo
        JPanel panelInferior = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        JButton btnDeshacer = new JButton("Deshacer última");
        JButton btnLimpiar = new JButton("Limpiar todo");
        JButton btnGuardar = new JButton("Guardar TXT...");
        btnGuardar.setFont(new Font("SansSerif", Font.BOLD, 14));

        btnDeshacer.addActionListener(e -> deshacerUltima());
        btnLimpiar.addActionListener(e -> limpiarTodo());
        btnGuardar.addActionListener(e -> guardarArchivoTxt());

        panelInferior.add(btnDeshacer);
        panelInferior.add(btnLimpiar);
        panelInferior.add(btnGuardar);

        principal.add(panelSuperior, BorderLayout.NORTH);
        principal.add(panelCentro, BorderLayout.CENTER);
        principal.add(panelInferior, BorderLayout.SOUTH);

        add(principal);
    }

    // --- CONEXIÓN SERIAL (SOLO LECTURA) ---

    private void conectarArduino() {
        puertoSerial = buscarPuertoArduino();
        if (puertoSerial == null) {
            lblEstado.setText("Arduino no detectado");
            lblEstado.setForeground(Color.RED);
            return;
        }

        puertoSerial.setBaudRate(BAUD_RATE);
        puertoSerial.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 0, 0);

        if (puertoSerial.openPort()) {
            leyendo = true;
            lblEstado.setText("Conectado a " + puertoSerial.getSystemPortName() + " (modo entrenamiento)");
            lblEstado.setForeground(new Color(0, 130, 0));

            Thread hilo = new Thread(this::bucleLectura, "HiloEntrenadorKNN");
            hilo.setDaemon(true);
            hilo.start();
        } else {
            lblEstado.setText("Error al abrir " + puertoSerial.getSystemPortName());
            lblEstado.setForeground(Color.RED);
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
            String nombre = p.getSystemPortName().toLowerCase();
            if (nombre.contains("usbmodem") || nombre.contains("usbserial") || nombre.contains("com")) {
                return p;
            }
        }
        return puertos.length > 0 ? puertos[0] : null;
    }

    private void bucleLectura() {
        try (BufferedReader lector = new BufferedReader(
                new InputStreamReader(puertoSerial.getInputStream()))) {

            String linea;
            while (leyendo && (linea = lector.readLine()) != null) {
                String[] partes = linea.trim().split(",");
                if (partes.length != 3) continue;

                try {
                    int r = Integer.parseInt(partes[0].trim());
                    int g = Integer.parseInt(partes[1].trim());
                    int b = Integer.parseInt(partes[2].trim());

                    ultimoR = r;
                    ultimoG = g;
                    ultimoB = b;

                    if (rafagaPendiente > 0 && r > 0 && g > 0 && b > 0) {
                        synchronized (muestras) {
                            muestras.add(new Registro(r, g, b, idRafagaActual));
                        }
                        rafagaPendiente--;
                        boolean termino = (rafagaPendiente == 0);

                        SwingUtilities.invokeLater(() -> {
                            actualizarResumen();
                            if (termino) {
                                btnCapturar1.setEnabled(true);
                                btnCapturarRafaga.setEnabled(true);
                                btnCapturarRafaga.setText("Capturar " + MUESTRAS_POR_RAFAGA + " (ráfaga)");
                            }
                        });
                    }

                    SwingUtilities.invokeLater(() ->
                            lblRGB.setText(String.format("R: %d   G: %d   B: %d", r, g, b))
                    );

                } catch (NumberFormatException ignored) {
                }
            }
        } catch (Exception e) {
            if (leyendo) {
                SwingUtilities.invokeLater(() -> {
                    lblEstado.setText("Conexión perdida con Arduino");
                    lblEstado.setForeground(Color.RED);
                });
            }
        }
    }

    // --- CAPTURA Y GESTIÓN DE MUESTRAS ---

    private int obtenerIdSeleccionado() {
        Categoria seleccionada = (Categoria) comboColor.getSelectedItem();
        return (seleccionada != null) ? seleccionada.id() : 1;
    }

    private void capturarUnaMuestra() {
        if (ultimoR <= 0 || ultimoG <= 0 || ultimoB <= 0) {
            JOptionPane.showMessageDialog(this, "Aún no hay una lectura válida del sensor.");
            return;
        }
        synchronized (muestras) {
            muestras.add(new Registro(ultimoR, ultimoG, ultimoB, obtenerIdSeleccionado()));
        }
        actualizarResumen();
    }

    private void iniciarRafaga() {
        if (!leyendo) {
            JOptionPane.showMessageDialog(this, "Conecta el Arduino primero.");
            return;
        }
        idRafagaActual = obtenerIdSeleccionado();
        rafagaPendiente = MUESTRAS_POR_RAFAGA;
        btnCapturar1.setEnabled(false);
        btnCapturarRafaga.setEnabled(false);
        btnCapturarRafaga.setText("Capturando...");
    }

    private void deshacerUltima() {
        synchronized (muestras) {
            if (!muestras.isEmpty()) {
                muestras.remove(muestras.size() - 1);
            }
        }
        actualizarResumen();
    }

    private void limpiarTodo() {
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "¿Borrar todas las muestras capturadas en esta sesión?",
                "Confirmar",
                JOptionPane.YES_NO_OPTION
        );
        if (confirm == JOptionPane.YES_OPTION) {
            synchronized (muestras) {
                muestras.clear();
            }
            actualizarResumen();
        }
    }

    private void actualizarResumen() {
        Map<Integer, Integer> conteo = new LinkedHashMap<>();
        for (Categoria cat : CATEGORIAS) {
            conteo.put(cat.id(), 0);
        }

        int total;
        synchronized (muestras) {
            total = muestras.size();
            for (Registro reg : muestras) {
                conteo.put(reg.id(), conteo.getOrDefault(reg.id(), 0) + 1);
            }
        }

        StringBuilder sb = new StringBuilder();
        for (Categoria cat : CATEGORIAS) {
            sb.append(String.format("%-10s : %d muestras%n", cat.nombre(), conteo.get(cat.id())));
        }
        sb.append("---------------------------\n");
        sb.append("TOTAL      : ").append(total).append(" muestras");
        txtResumen.setText(sb.toString());
    }

    // --- EXPORTAR NUEVO ARCHIVO TXT ---

    private void guardarArchivoTxt() {
        if (muestras.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No hay muestras para guardar.");
            return;
        }

        JFileChooser chooser = new JFileChooser(new File("."));
        chooser.setDialogTitle("Guardar archivo de entrenamiento KNN");
        chooser.setSelectedFile(new File("datos_tapitas_nuevo.txt"));
        chooser.setFileFilter(new FileNameExtensionFilter("Archivos de texto (*.txt)", "txt"));

        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }

        File archivo = chooser.getSelectedFile();
        if (!archivo.getName().toLowerCase().endsWith(".txt")) {
            archivo = new File(archivo.getAbsolutePath() + ".txt");
        }

        try (PrintWriter pw = new PrintWriter(new FileWriter(archivo))) {
            pw.println("R,G,B,ID");
            synchronized (muestras) {
                for (Registro reg : muestras) {
                    pw.println(reg.r() + "," + reg.g() + "," + reg.b() + "," + reg.id());
                }
            }
            JOptionPane.showMessageDialog(this,
                    "Archivo guardado correctamente:\n" + archivo.getName() +
                            "\nTotal: " + muestras.size() + " muestras.");
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Error al guardar: " + e.getMessage());
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new EntrenadorKNN().setVisible(true));
    }
}