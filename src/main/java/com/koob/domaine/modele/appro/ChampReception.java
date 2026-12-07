package com.koob.domaine.modele.appro;

import java.util.List;

/**
 * Colonnes attendues dans l'extraction des réceptions de commandes d'achat, avec les en-têtes reconnus
 * automatiquement (français, anglais, SAP EKKO / EKPO / EKET / EKBE, autres ERP), par ordre de préférence.
 */
public enum ChampReception {

    ARTICLE("Code article", true, "Article", "Code article", "Référence", "Matériel", "Material", "MATNR", "Item",
            "Item number", "Item No.", "ItemCode", "Product", "Produit", "Code produit", "Référence article", "Réf. article",
            "ITMREF", "AR_Ref", "SKU", "Part number", "Product code", "Item code", "No."),
    SITE("Site", false, "Division", "Site", "Plant", "WERKS", "Usine", "Dépôt", "Organization", "Facility", "STOFCY"),
    FOURNISSEUR("Fournisseur", true, "Nom du fournisseur", "Nom fournisseur", "Fournisseur", "Raison sociale",
            "Vendor name", "Supplier name", "Vendor", "Supplier", "Name 1", "NAME1", "LIFNR", "BPSNUM", "CardName",
            "CardCode", "Buy-from Vendor Name", "Buy-from Vendor No.", "Tiers"),
    COMMANDE("N° de commande", false, "Document d'achat", "Doc. achat", "Commande", "N° commande", "Numéro de commande",
            "Bon de commande", "Purchase order", "Purchasing Document", "PO", "PO number", "EBELN", "POHNUM",
            "DocNum", "Document No.", "Order No."),
    DATE_COMMANDE("Date de commande", true, "Date de commande", "Date commande", "Date du document", "Date document",
            "Date de création", "Order date", "Document Date", "PO date", "Created on", "BEDAT", "AEDAT", "ORDDAT",
            "DocDate", "Date de la commande"),
    DATE_PREVUE("Date de livraison prévue", false, "Date de livraison", "Date livraison prévue", "Date de livraison prévue",
            "Date prévue", "Date confirmée", "Date de livraison confirmée", "Délai de livraison", "Delivery date",
            "Requested delivery date", "Promised date", "Confirmed date", "Expected Receipt Date", "Promised Receipt Date",
            "EINDT", "EXTRCPDAT", "DocDueDate", "Date d'échéance"),
    DATE_RECEPTION("Date de réception", true, "Date de réception", "Date réception", "Date d'entrée", "Date comptable",
            "Date de comptabilisation", "Receipt date", "Goods receipt date", "Posting Date", "GR date", "BUDAT",
            "RCPDAT", "Date entrée marchandises", "Reçu le", "Date reçue", "Livré le", "Date de livraison réelle",
            "Date livraison réelle", "Received date", "Date received", "Actual delivery date"),
    QUANTITE("Quantité reçue", false, "Quantité reçue", "Qté reçue", "Quantité", "Qté", "Quantity received",
            "Received quantity", "Quantity", "MENGE", "QTYUOM", "Qty");

    private final String libelle;
    private final boolean obligatoire;
    private final List<String> synonymes;

    ChampReception(String libelle, boolean obligatoire, String... synonymes) {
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
