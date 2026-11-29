import { Clock } from "lucide-react";
import { ecrireHoraires, JOURS, lireHoraires, type Plage } from "@/lib/horaires";

const CHAMP =
  "h-9 rounded-xl border border-brand-900/15 bg-white px-2 text-sm text-ink-900 outline-none focus:border-brand-900 focus:ring-2 focus:ring-brand-900/10 disabled:cursor-not-allowed disabled:opacity-50";

/**
 * Horaires d'ouverture affichés dans l'annuaire public et utilisés par le filtre « Ouvert maintenant ».
 * Un jour décoché est fermé ; tous décochés = horaires non communiqués.
 */
export function HorairesField({ value, onChange }: { value: string | null | undefined; onChange: (valeur: string) => void }) {
  const plages: Plage[] = lireHoraires(value) ?? Array.from({ length: 7 }, () => null);
  const changer = (index: number, plage: Plage) => {
    const suivantes = plages.map((p, i) => (i === index ? plage : p));
    onChange(ecrireHoraires(suivantes));
  };
  const copierLundi = () => {
    const lundi = plages[0] ?? null;
    onChange(ecrireHoraires(plages.map((p, i) => (i >= 1 && i <= 4 ? lundi : p))));
  };

  return (
    <section className="rounded-2xl border border-brand-900/10 bg-white p-5 shadow-sm sm:p-6">
      <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <span className="flex size-9 items-center justify-center rounded-xl bg-brand-900/10 text-brand-900">
            <Clock className="size-4" aria-hidden="true" />
          </span>
          <div>
            <h2 className="font-semibold text-ink-900">Horaires d'ouverture</h2>
            <p className="text-sm text-muted-foreground">Affichés sur votre fiche publique et utilisés par le filtre « Ouvert maintenant ».</p>
          </div>
        </div>
        <button type="button" onClick={copierLundi} disabled={!plages[0]}
          className="text-sm font-semibold text-brand-900 underline-offset-4 hover:underline disabled:opacity-40">
          Copier le lundi sur mardi → vendredi
        </button>
      </div>
      <ul className="flex flex-col gap-2">
        {JOURS.map((jour, i) => {
          const plage = plages[i] ?? null;
          const incoherente = plage != null && plage.ouverture === plage.fermeture;
          return (
            <li key={jour} className="flex flex-wrap items-center gap-3 rounded-xl border border-brand-900/5 px-3 py-2">
              <label className="flex w-36 items-center gap-2 text-sm font-medium text-ink-900">
                <input
                  type="checkbox"
                  className="size-4 accent-brand-900"
                  checked={plage != null}
                  onChange={(e) => changer(i, e.target.checked ? { ouverture: "08:00", fermeture: "18:00" } : null)}
                />
                {jour}
              </label>
              {plage ? (
                <div className="flex items-center gap-2">
                  <input type="time" aria-label={`Ouverture le ${jour.toLowerCase()}`} className={CHAMP} value={plage.ouverture}
                    onChange={(e) => e.target.value && changer(i, { ...plage, ouverture: e.target.value })} />
                  <span className="text-muted-foreground">–</span>
                  <input type="time" aria-label={`Fermeture le ${jour.toLowerCase()}`} className={CHAMP} value={plage.fermeture}
                    onChange={(e) => e.target.value && changer(i, { ...plage, fermeture: e.target.value })} />
                  {incoherente && <span className="text-xs font-semibold text-destructive">Heures identiques</span>}
                </div>
              ) : (
                <span className="text-sm text-muted-foreground">Fermé</span>
              )}
            </li>
          );
        })}
      </ul>
    </section>
  );
}
