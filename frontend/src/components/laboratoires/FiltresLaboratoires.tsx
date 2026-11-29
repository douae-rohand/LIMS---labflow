import { useMemo, useState } from "react";
import { Search } from "lucide-react";
import type { LaboratoirePublic } from "@/api/landing";
import { Input, Select } from "@/components/lab";
import { estOuvert } from "@/lib/horaires";
import { matchesLab } from "@/lib/map/geocode";

export interface Filtres {
  recherche: string;
  ville: string;
  domaine: string;
  ouvert: boolean;
}

const VIDE: Filtres = { recherche: "", ville: "", domaine: "", ouvert: false };

const cle = (valeur: string | null | undefined) => (valeur ?? "").trim().toLowerCase();

/** Filtres partagés par l'annuaire et la carte : recherche, ville, domaine, « ouvert maintenant ». */
export function useFiltresLaboratoires(laboratoires: LaboratoirePublic[]) {
  const [filtres, setFiltres] = useState<Filtres>(VIDE);
  const villes = useMemo(() => {
    const parCle = new Map<string, string>();
    for (const lab of laboratoires) if (lab.ville?.trim()) parCle.set(cle(lab.ville), lab.ville.trim());
    return [...parCle.entries()].sort((a, b) => a[1].localeCompare(b[1], "fr"));
  }, [laboratoires]);
  const domaines = useMemo(
    () => [...new Set(laboratoires.flatMap((lab) => lab.domaines ?? []))].sort((a, b) => a.localeCompare(b, "fr")),
    [laboratoires],
  );
  const resultat = useMemo(
    () =>
      laboratoires.filter(
        (lab) =>
          (filtres.recherche.trim().length < 2 || matchesLab(lab, filtres.recherche)) &&
          (!filtres.ville || cle(lab.ville) === filtres.ville) &&
          (!filtres.domaine || (lab.domaines ?? []).includes(filtres.domaine)) &&
          (!filtres.ouvert || estOuvert(lab.horaires) === true),
      ),
    [laboratoires, filtres],
  );
  const actifs = Boolean(filtres.recherche.trim() || filtres.ville || filtres.domaine || filtres.ouvert);
  return { filtres, setFiltres, villes, domaines, resultat, actifs, reinitialiser: () => setFiltres(VIDE) };
}

export function BarreFiltresLaboratoires({
  etat,
  total,
}: {
  etat: ReturnType<typeof useFiltresLaboratoires>;
  total: number;
}) {
  const { filtres, setFiltres, villes, domaines, actifs, reinitialiser, resultat } = etat;
  return (
    <div className="flex flex-col gap-3">
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-[minmax(0,1.4fr)_minmax(0,1fr)_minmax(0,1fr)_auto]">
        <div className="relative sm:col-span-2 lg:col-span-1">
          <Search className="pointer-events-none absolute top-1/2 left-4 size-4 -translate-y-1/2 text-brand-600" aria-hidden="true" />
          <Input
            type="search"
            value={filtres.recherche}
            onChange={(event) => setFiltres({ ...filtres, recherche: event.target.value })}
            placeholder="Rechercher par nom, ville ou code"
            aria-label="Rechercher un laboratoire"
            className="pl-11"
            autoComplete="off"
          />
        </div>
        <Select aria-label="Filtrer par ville" value={filtres.ville} onChange={(e) => setFiltres({ ...filtres, ville: e.target.value })}>
          <option value="">Toutes les villes</option>
          {villes.map(([valeur, libelle]) => <option key={valeur} value={valeur}>{libelle}</option>)}
        </Select>
        <Select aria-label="Filtrer par domaine d'analyse" value={filtres.domaine} onChange={(e) => setFiltres({ ...filtres, domaine: e.target.value })}>
          <option value="">Tous les domaines</option>
          {domaines.map((d) => <option key={d} value={d}>{d}</option>)}
        </Select>
        <button
          type="button"
          aria-pressed={filtres.ouvert}
          onClick={() => setFiltres({ ...filtres, ouvert: !filtres.ouvert })}
          className={`inline-flex h-11 items-center justify-center gap-2 rounded-xl border px-4 text-sm font-semibold whitespace-nowrap sm:col-span-2 lg:col-span-1 ${
            filtres.ouvert ? "border-emerald-600 bg-emerald-50 text-emerald-800" : "border-brand-900/15 bg-card text-ink-900"
          }`}
        >
          <span className={`size-2 rounded-full ${filtres.ouvert ? "bg-emerald-500" : "bg-muted-foreground/40"}`} aria-hidden="true" />
          Ouvert maintenant
        </button>
      </div>
      <p className="text-xs text-muted-foreground" aria-live="polite">
        {resultat.length} laboratoire{resultat.length > 1 ? "s" : ""} sur {total}
        {actifs && (
          <button type="button" onClick={reinitialiser} className="ml-2 font-semibold text-brand-900 underline-offset-4 hover:underline">
            Effacer les filtres
          </button>
        )}
      </p>
    </div>
  );
}
