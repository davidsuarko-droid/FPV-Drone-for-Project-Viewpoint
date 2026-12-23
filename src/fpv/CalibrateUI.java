/*
 * FPV Drone for Project Viewpoint
 * Copyright (C) 2026 ViewpointFPVDrone authors
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version. It is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).
 */

package fpv;

import java.awt.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import javax.swing.*;

/**
 * Окно настройки аппаратуры, как в симуляторах: слева список функций с выбором оси или кнопки и
 * галочкой инверсии, справа стики и сырой ввод со всех осей и кнопок.
 *
 * Запускается вне игры и пишет Zomboid/fpv-radio.cfg. Читает каналы через тот же GLFW, что и сам
 * мод, поэтому номера осей совпадают с тем, что увидит дрон. Игру перезапускать не нужно: в её
 * настройках (Delete → Addons → FPV Drone → Transmitter) есть кнопка перечитать файл.
 *
 * Всё держится на одном таймере в потоке интерфейса: там же опрашивается GLFW, так что никакой
 * многопоточности и гонок тут нет.
 */
public final class CalibrateUI {
    private static final String[] NAMES = {
        "Газ", "Крен", "Тангаж", "Рыскание", "Арм / Дизарм", "Режим (акро)", "Очки (вкл / выкл дрон)"
    };
    private static final int THROTTLE = 0, ROLL = 1, PITCH = 2, YAW = 3, ARM = 4, MODE = 5, GOGGLES = 6;

    private final Radio radio = new Radio();
    private final JComboBox<String>[] pick = new JComboBox[NAMES.length];
    private final JCheckBox[] invert = new JCheckBox[NAMES.length];
    private final Bar[] value = new Bar[NAMES.length];
    private final JLabel device = new JLabel("ищу аппаратуру...");
    private final JLabel note = new JLabel(" ");
    private Bar[] rawAxis = new Bar[0];
    private JPanel rawAxisBox, rawButtonBox;
    private JLabel[] rawButton = new JLabel[0];
    private final Sticks sticks = new Sticks();
    private long sweepUntil;
    private boolean filling;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new CalibrateUI().start(args));
    }

    private void start(String[] args) {
        if (!glfwInit()) {
            JOptionPane.showMessageDialog(null,
                    "Не удалось запустить GLFW.\nЗапускай через calibrate.ps1 - нужна Java игры.",
                    "FPV-дрон", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (args.length > 0) {
            try { radio.forceJid = Integer.parseInt(args[0].trim()); } catch (NumberFormatException ignored) { }
        }
        load();

        JFrame frame = new JFrame("FPV-дрон - настройка аппаратуры");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setLayout(new BorderLayout(8, 8));
        frame.add(header(), BorderLayout.NORTH);
        frame.add(functions(), BorderLayout.WEST);
        frame.add(right(), BorderLayout.CENTER);
        frame.add(footer(), BorderLayout.SOUTH);
        frame.setSize(1040, 640);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);

        new Timer(20, e -> tick()).start();
    }

    // ---------------------------------------------------------------- вид

    private JComponent header() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 8));
        JLabel title = new JLabel("Аппаратура управления:");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
        p.add(title);
        device.setFont(device.getFont().deriveFont(15f));
        p.add(device);
        return p;
    }

    private JComponent functions() {
        JPanel grid = new JPanel(new GridBagLayout());
        grid.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 3, 3, 3);
        c.anchor = GridBagConstraints.WEST;

        for (int i = 0; i < NAMES.length; i++) {
            final int row = i;
            c.gridy = i;

            c.gridx = 0; c.weightx = 0;
            JLabel name = new JLabel(NAMES[i]);
            name.setPreferredSize(new Dimension(170, 24));
            grid.add(name, c);

            c.gridx = 1;
            pick[i] = new JComboBox<>();
            pick[i].setPreferredSize(new Dimension(140, 24));
            pick[i].addActionListener(e -> { if (!filling) apply(row); });
            grid.add(pick[i], c);

            c.gridx = 2;
            invert[i] = new JCheckBox("Инвертировать");
            invert[i].addActionListener(e -> { if (!filling) apply(row); });
            grid.add(invert[i], c);

            c.gridx = 3; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
            value[i] = new Bar(true);
            value[i].setPreferredSize(new Dimension(170, 18));
            grid.add(value[i], c);
            c.fill = GridBagConstraints.NONE;
        }
        return grid;
    }

    private JComponent right() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 10));

        JPanel top = new JPanel(new BorderLayout());
        top.add(label("Стики (режим 2)"), BorderLayout.NORTH);
        sticks.setPreferredSize(new Dimension(360, 190));
        top.add(sticks, BorderLayout.CENTER);
        p.add(top, BorderLayout.NORTH);

        JPanel raw = new JPanel(new GridLayout(1, 2, 10, 0));
        rawAxisBox = new JPanel();
        rawAxisBox.setLayout(new BoxLayout(rawAxisBox, BoxLayout.Y_AXIS));
        rawButtonBox = new JPanel(new GridLayout(0, 5, 4, 4));
        raw.add(titled("Оси (как есть)", new JScrollPane(rawAxisBox)));
        raw.add(titled("Кнопки", new JScrollPane(rawButtonBox)));
        p.add(raw, BorderLayout.CENTER);
        return p;
    }

    private JComponent footer() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        JButton sweep = new JButton("Калибровка краёв (10 с)");
        sweep.addActionListener(e -> {
            for (int i = 0; i < Radio.CHANNELS; i++) {
                radio.min[i] = radio.raw[i]; radio.max[i] = radio.raw[i]; radio.mid[i] = radio.raw[i];
            }
            sweepUntil = System.currentTimeMillis() + 10000;
        });
        JButton centre = new JButton("Запомнить центр");
        centre.addActionListener(e -> {
            System.arraycopy(radio.raw, 0, radio.mid, 0, Radio.CHANNELS);
            radio.mid[radio.chThrottle] = (radio.min[radio.chThrottle] + radio.max[radio.chThrottle]) * 0.5f;
            note.setText("центр запомнен");
        });
        JButton save = new JButton("Сохранить");
        save.addActionListener(e -> save());
        JButton reload = new JButton("Загрузить из файла");
        reload.addActionListener(e -> { load(); fill(); note.setText("загружено из файла"); });
        p.add(sweep); p.add(centre); p.add(save); p.add(reload);
        p.add(Box.createHorizontalStrut(14));
        p.add(note);
        return p;
    }

    private static JComponent titled(String text, JComponent inner) {
        JPanel p = new JPanel(new BorderLayout());
        p.add(label(text), BorderLayout.NORTH);
        p.add(inner, BorderLayout.CENTER);
        return p;
    }

    private static JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(Font.BOLD));
        l.setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2));
        return l;
    }

    // ---------------------------------------------------------------- работа

    private void tick() {
        radio.poll();
        device.setText(radio.connected()
                ? radio.name + "   -   осей: " + radio.count + ", кнопок: " + radio.buttonCount
                : "аппаратура не найдена - включи на ней режим USB Joystick");
        if (rawAxis.length != radio.count || rawButton.length != radio.buttonCount) rebuildRaw();
        if (pick[0].getItemCount() != 1 + radio.count + radio.buttonCount) { fillChoices(); fill(); }

        if (sweepUntil > 0) {
            for (int i = 0; i < radio.count; i++) {
                if (radio.raw[i] < radio.min[i]) radio.min[i] = radio.raw[i];
                if (radio.raw[i] > radio.max[i]) radio.max[i] = radio.raw[i];
            }
            long left = (sweepUntil - System.currentTimeMillis() + 999) / 1000;
            note.setText(left > 0 ? "крути все стики и щёлкай тумблерами... " + left + " с"
                    : "края записаны - теперь нажми «Запомнить центр»");
            if (left <= 0) sweepUntil = 0;
        }

        for (int i = 0; i < radio.count; i++) rawAxis[i].set((radio.raw[i] + 1) / 2);
        for (int i = 0; i < radio.buttonCount; i++) {
            rawButton[i].setOpaque(radio.buttons[i]);
            rawButton[i].setBackground(new Color(90, 200, 110));
            rawButton[i].repaint();
        }

        value[THROTTLE].set(radio.throttle());
        value[ROLL].set((radio.axis(radio.chRoll) + 1) / 2);
        value[PITCH].set((radio.axis(radio.chPitch) + 1) / 2);
        value[YAW].set((radio.axis(radio.chYaw) + 1) / 2);
        value[ARM].set(switchLevel(radio.armButton, radio.chArm));
        value[MODE].set(switchLevel(radio.modeButton, radio.chMode));
        value[GOGGLES].set(switchLevel(radio.toggleButton, radio.chToggle));

        sticks.set(radio.throttle(), radio.axis(radio.chYaw), radio.axis(radio.chRoll), radio.axis(radio.chPitch));
        sticks.repaint();
    }

    private double switchLevel(int button, int channel) {
        if (button > 0) return radio.button(button) ? 1 : 0;
        if (channel < 0 || channel >= radio.count) return 0;
        return (radio.axis(channel) + 1) / 2;
    }

    private void rebuildRaw() {
        rawAxis = new Bar[radio.count];
        rawAxisBox.removeAll();
        for (int i = 0; i < radio.count; i++) {
            JPanel row = new JPanel(new BorderLayout(6, 0));
            JLabel l = new JLabel("Ось " + (i + 1));
            l.setPreferredSize(new Dimension(54, 18));
            rawAxis[i] = new Bar(true);
            rawAxis[i].setPreferredSize(new Dimension(150, 18));
            row.add(l, BorderLayout.WEST);
            row.add(rawAxis[i], BorderLayout.CENTER);
            rawAxisBox.add(row);
        }
        rawButton = new JLabel[radio.buttonCount];
        rawButtonBox.removeAll();
        for (int i = 0; i < radio.buttonCount; i++) {
            rawButton[i] = new JLabel(String.valueOf(i + 1), SwingConstants.CENTER);
            rawButton[i].setBorder(BorderFactory.createLineBorder(Color.GRAY));
            rawButton[i].setPreferredSize(new Dimension(32, 22));
            rawButtonBox.add(rawButton[i]);
        }
        rawAxisBox.revalidate();
        rawButtonBox.revalidate();
    }

    private void fillChoices() {
        filling = true;
        for (JComboBox<String> box : pick) {
            box.removeAllItems();
            box.addItem("нет");
            for (int i = 0; i < radio.count; i++) box.addItem("Ось " + (i + 1));
            for (int i = 0; i < radio.buttonCount; i++) box.addItem("Кнопка " + (i + 1));
        }
        filling = false;
    }

    /** Поставить в выпадающие списки то, что сейчас в настройках. */
    private void fill() {
        filling = true;
        setPick(THROTTLE, radio.chThrottle, 0);
        setPick(ROLL, radio.chRoll, 0);
        setPick(PITCH, radio.chPitch, 0);
        setPick(YAW, radio.chYaw, 0);
        setPick(ARM, radio.chArm, radio.armButton);
        setPick(MODE, radio.chMode, radio.modeButton);
        setPick(GOGGLES, radio.chToggle, radio.toggleButton);
        invert[THROTTLE].setSelected(radio.invert[clamp(radio.chThrottle)]);
        invert[ROLL].setSelected(radio.invert[clamp(radio.chRoll)]);
        invert[PITCH].setSelected(radio.invert[clamp(radio.chPitch)]);
        invert[YAW].setSelected(radio.invert[clamp(radio.chYaw)]);
        invert[ARM].setSelected(radio.chArm >= 0 && radio.invert[clamp(radio.chArm)]);
        invert[MODE].setSelected(radio.chMode >= 0 && radio.invert[clamp(radio.chMode)]);
        invert[GOGGLES].setSelected(radio.chToggle >= 0 && radio.invert[clamp(radio.chToggle)]);
        filling = false;
    }

    private static int clamp(int ch) { return ch < 0 || ch >= Radio.CHANNELS ? 0 : ch; }

    private void setPick(int row, int channel, int button) {
        int index = 0;
        if (button > 0 && button <= radio.buttonCount) index = 1 + radio.count + button - 1;
        else if (channel >= 0 && channel < radio.count) index = 1 + channel;
        if (index < pick[row].getItemCount()) pick[row].setSelectedIndex(index);
    }

    /** Взять то, что выбрано в строке, и положить в настройки. */
    private void apply(int row) {
        int index = pick[row].getSelectedIndex();
        int channel = -1, button = 0;
        if (index >= 1 && index <= radio.count) channel = index - 1;
        else if (index > radio.count) button = index - radio.count;

        boolean inv = invert[row].isSelected();
        if (channel >= 0) radio.invert[channel] = inv;

        switch (row) {
            case THROTTLE: if (channel >= 0) radio.chThrottle = channel; break;
            case ROLL: if (channel >= 0) radio.chRoll = channel; break;
            case PITCH: if (channel >= 0) radio.chPitch = channel; break;
            case YAW: if (channel >= 0) radio.chYaw = channel; break;
            case ARM: radio.chArm = channel; radio.armButton = button; break;
            case MODE: radio.chMode = channel; radio.modeButton = button; break;
            case GOGGLES: radio.chToggle = channel; radio.toggleButton = button; break;
            default: break;
        }
        note.setText("изменено - не забудь «Сохранить»");
    }

    // ---------------------------------------------------------------- файл

    private static Path file() {
        String env = System.getenv("ZOMBOID_FOLDER");
        Path dir = env != null && !env.isEmpty() ? Paths.get(env)
                : Paths.get(System.getProperty("user.home"), "Zomboid");
        return dir.resolve("fpv-radio.cfg");
    }

    private void load() {
        try {
            File f = file().toFile();
            if (!f.exists()) return;
            radio.load(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (Exception e) {
            note.setText("не удалось прочитать файл: " + e);
        }
    }

    private void save() {
        try {
            Path p = file();
            Files.createDirectories(p.getParent());
            Files.write(p, radio.save().getBytes(StandardCharsets.UTF_8));
            note.setText("сохранено: " + p + "   (в игре: Delete → Addons → FPV Drone → Re-read)");
        } catch (Exception e) {
            note.setText("не удалось сохранить: " + e);
        }
    }

    private static boolean glfwInit() {
        try {
            Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW");
            return Boolean.TRUE.equals(glfw.getMethod("glfwInit").invoke(null));
        } catch (Throwable t) {
            return false;
        }
    }

    // ---------------------------------------------------------------- рисование

    /** Полоска 0..1 с отметкой центра. */
    private static final class Bar extends JComponent {
        private final boolean centred;
        private double v;
        Bar(boolean centred) { this.centred = centred; }
        void set(double value) { v = Math.max(0, Math.min(1, value)); repaint(); }
        @Override protected void paintComponent(Graphics g) {
            int w = getWidth(), h = getHeight();
            g.setColor(new Color(40, 40, 40));
            g.fillRect(0, 0, w, h);
            g.setColor(new Color(90, 200, 110));
            g.fillRect(0, 0, (int) (w * v), h);
            if (centred) {
                g.setColor(new Color(140, 140, 140));
                g.drawLine(w / 2, 0, w / 2, h);
            }
            g.setColor(Color.DARK_GRAY);
            g.drawRect(0, 0, w - 1, h - 1);
        }
    }

    /** Два квадрата, как на экране симулятора: слева газ и рыскание, справа крен и тангаж. */
    private static final class Sticks extends JComponent {
        private double throttle, yaw, roll, pitch;
        void set(double throttle, double yaw, double roll, double pitch) {
            this.throttle = throttle; this.yaw = yaw; this.roll = roll; this.pitch = pitch;
        }
        @Override protected void paintComponent(Graphics g) {
            int size = Math.min(getHeight() - 10, (getWidth() - 40) / 2);
            box(g, 10, 5, size, yaw, 1 - 2 * throttle);
            box(g, 30 + size, 5, size, roll, pitch);
        }
        private void box(Graphics g, int x, int y, int size, double dx, double dy) {
            g.setColor(new Color(30, 30, 30));
            g.fillRect(x, y, size, size);
            g.setColor(new Color(110, 110, 110));
            g.drawRect(x, y, size, size);
            g.drawLine(x + size / 2, y, x + size / 2, y + size);
            g.drawLine(x, y + size / 2, x + size, y + size / 2);
            int px = x + size / 2 + (int) (Math.max(-1, Math.min(1, dx)) * (size / 2 - 6));
            int py = y + size / 2 + (int) (Math.max(-1, Math.min(1, dy)) * (size / 2 - 6));
            g.setColor(new Color(90, 200, 110));
            g.fillOval(px - 6, py - 6, 12, 12);
        }
    }

    private CalibrateUI() {}
}
