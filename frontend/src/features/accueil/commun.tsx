import { Badge } from "@/components/lab";
import type { DemandeReception, EtatReception } from "@/api/accueil";

export const LIBELLES_ETAT: Record<EtatReception, string> = {
  A_RECEVOIR: "À recevoir",
  PARTIELLE: "Réception partielle",
  COMPLETE: "Reçue",
};

export function BadgeEtatReception({ demande }: { demande: DemandeReception }) {
  const variante = demande.etat === "COMPLETE" ? "mint" : demande.etat === "PARTIELLE" ? "soft" : "lime";
  return <Badge size="sm" variant={variante}>{LIBELLES_ETAT[demande.etat]}</Badge>;
}

/** Client ou patient affiché pour une demande. */
export function demandeur(demande: DemandeReception): string {
  if (demande.patient && demande.client && demande.patient !== demande.client) {
    return `${demande.patient} (${demande.client})`;
  }
  return demande.patient ?? demande.client ?? "Client";
}

export function formaterMontant(valeur: number): string {
  return new Intl.NumberFormat("fr-MA", { style: "currency", currency: "MAD" }).format(valeur ?? 0);
}

export const LIBELLES_MODE: Record<string, string> = {
  ESPECES: "Espèces",
  CHEQUE: "Chèque",
  CARTE: "Carte bancaire",
  VIREMENT: "Virement",
};

/** Jours écoulés depuis une date (0 = aujourd'hui). */
export function joursDepuis(date: string): number {
  return Math.max(0, Math.floor((Date.now() - new Date(date).getTime()) / 86_400_000));
}

/** Rappel « nouveau prélèvement attendu depuis X jours » d'un échantillon non conforme non remplacé. */
export function RappelPrelevement({ depuis }: { depuis: string | null | undefined }) {
  if (!depuis) return null;
  const jours = joursDepuis(depuis);
  const urgent = jours >= 3;
  return (
    <span
      className={`rounded-full px-2 py-0.5 text-[11px] font-semibold ${urgent ? "bg-red-600 text-white" : "bg-amber-100 text-amber-900"}`}
      title="Un échantillon non conforme n'a pas encore été remplacé : recontactez le client ou le patient."
    >
      Nouveau prélèvement attendu {jours === 0 ? "depuis aujourd'hui" : `depuis ${jours} jour${jours > 1 ? "s" : ""}`}
    </span>
  );
}
