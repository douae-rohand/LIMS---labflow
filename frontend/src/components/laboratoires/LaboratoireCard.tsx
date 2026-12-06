import { Link } from "@tanstack/react-router";
import { ArrowRight, Building2, Clock, FlaskConical, MapPin } from "lucide-react";
import type { LaboratoirePublic } from "@/api/landing";
import { Badge, Card, IconBox } from "@/components/lab";
import { estOuvert, resumerHoraires } from "@/lib/horaires";
import type { BaseCatalogue } from "@/lib/redirect";

const MAD = new Intl.NumberFormat("fr-MA", { maximumFractionDigits: 0 });

/** Fourchette de tarifs indicatifs du catalogue, ou null. */
export function libelleTarifs(lab: LaboratoirePublic): string | null {
  if (lab.tarifMin == null) return null;
  if (lab.tarifMax == null || lab.tarifMax === lab.tarifMin) return `${MAD.format(lab.tarifMin)} MAD`;
  return `de ${MAD.format(lab.tarifMin)} à ${MAD.format(lab.tarifMax)} MAD`;
}

export function BadgeOuverture({ horaires }: { horaires?: string | null | undefined }) {
  const ouvert = estOuvert(horaires);
  if (ouvert == null) return <Badge size="sm" variant="outline">Horaires non communiqués</Badge>;
  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-semibold ${
        ouvert ? "bg-emerald-50 text-emerald-800" : "bg-rose-50 text-rose-800"
      }`}
    >
      <span className={`size-1.5 rounded-full ${ouvert ? "bg-emerald-500" : "bg-rose-500"}`} aria-hidden="true" />
      {ouvert ? "Ouvert maintenant" : "Fermé actuellement"}
    </span>
  );
}

/**
 * Carte d'un laboratoire : localisation, domaines, tarifs indicatifs et horaires, avec l'accès à la
 * fiche et à « Faire une demande » (catalogue de la fiche). `base` : `/laboratoires` (public) ou
 * `/app/laboratoires` (espace client).
 */
export function LaboratoireCard({
  laboratoire,
  base = "/laboratoires",
}: {
  laboratoire: LaboratoirePublic;
  base?: BaseCatalogue | undefined;
}) {
  const id = String(laboratoire.id);
  const domaines = laboratoire.domaines ?? [];
  const tarifs = libelleTarifs(laboratoire);
  const horaires = resumerHoraires(laboratoire.horaires);
  const lien = (contenu: React.ReactNode, className: string, hash?: string) =>
    base === "/app/laboratoires" ? (
      <Link to="/app/laboratoires/$id" params={{ id }} {...(hash ? { hash } : {})} className={className}>{contenu}</Link>
    ) : (
      <Link to="/laboratoires/$id" params={{ id }} {...(hash ? { hash } : {})} className={className}>{contenu}</Link>
    );

  return (
    <Card variant="glossy" className="hover-lift flex h-full flex-col">
      <div className="flex items-start justify-between gap-3">
        <IconBox icon={Building2} variant="brand" />
        <BadgeOuverture horaires={laboratoire.horaires} />
      </div>
      <h3 className="mt-4 text-lg font-bold text-ink-900">
        {lien(laboratoire.raisonSociale, "hover:underline underline-offset-4")}
      </h3>
      <p className="mt-1 text-xs font-semibold tracking-wide text-brand-600 uppercase">{laboratoire.code}</p>
      <p className="mt-3 flex items-start gap-2 text-sm text-muted-foreground">
        <MapPin className="mt-0.5 size-4 shrink-0 text-brand-600" aria-hidden="true" />
        <span>
          {laboratoire.ville?.trim() ? laboratoire.ville : "Ville non renseignée"}
          {laboratoire.adresse?.trim() ? ` — ${laboratoire.adresse}` : ""}
        </span>
      </p>
      {horaires && (
        <p className="mt-1.5 flex items-start gap-2 text-xs text-muted-foreground">
          <Clock className="mt-0.5 size-3.5 shrink-0 text-brand-600" aria-hidden="true" />
          {horaires}
        </p>
      )}
      <p className="mt-1.5 flex items-start gap-2 text-xs text-muted-foreground">
        <FlaskConical className="mt-0.5 size-3.5 shrink-0 text-brand-600" aria-hidden="true" />
        {laboratoire.nombreAnalyses ?? 0} analyse{(laboratoire.nombreAnalyses ?? 0) > 1 ? "s" : ""}
        {tarifs ? ` · tarifs indicatifs ${tarifs}` : ""}
      </p>
      {domaines.length > 0 && (
        <ul className="mt-3 flex flex-wrap gap-1.5" aria-label="Domaines d'analyse">
          {domaines.slice(0, 4).map((d) => (
            <li key={d} className="rounded-full bg-mint-200/60 px-2 py-0.5 text-[11px] font-semibold text-brand-900">{d}</li>
          ))}
          {domaines.length > 4 && <li className="px-1 text-[11px] text-muted-foreground">+{domaines.length - 4}</li>}
        </ul>
      )}
      <div className="mt-auto flex flex-wrap items-center justify-between gap-2 pt-5">
        {lien(
          <>Voir la fiche <ArrowRight className="size-4" aria-hidden="true" /></>,
          "inline-flex items-center gap-1 text-sm font-semibold text-brand-900 hover:underline underline-offset-4",
        )}
        {lien(
          "Faire une demande",
          "inline-flex h-9 items-center rounded-full bg-brand-900 px-4 text-sm font-semibold text-primary-foreground hover:bg-brand-900/90",
          "catalogue",
        )}
      </div>
    </Card>
  );
}
