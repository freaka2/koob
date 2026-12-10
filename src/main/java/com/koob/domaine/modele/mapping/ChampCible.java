package com.koob.domaine.modele.mapping;

import com.koob.domaine.modele.NatureFichier;

import java.util.Arrays;
import java.util.List;

/**
 * Champs du modèle interne de koob, que l'utilisateur relie aux colonnes de ses extractions.
 * Les synonymes servent à proposer automatiquement un mapping (français, anglais, champs techniques SAP / Sage).
 */
public enum ChampCible {

    ARTICLE_CODE(NatureFichier.ARTICLES, "Code article", true,
            "Identifiant de l'article, identique à celui du fichier des mouvements.",
            "Article", "Code article", "Référence", "Matériel", "Material", "Item", "MATNR", "ITMREF", "AR_Ref", "No.", "Item No.", "Item number", "Item code", "ItemCode", "Product", "Product code", "Produit", "Référence interne", "Internal Reference", "SKU", "Part number", "Part", "SEGMENT1", "Code produit"),
    ARTICLE_SITE(NatureFichier.ARTICLES, "Site", true,
            "Site de production ou dépôt. Une valeur fixe convient si l'extraction ne concerne qu'un site.",
            "Division", "Site", "Dépôt", "Plant", "WERKS", "STOFCY", "DE_No", "Usine", "Organization", "Organisation", "ORGANIZATION_CODE", "Facility"),
    ARTICLE_DESIGNATION(NatureFichier.ARTICLES, "Désignation", false, "Libellé de l'article.",
            "Désignation article", "Désignation", "Texte court article", "Libellé", "Description",
            "Material Description", "MAKTX", "ITMDES1", "AR_Design", "Product name", "Item name", "ItemName", "Nom", "Name", "Libellé article"),
    ARTICLE_UNITE(NatureFichier.ARTICLES, "Unité de base", false, "Unité dans laquelle sont exprimées les quantités.",
            "Unité de qté base", "Unité de quantité de base", "Unité de base", "Unité", "UQB", "Base Unit of Measure",
            "BUn", "MEINS", "STU", "AR_UniteVen", "Unit", "UoM", "Unit of measure", "Inventory unit", "InvntryUom", "PRIMARY_UOM_CODE", "Unité de stock"),
    ARTICLE_FAMILLE(NatureFichier.ARTICLES, "Famille", false, "Regroupement d'articles pour l'analyse.",
            "Groupe de marchandises", "Groupe marchandises", "Famille", "Famille article", "Material Group", "MATKL",
            "TCLCOD", "FA_CodeFamille", "Item group", "Item Category Code", "Category", "Catégorie", "Product category", "Catégorie d'article", "Catégorie de produit", "Catégorie article", "ITEM_TYPE", "ItmsGrpCod"),
    ARTICLE_PRIX(NatureFichier.ARTICLES, "Prix unitaire", true,
            "Prix de valorisation (standard, PMP...). Divisé par l'unité de prix si elle est renseignée.",
            "Prix standard", "Prix moyen pondéré", "PMP", "Prix unitaire", "Prix", "Coût unitaire", "Standard price",
            "Moving price", "Unit cost", "STPRS", "VERPR", "AVC", "AR_PrixAch", "Cost price", "Cost", "Coût", "Coût standard", "Standard cost", "Average cost", "AvgPrice", "ITEM_COST", "Prix d'achat", "Purchase price"),
    ARTICLE_UNITE_PRIX(NatureFichier.ARTICLES, "Unité de prix", false,
            "Quantité à laquelle se rapporte le prix (ex. prix pour 100 pièces).",
            "Unité de prix", "Price unit", "PEINH"),
    ARTICLE_STOCK(NatureFichier.ARTICLES, "Stock actuel", false,
            "Stock à la date de l'extraction. Sans lui, le stock passé est estimé en supposant qu'il n'a jamais été négatif.",
            "Stock utilisable", "Stock actuel", "Stock disponible", "Stock total", "Stock", "Unrestricted",
            "Unrestricted stock", "LABST", "QTYSTU_STOCK", "AS_QteSto", "On hand", "On-hand", "OnHand", "ON_HAND", "Inventory", "Physical inventory", "Quantité en stock", "Qté en stock", "Quantity on hand", "Stock physique", "PHYSTO"),
    ARTICLE_DELAI(NatureFichier.ARTICLES, "Délai d'appro (jours)", false,
            "Délai de livraison en jours calendaires. À défaut, le délai par défaut des paramètres d'analyse s'applique.",
            "Délai de livraison prévu", "Délai de livraison", "Délai d'appro", "Délai appro", "Délai",
            "Planned Deliv. Time", "PlDelTime", "Lead time", "PLIFZ", "OFS", "Lead time (days)", "LeadTime", "FULL_LEAD_TIME", "Délai fournisseur", "Délai d'approvisionnement", "AF_DelaiAppro"),
    ARTICLE_STOCK_SECURITE(NatureFichier.ARTICLES, "Stock de sécurité actuel", false,
            "Stock de sécurité paramétré dans l'ERP. À défaut, il est estimé d'après le stock restant avant chaque réception.",
            "Stock de sécurité", "Stock sécurité", "Safety Stock", "EISBE", "SAFSTO", "Safety Stock Quantity", "Safety stock qty", "SAFETY_STOCK", "Stock mini", "Stock minimum", "Minimum", "MinLevel", "AS_QteMini"),
    ARTICLE_TAILLE_LOT(NatureFichier.ARTICLES, "Taille de lot actuelle", false,
            "Taille de lot paramétrée dans l'ERP. À défaut, la quantité moyenne réceptionnée est utilisée.",
            "Taille de lot fixe", "Taille de lot", "Quantité de commande", "Fixed lot size", "BSTFE", "REOMINQTY", "Reorder Quantity", "Order quantity", "Standard order quantity", "Lot size", "Minimum order quantity", "MinOrdrQty", "FIXED_LOT_MULTIPLIER", "Quantité économique", "AF_QteMini"),
    ARTICLE_MINIMUM_COMMANDE(NatureFichier.ARTICLES, "Minimum de commande", false,
            "Quantité minimale imposée par le fournisseur : la taille de lot cible ne descend pas en dessous.",
            "Minimum de commande", "Quantité minimale de commande", "Qté minimale de commande", "Qté mini commande",
            "Minimum de commande fournisseur", "MOQ", "Taille de lot minimale", "Minimum lot size", "BSTMI",
            "Min. lot size", "Minimum order qty"),
    ARTICLE_MULTIPLE_COMMANDE(NatureFichier.ARTICLES, "Multiple de commande", false,
            "Valeur d'arrondi (carton, palette, bobine…) : la taille de lot cible est arrondie au multiple supérieur.",
            "Multiple de commande", "Valeur d'arrondi", "Arrondi de commande", "Multiple d'achat", "Rounding value",
            "Order multiple", "Order multiple qty", "BSTRF", "Lot multiple", "Multiple"),
    ARTICLE_QTE_PALETTE(NatureFichier.ARTICLES, "Quantité par palette", false,
            "Unités de base par palette ou unité de manutention : sert à compter les emplacements et les surfaces.",
            "Qté par palette", "Quantité par palette", "Qté par unité de manutention", "UVC par palette",
            "Quantité par UM", "Qty per pallet", "Pallet quantity", "PAL", "PCUSTUCOE"),
    ARTICLE_VOLUME(NatureFichier.ARTICLES, "Volume unitaire (litres)", false,
            "Volume d'une unité de base en litres (dm³), à défaut de quantité par palette.",
            "Volume unitaire", "Volume", "Volume (dm3)", "Volume (l)", "Unit volume", "VOLUM", "ITMVOL"),

    MOUVEMENT_ARTICLE(NatureFichier.MOUVEMENTS, "Code article", true, "Article mouvementé.",
            "Article", "Code article", "Référence", "Matériel", "Material", "Item", "MATNR", "ITMREF", "AR_Ref", "No.", "Item No.", "Item number", "Item code", "ItemCode", "Product", "Product code", "Produit", "Référence interne", "Internal Reference", "SKU", "Part number", "Part", "SEGMENT1", "Code produit"),
    MOUVEMENT_SITE(NatureFichier.MOUVEMENTS, "Site", true,
            "Site du mouvement. Une valeur fixe convient si l'extraction ne concerne qu'un site.",
            "Division", "Site", "Dépôt", "Plant", "WERKS", "STOFCY", "DE_No", "Usine", "Organization", "Organisation", "ORGANIZATION_CODE", "Facility"),
    MOUVEMENT_MAGASIN(NatureFichier.MOUVEMENTS, "Magasin / emplacement", false,
            "Magasin central, bord de ligne... Permet d'analyser où le stock est consommé.",
            "Magasin", "Emplacement", "Storage Location", "SLoc", "LGORT", "LOC", "Location", "Location Code", "Warehouse", "Entrepôt", "Subinventory", "SUBINVENTORY_CODE", "Bin", "Zone"),
    MOUVEMENT_DATE(NatureFichier.MOUVEMENTS, "Date", true, "Date comptable du mouvement.",
            "Date comptable", "Date de comptabilisation", "Date du mouvement", "Date mouvement", "Date",
            "Posting Date", "Pstng Date", "BUDAT", "IPTDAT", "DO_Date", "Transaction date", "TRANSACTION_DATE", "Physical date", "DocDate", "Document date", "Date de la pièce", "Date opération", "Movement date", "Date effective"),
    MOUVEMENT_TYPE(NatureFichier.MOUVEMENTS, "Type de mouvement", false,
            "Code du mouvement dans l'ERP, traduit en type interne par la table de correspondance.",
            "Type de mouvement", "Type mouvement", "TMvt", "Code mouvement", "Movement Type", "MvT", "BWART", "TRSTYP",
            "DO_Type", "Entry Type", "Transaction type", "TRANSACTION_TYPE_NAME", "TransType", "Type", "Reference", "Type de transaction", "Type d'opération", "Operation type", "Nature"),
    MOUVEMENT_QUANTITE(NatureFichier.MOUVEMENTS, "Quantité", true,
            "Quantité en unité de base, signée ou non selon la convention de signe choisie.",
            "Quantité", "Qté en unité de base", "Quantité en UQB", "Qté en UQB", "Qté", "Quantity",
            "Qty in Un. of Entry", "MENGE", "QTYSTU", "DL_Qte", "InQty", "Quantité entrée", "Qté entrée", "Qty", "PRIMARY_QUANTITY", "Quantité mouvementée", "Quantity done", "Quantité faite"),
    MOUVEMENT_QUANTITE_SORTIE(NatureFichier.MOUVEMENTS, "Quantité sortie", false,
            "Pour les journaux à deux colonnes (entrée / sortie, ex. SAP Business One OINM) : la quantité du mouvement "
                    + "vaut alors Quantité − Quantité sortie, et la convention de signe est ignorée.",
            "OutQty", "Quantité sortie", "Qté sortie"),
    MOUVEMENT_SENS(NatureFichier.MOUVEMENTS, "Sens", false,
            "Indicateur entrée / sortie, utilisé avec la convention de signe « selon le sens ».",
            "Sens", "Débit/Crédit", "Code débit/crédit", "Debit/Credit ind.", "SHKZG");

    private final NatureFichier nature;
    private final String libelle;
    private final boolean obligatoire;
    private final String aide;
    private final List<String> synonymes;

    ChampCible(NatureFichier nature, String libelle, boolean obligatoire, String aide, String... synonymes) {
        this.nature = nature;
        this.libelle = libelle;
        this.obligatoire = obligatoire;
        this.aide = aide;
        this.synonymes = List.of(synonymes);
    }

    public NatureFichier nature() {
        return nature;
    }

    public String libelle() {
        return libelle;
    }

    public boolean obligatoire() {
        return obligatoire;
    }

    public String aide() {
        return aide;
    }

    public List<String> synonymes() {
        return synonymes;
    }

    public static List<ChampCible> de(NatureFichier nature) {
        return Arrays.stream(values()).filter(c -> c.nature == nature).toList();
    }
}
