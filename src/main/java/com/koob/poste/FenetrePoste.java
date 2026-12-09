package com.koob.poste;

import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.URI;
import java.net.URL;
import java.nio.file.Path;

/**
 * Fenêtre de contrôle de koob sur le poste : montre que koob tourne, son adresse et le dossier des données ; rouvre le
 * navigateur ; arrête koob (fermer la fenêtre l'arrête aussi). Rien d'autre : tout le travail se fait dans le navigateur.
 */
final class FenetrePoste {

    private final JFrame cadre = new JFrame("koob");
    private final JLabel etat = new JLabel("Démarrage de koob…");
    private final JLabel detail = new JLabel("Quelques secondes : le navigateur s'ouvrira tout seul.");
    private final JButton ouvrir = new JButton("Ouvrir koob dans le navigateur");
    private final JButton arreter = new JButton("Arrêter koob");
    private Runnable surArret = () -> System.exit(0);

    private FenetrePoste(Path donnees) {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignoree) { /* aspect par défaut */ }
        etat.setFont(etat.getFont().deriveFont(Font.BOLD, 16f));
        JLabel dossier = new JLabel("Vos données restent sur ce poste, dans " + donnees);
        JPanel textes = new JPanel();
        textes.setLayout(new BoxLayout(textes, BoxLayout.Y_AXIS));
        for (JLabel l : new JLabel[]{etat, detail, dossier}) {
            l.setAlignmentX(Component.LEFT_ALIGNMENT);
            textes.add(l);
            textes.add(Box.createVerticalStrut(6));
        }
        JPanel boutons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        ouvrir.setEnabled(false);
        boutons.add(arreter);
        boutons.add(ouvrir);
        JPanel contenu = new JPanel(new BorderLayout(0, 14));
        contenu.setBorder(BorderFactory.createEmptyBorder(18, 20, 16, 20));
        contenu.add(textes, BorderLayout.CENTER);
        contenu.add(boutons, BorderLayout.SOUTH);
        URL icone = FenetrePoste.class.getResource("/static/icone.png");
        if (icone != null) {
            cadre.setIconImage(new ImageIcon(icone).getImage());
        }
        cadre.setContentPane(contenu);
        cadre.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        cadre.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                demanderArret();
            }
        });
        arreter.addActionListener(e -> demanderArret());
        cadre.pack();
        cadre.setLocationRelativeTo(null);
        cadre.setVisible(true);
    }

    static FenetrePoste afficher(Path donnees) {
        FenetrePoste[] f = new FenetrePoste[1];
        try {
            SwingUtilities.invokeAndWait(() -> f[0] = new FenetrePoste(donnees));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw new IllegalStateException("Fenêtre de koob impossible à afficher", e.getCause());
        }
        return f[0];
    }

    void pret(URI adresse, Runnable surOuverture, Runnable surArret) {
        this.surArret = surArret;
        SwingUtilities.invokeLater(() -> {
            etat.setText("koob est lancé");
            detail.setText("Adresse : " + adresse + " — fermez cette fenêtre pour arrêter koob.");
            ouvrir.addActionListener(e -> surOuverture.run());
            ouvrir.setEnabled(true);
            cadre.pack();
        });
    }

    void echec(Exception e) {
        SwingUtilities.invokeLater(() -> {
            JOptionPane.showMessageDialog(cadre, "koob n'a pas pu démarrer :\n" + e.getMessage()
                    + "\n\nLe détail est dans le fichier koob.log du dossier des données.", "koob", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        });
    }

    private void demanderArret() {
        etat.setText("Arrêt de koob…");
        arreter.setEnabled(false);
        ouvrir.setEnabled(false);
        new Thread(surArret, "arret-koob").start();
    }
}
