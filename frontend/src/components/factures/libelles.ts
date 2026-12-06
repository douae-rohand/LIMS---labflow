/**
 * Badges des factures de l'espace client. Les libellés viennent de {@link "@/lib/statuts"},
 * communs à tous les espaces.
 */
export { libelleStatutFacture } from "@/lib/statuts";

export type VariantBadge = "lime" | "mint" | "soft" | "dark" | "outline";

const VARIANT_STATUT: Record<string, VariantBadge> = {
  PAYEE: "lime",
  PARTIELLE: "mint",
  IMPAYEE: "outline",
  EN_RETARD: "dark",
  ANNULEE: "soft",
};

/** Variante d'affichage du badge de statut d'une facture. */
export function variantStatutFacture(statut: string): VariantBadge {
  return VARIANT_STATUT[statut] ?? "soft";
}
