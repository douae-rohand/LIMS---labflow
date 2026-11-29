import { Clock, Mail, MapPin, Phone } from "lucide-react";
import type { ReactNode } from "react";
import type { LaboratoirePublic } from "@/api/landing";
import { Card } from "@/components/lab";
import { JOURS, lireHoraires } from "@/lib/horaires";
import { BadgeOuverture, libelleTarifs } from "./LaboratoireCard";

/** Carte « Informations générales » d'une fiche laboratoire publique. */
export function InfosLaboratoire({ laboratoire }: { laboratoire: LaboratoirePublic }) {
  const hasCoords = laboratoire.latitude != null && laboratoire.longitude != null;
  const plages = lireHoraires(laboratoire.horaires);
  const tarifs = libelleTarifs(laboratoire);

  return (
    <Card variant="glossy">
      <h2 className="text-lg font-extrabold text-ink-900">Informations générales</h2>
      <dl className="mt-5 grid gap-4 sm:grid-cols-2">
        <InfoItem label="Raison sociale" value={laboratoire.raisonSociale} />
        <InfoItem label="Code" value={laboratoire.code} />
        <InfoItem label="Ville" value={laboratoire.ville} />
        <InfoItem label="Adresse" value={laboratoire.adresse} />
        <InfoItem
          label="Téléphone"
          value={laboratoire.telephone}
          icon={<Phone className="size-3.5 text-brand-600" aria-hidden="true" />}
        />
        <InfoItem
          label="E-mail"
          value={laboratoire.email}
          icon={<Mail className="size-3.5 text-brand-600" aria-hidden="true" />}
        />
        <InfoItem label="ICE" value={laboratoire.ice} />
        {hasCoords ? (
          <InfoItem
            label="Coordonnées GPS"
            value={`${laboratoire.latitude}, ${laboratoire.longitude}`}
            icon={<MapPin className="size-3.5 text-brand-600" aria-hidden="true" />}
          />
        ) : null}
        <InfoItem
          label="Tarifs indicatifs"
          value={tarifs ? `${tarifs} · ${laboratoire.nombreAnalyses ?? 0} analyse(s)` : null}
        />
        <InfoItem label="Domaines" value={(laboratoire.domaines ?? []).join(", ") || null} />
      </dl>
      <div className="mt-6">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="flex items-center gap-2 text-sm font-extrabold text-ink-900">
            <Clock className="size-4 text-brand-600" aria-hidden="true" /> Horaires d'ouverture
          </h3>
          <BadgeOuverture horaires={laboratoire.horaires} />
        </div>
        {plages ? (
          <table className="mt-3 w-full text-sm">
            <tbody>
              {JOURS.map((jour, i) => {
                const plage = plages[i];
                return (
                  <tr key={jour} className="border-t border-brand-900/5 first:border-t-0">
                    <th scope="row" className="py-1.5 text-left font-medium text-muted-foreground">{jour}</th>
                    <td className={`py-1.5 text-right font-semibold ${plage ? "text-ink-900" : "text-rose-700"}`}>
                      {plage ? `${plage.ouverture} – ${plage.fermeture}` : "Fermé"}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        ) : (
          <p className="mt-2 text-sm text-muted-foreground">Le laboratoire n'a pas encore communiqué ses horaires.</p>
        )}
        <p className="mt-2 text-xs text-muted-foreground">Tarifs donnés à titre indicatif : le montant exact figure sur la facture.</p>
      </div>
    </Card>
  );
}

function InfoItem({
  label,
  value,
  icon,
}: {
  label: string;
  value?: string | null | undefined;
  icon?: ReactNode | undefined;
}) {
  const text = value?.trim();
  return (
    <div>
      <dt className="text-xs font-semibold tracking-wide text-muted-foreground uppercase">{label}</dt>
      <dd className="mt-1 flex items-start gap-2 text-sm font-semibold text-ink-900">
        {icon}
        {text || "Non renseigné"}
      </dd>
    </div>
  );
}
