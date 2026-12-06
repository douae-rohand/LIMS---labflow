import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Download, FileSpreadsheet, FileText, Printer } from "lucide-react";
import { toast } from "sonner";
import {
  exporterRecapitulatifCommissions,
  lireRecapitulatifCommissions,
  ouvrirFactureCommission,
  type LigneRecapitulatifCommission,
} from "@/api/financesLaboratoire";
import type { FormatExport } from "@/api/plateforme";
import { Button, Input, Label } from "@/components/lab";
import { messageErreur } from "../texte";

const MAD = new Intl.NumberFormat("fr-MA", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const MOIS = new Intl.DateTimeFormat("fr-FR", { month: "long", year: "numeric" });

function montant(valeur: number): string {
  return `${MAD.format(valeur)} MAD`;
}

function moisCourant(decalage = 0): string {
  const auj = new Date();
  const date = new Date(auj.getFullYear(), auj.getMonth() + decalage, 1);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}`;
}

function libelleMois(mois: string): string {
  const [a, m] = mois.split("-").map(Number);
  return MOIS.format(new Date(a ?? 2000, (m ?? 1) - 1, 1));
}

function dateFr(valeur: string): string {
  const [a, m, j] = valeur.split("-");
  return `${j}/${m}/${a}`;
}

/** Ce que chaque laboratoire doit à la plateforme pour un mois, avec export et facture de commission. */
export function PageCommissions() {
  const [mois, setMois] = useState(moisCourant(-1));
  const [export_, setExport] = useState<FormatExport | null>(null);

  const recap = useQuery({
    queryKey: ["commissions-plateforme", mois],
    queryFn: () => lireRecapitulatifCommissions(mois),
    placeholderData: keepPreviousData,
    retry: false,
  });

  async function exporter(format: FormatExport) {
    setExport(format);
    try {
      await exporterRecapitulatifCommissions(mois, format);
      toast.success("Le fichier a été téléchargé.");
    } catch (erreur) {
      toast.error(messageErreur(erreur, "L'export a échoué."));
    } finally {
      setExport(null);
    }
  }

  async function facture(ligne: LigneRecapitulatifCommission) {
    try {
      await ouvrirFactureCommission(ligne.laboratoireId, mois);
    } catch (erreur) {
      toast.error(messageErreur(erreur, "La facture de commission n'a pas pu être ouverte."));
    }
  }

  const d = recap.data;
  const lignes = d?.lignes ?? [];

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-wrap items-end justify-between gap-3 rounded-2xl border border-brand-900/10 bg-surface-alt p-3">
        <div className="flex flex-wrap items-end gap-3">
          <div className="flex flex-col gap-1">
            <Label htmlFor="commissions-mois">Mois facturé</Label>
            <Input
              id="commissions-mois"
              type="month"
              value={mois}
              max={moisCourant()}
              onChange={(event) => event.target.value && setMois(event.target.value)}
            />
          </div>
          <div className="flex gap-1.5 pb-0.5">
            <Button type="button" variant="secondary" size="sm" onClick={() => setMois(moisCourant(-1))}>Mois dernier</Button>
            <Button type="button" variant="secondary" size="sm" onClick={() => setMois(moisCourant())}>Mois en cours</Button>
          </div>
        </div>
        <div className="flex flex-wrap gap-1.5">
          <Button type="button" variant="secondary" size="sm" disabled={!d || export_ !== null} onClick={() => void exporter("xlsx")}>
            <FileSpreadsheet className="size-4" aria-hidden="true" /> Excel
          </Button>
          <Button type="button" variant="secondary" size="sm" disabled={!d || export_ !== null} onClick={() => void exporter("csv")}>
            <Download className="size-4" aria-hidden="true" /> CSV
          </Button>
          <Button type="button" variant="secondary" size="sm" disabled={!d || export_ !== null} onClick={() => void exporter("pdf")}>
            <FileText className="size-4" aria-hidden="true" /> PDF
          </Button>
        </div>
      </div>

      {recap.isError && (
        <p className="rounded-2xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-800" role="alert">
          {messageErreur(recap.error, "Les commissions n'ont pas pu être calculées.")}
        </p>
      )}
      {!d && recap.isLoading && <p className="text-sm text-muted-foreground">Chargement…</p>}

      {d && (
        <>
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {[
              { libelle: "Commission due", valeur: montant(d.commission), fort: true },
              { libelle: "Montant facturé par les laboratoires", valeur: montant(d.base) },
              { libelle: "Laboratoires à facturer", valeur: String(d.laboratoires) },
              { libelle: "Échéance", valeur: dateFr(d.dateEcheance) },
            ].map((carte) => (
              <div key={carte.libelle} className="rounded-2xl border border-brand-900/10 bg-card p-4">
                <p className="text-xs text-muted-foreground">{carte.libelle}</p>
                <p className={`mt-1 text-lg font-extrabold ${carte.fort ? "text-brand-900" : "text-ink-900"}`}>{carte.valeur}</p>
              </div>
            ))}
          </div>
          <p className="text-xs text-muted-foreground">
            {libelleMois(d.mois)} · {d.factures} facture{d.factures > 1 ? "s" : ""} de demande émise{d.factures > 1 ? "s" : ""} ·
            commission calculée au taux figé sur chaque facture, factures annulées par avoir exclues.
          </p>

          {/* Écran large : tableau */}
          <div className="hidden overflow-x-auto rounded-2xl border border-brand-900/10 bg-card md:block">
            <table className="w-full text-sm">
              <thead className="bg-surface-alt text-left text-xs text-muted-foreground">
                <tr>
                  {["Laboratoire", "Ville", "Factures", "Montant facturé", "Commission due", ""].map((colonne) => (
                    <th key={colonne} scope="col" className="px-4 py-3 font-semibold">{colonne}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {lignes.map((ligne) => (
                  <tr key={ligne.laboratoireId} className="border-t border-brand-900/10">
                    <td className="px-4 py-3">
                      <p className="font-medium text-ink-900">{ligne.laboratoire ?? "—"}</p>
                      <p className="text-xs text-muted-foreground">{ligne.numero ?? ligne.erreur ?? "—"}</p>
                    </td>
                    <td className="px-4 py-3 text-muted-foreground">{ligne.ville ?? "—"}</td>
                    <td className="px-4 py-3 tabular-nums">{ligne.factures}</td>
                    <td className="px-4 py-3 tabular-nums">{montant(ligne.base)}</td>
                    <td className="px-4 py-3 font-semibold tabular-nums text-brand-900">{montant(ligne.commission)}</td>
                    <td className="px-4 py-3 text-right">
                      <Button type="button" variant="ghost" size="sm" disabled={!!ligne.erreur} onClick={() => void facture(ligne)}>
                        <Printer className="size-4" aria-hidden="true" /> Facture
                      </Button>
                    </td>
                  </tr>
                ))}
                {lignes.length === 0 && (
                  <tr><td colSpan={6} className="px-4 py-6 text-center text-muted-foreground">Aucun laboratoire.</td></tr>
                )}
              </tbody>
              {lignes.length > 0 && (
                <tfoot className="border-t-2 border-brand-900/20 font-bold">
                  <tr>
                    <td className="px-4 py-3" colSpan={2}>Total</td>
                    <td className="px-4 py-3 tabular-nums">{d.factures}</td>
                    <td className="px-4 py-3 tabular-nums">{montant(d.base)}</td>
                    <td className="px-4 py-3 tabular-nums text-brand-900">{montant(d.commission)}</td>
                    <td />
                  </tr>
                </tfoot>
              )}
            </table>
          </div>

          {/* Mobile : une carte par laboratoire */}
          <ul className="flex flex-col gap-3 md:hidden">
            {lignes.map((ligne) => (
              <li key={ligne.laboratoireId} className="rounded-2xl border border-brand-900/10 bg-card p-4">
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0">
                    <p className="font-semibold text-ink-900">{ligne.laboratoire ?? "—"}</p>
                    <p className="text-xs text-muted-foreground">{ligne.ville ?? "—"} · {ligne.numero ?? ligne.erreur ?? "—"}</p>
                  </div>
                  <p className="shrink-0 font-bold tabular-nums text-brand-900">{montant(ligne.commission)}</p>
                </div>
                <p className="mt-2 text-xs text-muted-foreground">
                  {ligne.factures} facture{ligne.factures > 1 ? "s" : ""} · {montant(ligne.base)} facturés
                </p>
                <Button type="button" variant="secondary" size="sm" className="mt-3 w-full" disabled={!!ligne.erreur} onClick={() => void facture(ligne)}>
                  <Printer className="size-4" aria-hidden="true" /> Facture de commission
                </Button>
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  );
}
