package com.koob.domaine.modele.appro;

import java.util.List;

/**
 * Colonnes attendues dans l'extraction des commandes d'achat ouvertes (SAP ME2M / ME2N, EKPO / EKET ; autres ERP),
 * avec les en-têtes reconnus automatiquement, par ordre de préférence.
 */
public enum ChampCommande {

    ARTICLE("Code article", true, "Article", "Code article", "Référence", "Matériel", "Material", "MATNR", "Item",
            "Item number", "Item No.", "ItemCode", "Product", "Produit", "Code produit", "Référence article",
            "Réf. article", "ITMREF", "AR_Ref", "SKU", "Part number", "Product code", "Item code", "No."),
    SITE("Site", false, "Division", "Site", "Plant", "WERKS", "Usine", "Dépôt", "Organization", "Facility", "STOFCY"),
    FOURNISSEUR("Fournisseur", false, "Nom du fournisseur", "Nom fournisseur", "Fournisseur", "Raison sociale",
            "Vendor name", "Supplier name", "Vendor", "Supplier", "Name 1", "NAME1", "LIFNR", "BPSNUM", "CardName",
            "CardCode", "Buy-from Vendor Name", "Buy-from Vendor No.", "Tiers"),
    COMMANDE("N° de commande", false, "Document d'achat", "Doc. achat", "Commande", "N° commande",
            "Numéro de commande", "Bon de commande", "Purchase order", "Purchasing Document", "PO", "PO number",
            "EBELN", "POHNUM", "DocNum", "Document No.", "Order No."),
    POSTE("Poste", false, "Poste", "Ligne", "Poste de commande", "Item", "PO item", "EBELP", "POPLIN", "LineNum",
            "Line No."),
    DATE_PREVUE("Date de livraison prévue", true, "Date de livraison confirmée", "Date confirmée",
            "Date de livraison", "Date livraison prévue", "Date de livraison prévue", "Date prévue", "Délai de livraison",
            "Confirmed date", "Promised date", "Delivery date", "Requested delivery date", "Expected Receipt Date",
            "Promised Receipt Date", "EINDT", "EXTRCPDAT", "DocDueDate", "Date d'échéance"),
    QUANTITE("Quantité restant à livrer", true, "Quantité restant à livrer", "Reste à livrer", "Qté restante",
            "Quantité restante", "Quantité ouverte", "Qté ouverte", "A livrer (quantité)", "À livrer (quantité)",
            "Quantité à livrer", "Qté à livrer", "Still to be delivered (qty)", "Open quantity", "Outstanding quantity",
            "Remaining quantity", "Outstanding Quantity", "OpenQty", "Quantité commandée", "Qté commandée",
            "Quantité", "Qté", "Order quantity", "Quantity", "MENGE", "QTYUOM", "Qty"),
    DATE_COMMANDE("Date de commande", false, "Date de commande", "Date commande", "Date du document",
            "Date document", "Date de création", "Order date", "Document Date", "PO date", "Created on", "BEDAT",
            "AEDAT", "ORDDAT", "DocDate");

    private final String libelle;
    private final boolean obligatoire;
    private final List<String> synonymes;

    ChampCommande(String libelle, boolean obligatoire, String... synonymes) {
        this.libelle = libelle;
        this.obligatoire = obligatoire;
        this.synonymes = List.of(synonymes);
    }

    public String libelle() {
        return libelle;
    }

    public boolean obligatoire() {
        return obligatoire;
    }

    public List<String> synonymes() {
        return synonymes;
    }
}
