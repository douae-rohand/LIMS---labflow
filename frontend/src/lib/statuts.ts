/**
 * Libellés des statuts métier, communs à tous les espaces (administrateur, accueil, responsable,
 * technicien, client). Un statut inconnu s'affiche sous son code brut, sans plantage.
 */

// ---------------------------------------------------------------------------
// Facture
// ---------------------------------------------------------------------------

export type StatutFacture = "IMPAYEE" | "PARTIELLE" | "EN_RETARD" | "PAYEE" | "ANNULEE";

export const STATUTS_FACTURE: StatutFacture[] = [
  "IMPAYEE",
  "PARTIELLE",
  "EN_RETARD",
  "PAYEE",
  "ANNULEE",
];

export const LIBELLE_STATUT_FACTURE: Record<StatutFacture, string> = {
  IMPAYEE: "Impayée",
  PARTIELLE: "Payée en partie",
  EN_RETARD: "En retard",
  PAYEE: "Payée",
  ANNULEE: "Annulée (avoir)",
};

const CLASSE_STATUT_FACTURE: Record<StatutFacture, string> = {
  IMPAYEE: "bg-amber-100 text-amber-800",
  PARTIELLE: "bg-sky-100 text-sky-800",
  EN_RETARD: "bg-rose-100 text-rose-800",
  PAYEE: "bg-emerald-100 text-emerald-800",
  ANNULEE: "bg-slate-200 text-slate-700",
};

export function libelleStatutFacture(statut: string | null | undefined): string {
  if (!statut) return "—";
  return LIBELLE_STATUT_FACTURE[statut as StatutFacture] ?? statut;
}

export function classeStatutFacture(statut: string | null | undefined): string {
  return CLASSE_STATUT_FACTURE[statut as StatutFacture] ?? "bg-slate-100 text-slate-700";
}

/** Une facture dont il reste un montant à régler. */
export function factureARegler(statut: string | null | undefined): boolean {
  return statut === "IMPAYEE" || statut === "PARTIELLE" || statut === "EN_RETARD";
}

// ---------------------------------------------------------------------------
// Analyse (ligne d'essai)
// ---------------------------------------------------------------------------

export type EtatEchantillon = "ATTENDU" | "CONFORME" | "NON_CONFORME";

/**
 * Statuts enregistrés. ATTENTE_ECHANTILLON couvre toute analyse non démarrée : l'étape réelle
 * (en attente d'échantillon, à affecter, à démarrer) se déduit de l'échantillon et de l'affectation.
 * TERMINE : résultat validé techniquement, en attente de la validation finale du responsable.
 */
const EN_ATTENTE_ECHANTILLON = "En attente d'échantillon";

export const LIBELLE_STATUT_ANALYSE: Record<string, string> = {
  ATTENTE_ECHANTILLON: EN_ATTENTE_ECHANTILLON,
  EN_COURS: "En cours",
  TERMINE: "Validée techniquement",
  NON_REALISABLE: "Non réalisable",
};

/** Libellé d'une analyse pas encore démarrée, selon l'échantillon et l'affectation. */
export function libelleNonDemarree(
  etatEchantillon: EtatEchantillon | null | undefined,
  affectee: boolean,
): string {
  if (etatEchantillon === "NON_CONFORME") return "Échantillon non conforme";
  if (etatEchantillon !== "CONFORME") return EN_ATTENTE_ECHANTILLON;
  return affectee ? "Planifiée" : "À affecter";
}

export interface ContexteAnalyse {
  /** État de l'échantillon, quand il est connu. */
  etatEchantillon?: EtatEchantillon | null;
  /** Un technicien est affecté. */
  affectee?: boolean;
  /** Un résultat est déjà saisi (analyse EN_COURS). */
  resultatSaisi?: boolean;
}

/** Libellé d'une analyse avec son contexte : le même dans tous les espaces. */
export function libelleAnalyse(
  statut: string | null | undefined,
  contexte: ContexteAnalyse = {},
): string {
  if (!statut || statut === "ATTENTE_ECHANTILLON") {
    if (contexte.etatEchantillon === undefined) return EN_ATTENTE_ECHANTILLON;
    if (contexte.affectee && contexte.etatEchantillon === "CONFORME") return "À démarrer";
    return libelleNonDemarree(contexte.etatEchantillon, contexte.affectee ?? false);
  }
  if (statut === "EN_COURS" && contexte.resultatSaisi) return "Résultat saisi";
  return LIBELLE_STATUT_ANALYSE[statut] ?? statut;
}

/** État de l'échantillon à partir de sa conformité (null = pas encore contrôlé). */
export function etatDepuisConformite(conformite: boolean | null | undefined): EtatEchantillon {
  if (conformite === true) return "CONFORME";
  if (conformite === false) return "NON_CONFORME";
  return "ATTENDU";
}
